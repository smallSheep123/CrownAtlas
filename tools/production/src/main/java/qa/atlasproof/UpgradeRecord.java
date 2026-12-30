package qa.atlasproof;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** Read-only evidence, derived from the old survey's actual files. Do not
 * call a CrownAtlas reader to predict what that same reader should return. */
record UpgradeRecord(Vec3 feet,float yaw,float pitch,long time,CompoundTag receipt,CompoundTag chart,String version,int wear) {
    static final UUID DEV=UUID.fromString("380df991-f603-344c-a090-369bad2a924a");
    private static final String OLD="0.7.0-alpha.39",PATCH="0.7.0-alpha.40.1";
    private static final String PARTY="0.7.0-alpha.40.2";
    static boolean supported(String source){return OLD.equals(source)||PATCH.equals(source)||PARTY.equals(source);}
    static boolean canUpgrade(String source,String target){
        if(PARTY.equals(source))return target.matches("0\\.7\\.0-alpha\\.(43|44)(\\.[0-9]+)?");
        return OLD.equals(source)&&target.matches("0\\.7\\.0-alpha\\.40(\\.[0-9]+)?")||
                PATCH.equals(source)&&target.matches("0\\.7\\.0-alpha\\.40\\.([2-9]|[1-9][0-9]+)");
    }
    static final String BOOK="crownatlas_voyages_v1",CAMP="crownatlas_green_picket",MAP="crownatlas_chart_"+DEV;
    static final String STAMP="crownatlas:picket_spoils";
    private static void check(boolean ok,String reason){
        if(!ok)throw new IllegalStateException("upgrade evidence: "+reason);
    }
    long relief(){return receipt.getLong("attempt");}
    static CompoundTag stamp(CompoundTag forge){
        return forge.getCompound("PlayerPersisted").getCompound(STAMP);
    }
    private static CompoundTag data(Path save,String key)throws IOException{
        return NbtIo.readCompressed(save.resolve("data/"+key+".dat").toFile()).getCompound("data");
    }
    private static void version(CompoundTag file,String expected){
        int seen=0;
        for(var entry:file.getCompound("fml").getList("LoadingModList",Tag.TAG_COMPOUND)){
            var mod=(CompoundTag)entry;
            if(!mod.getString("ModId").equals("crownatlas"))continue;
            check(mod.getString("ModVersion").equals(expected),"wrong stored map version "+mod);
            seen++;
        }
        check(seen==1,"missing CrownAtlas in level.dat");
    }
    static UpgradeRecord read(Path save,String expected,UpgradeRecord before)throws IOException{
        var file=NbtIo.readCompressed(save.resolve("level.dat").toFile());
        version(file,expected);
        var world=file.getCompound("Data");
        check(world.getString("LevelName").equals(save.getFileName().toString())&&
                world.getCompound("WorldGenSettings").getLong("seed")==143748L&&
                world.getInt("DataVersion")==3465&&world.getInt("GameType")==0&&world.getByte("Difficulty")==2,
                "not the normal survival survey");
        var p=world.getCompound("Player");
        var disk=NbtIo.readCompressed(save.resolve("playerdata/"+DEV+".dat").toFile());
        for(String key:new String[]{"UUID","Pos","Rotation","Inventory","SelectedItemSlot","ForgeData"})
            check(p.contains(key)&&p.get(key).equals(disk.get(key)),"player files disagree: "+key);
        var items=p.getList("Inventory",Tag.TAG_COMPOUND);
        var blade=items.getCompound(0);
        // Day402b finished in eleven cuts. The earlier recorded runs took twelve.
        // Compare the same blade on both sides of the save, including the second login.
        int wear=before!=null?before.wear:PARTY.equals(expected)?11:12;
        check(DEV.equals(p.getUUID("UUID"))&&p.getFloat("Health")>0&&!p.contains("RootVehicle")&&
                items.size()==1&&blade.getString("id").equals("minecraft:iron_sword")&&blade.getByte("Count")==1&&
                blade.getByte("Slot")==p.getInt("SelectedItemSlot")&&blade.getCompound("tag").getInt("Damage")==wear,
                "wrong player, mount or equipment "+items);
        var pos=p.getList("Pos",Tag.TAG_DOUBLE);var rot=p.getList("Rotation",Tag.TAG_FLOAT);
        var receipt=stamp(p.getCompound("ForgeData"));
        check(pos.size()==3&&rot.size()==2&&receipt.getInt("v")==1&&receipt.hasUUID("run")&&
                DEV.equals(receipt.getUUID("owner"))&&receipt.getLong("attempt")>=48000,"missing recovery receipt");
        var state=new UpgradeRecord(new Vec3(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2)),
                rot.getFloat(0),rot.getFloat(1),world.getLong("Time"),receipt,data(save,MAP),expected,wear);
        if(before==null){
            check(supported(expected)&&state.feet.distanceToSqr(69,83.75,2.1)<1&&
                    Math.abs(Math.IEEEremainder(state.yaw+77,360))<4&&Math.abs(state.pitch)<6,"wrong regional_day endpoint");
        }else{
            check(canUpgrade(before.version,expected)&&state.time>before.time&&state.receipt.equals(before.receipt),
                    "upgraded clock or recovery identity reset");
            before.exploration(state.chart);
        }
        state.account(data(save,BOOK),data(save,CAMP),state.time);
        int cells=state.exploration(state.chart);
        System.out.println("ATLAS_PROOF UPGRADE disk="+expected+" silver=1 wear="+wear+" pos="+state.feet+
                " yaw="+state.yaw+" pitch="+state.pitch+" cooldown="+(state.relief()-state.time)+
                " cells="+cells+" receipt="+receipt.getUUID("run"));
        return state;
    }
    void account(CompoundTag book,CompoundTag camp,long now){
        var purses=book.getList("purses",Tag.TAG_COMPOUND);
        var money=purses.getCompound(0);
        var logs=book.getCompound("ryeEscort").getList("records",Tag.TAG_COMPOUND);
        var team=logs.getCompound(0);
        check(purses.size()==1&&DEV.equals(money.getUUID("player"))&&money.getLong("silver")==1&&
                logs.size()==1&&DEV.equals(team.getUUID("owner"))&&team.getString("stage").equals("HOME")&&
                !team.contains("run")&&!team.contains("spoilsFor")&&!team.contains("recovered")&&
                team.getLong("revision")==3&&team.getLong("finds")==1&&team.getLong("lastField")==relief()&&
                team.getInt("success")==0&&team.getInt("failed")==0&&team.getInt("dead")==0&&
                Arrays.equals(team.getIntArray("roll"),new int[3]),"changed money, party or loot");
        check(camp.getInt("format")==1&&!camp.contains("scout")&&!camp.contains("cleared")&&!camp.contains("bypass")&&
                camp.getLong("relief")==relief()&&now>=time&&now<relief(),"lost camp cooldown or duplicate drop");
        for(int i=0;i<3;i++)check(camp.contains("guard"+i,Tag.TAG_FLOAT)&&camp.getFloat("guard"+i)==0&&
                team.contains("hp"+i,Tag.TAG_FLOAT)&&team.getFloat("hp"+i)==0,"revived fighter "+i);
    }
    int exploration(CompoundTag current){
        check(DEV.equals(current.getUUID("owner"))&&current.getString("world").equals("minecraft:overworld")&&
                !current.contains("pin")&&!current.contains("destination")&&current.getInt("format")==1&&
                current.getList("visits",Tag.TAG_COMPOUND).containsAll(chart.getList("visits",Tag.TAG_COMPOUND)),
                "chart ownership, flag or visits changed");
        var pages=new HashMap<Integer,int[]>();
        for(var item:current.getList("pages",Tag.TAG_COMPOUND)){
            var page=(CompoundTag)item;
            pages.put(page.getInt("page"),page.getIntArray("swatches"));
        }
        int known=0;
        for(var item:chart.getList("pages",Tag.TAG_COMPOUND)){
            var page=(CompoundTag)item;
            var old=page.getIntArray("swatches");var now=pages.get(page.getInt("page"));
            check(now!=null&&old.length==1024&&now.length==old.length,"missing page");
            for(int i=0;i<old.length;i++)if(old[i]!=0){
                check(now[i]==old[i],"lost a surveyed cell");
                known++;
            }
        }
        check(known>0,"empty exploration record");
        return known;
    }
}
