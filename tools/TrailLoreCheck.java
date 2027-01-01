package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Routes.*;

/** Run against the same real road graph and personal v1 chart as a new world. */
public final class TrailLoreCheck {
    private static final UUID OWNER=new UUID(7,51);
    private static final String WORLD="minecraft:overworld";
    private static int n;
    private static void check(boolean ok){if(!ok)throw new AssertionError("wayfinding #"+n);n++;}
    private static TrailLore.Bearing gate(int x,int z,int dir){
        return TrailLore.at(RoadGuide.near(x,Atlas.at(x,z).y()+1,z,dir),x,z);
    }
    private static void dwell(TrailLore.Bearing first,TrailLore.Bearing next){
        var feet=new Vec3(.5,78,-111.5);
        var study=new TrailLore.Watch();
        for(int i=0;i<40;i++)check(!study.waitAt(first,feet,i));
        check(!study.waitAt(first,feet,41)); // interrupted one tick early
        for(int i=42;i<81;i++)check(!study.waitAt(first,feet,i));
        check(!study.waitAt(first,feet.add(.3,0,0),81)); // same cell, still walking
        check(!study.waitAt(first,feet,82));
        for(int i=83;i<122;i++)check(!study.waitAt(first,feet,i));
        check(!study.waitAt(next,feet,122)); // different gate
        check(!study.waitAt(null,feet,123));
        for(int i=124;i<164;i++)check(!study.waitAt(first,feet,i));
        check(study.waitAt(first,feet,164));
        check(!study.waitAt(first,feet,165));
        for(int t:new int[]{0,2_300,11_999,24_001}){
            check(TrailLore.fair(t,false,false)&&!TrailLore.fair(t,true,false)&&!TrailLore.fair(t,false,true));
        }
        for(int t:new int[]{-1,12_000,18_000,23_999,36_000})check(!TrailLore.fair(t,false,false));
    }
    private static void opaque(CompoundTag saved,Tag raw,TrailLore.Bearing next){
        var bad=saved.copy();bad.put("trailLore",raw);
        var recover=SurveyMap.read(bad,OWNER,WORLD);
        check(!recover.locked()&&recover.lore()==null&&recover.pin()!=null&&!recover.study(next));
        check(recover.save(new CompoundTag()).equals(bad));
        check(recover.mark(null)&&recover.save(new CompoundTag()).get("trailLore").equals(raw));
    }
    public static void main(String[] args){
        var a=gate(0,-112,N);
        var b=gate(-88,-655,S);
        check(a!=null&&a.town()==0&&a.to()==1&&a.valid());
        check(b!=null&&b.town()==1&&b.to()==0&&b.valid());
        check(gate(0,0,N)==null&&gate(0,-112,S)==null&&gate(0,-112,-1)==null&&gate(0,-145,N)==null);
        check(TrailLore.at(new RoadGuide.View(0,N,true),0,-90)==null);
        check(TrailLore.at(new RoadGuide.View(0,N,false),0,-112)==null);
        check(!new TrailLore.Bearing(0,1,2,0,-112).valid());
        check(!new TrailLore.Bearing(0,N,0,0,-112).valid());
        check(!new TrailLore.Bearing(0,N,1,Integer.MAX_VALUE,0).valid());
        int exits=0,towns=0;
        TrailLore.Bearing same=null;
        for(var t:Atlas.graph.towns){
            int before=exits;
            for(int d=0;d<4;d++){
                if(RegionalRoads.at(t.id(),d)==null)continue;
                var out=t.entrance(d);
                for(int offset=2;offset<=16;offset+=2){
                    var found=gate((int)out.x()+offset*DX[d],(int)out.z()+offset*DZ[d],d);
                    if(found!=null&&found.town()==t.id()){
                        check(found.valid()&&TrailLore.read(TrailLore.EMPTY.add(found).write()).bearings().contains(found));
                        if(found.town()==0&&d!=N)same=found;
                        exits++;break;
                    }
                }
            }
            if(exits>before)towns++;
        }
        check(same!=null&&towns>100);
        dwell(a,b);
        var clean=new SurveyMap(OWNER,WORLD);
        check(!clean.study(a)&&clean.lore()==TrailLore.EMPTY);
        check(clean.sheet.record(0,-112,0x01010101)&&clean.mark(new BlockPos(0,0,-112)));
        var legacy=clean.save(new CompoundTag());
        check(!legacy.contains("trailLore"));
        var m=SurveyMap.read(legacy,OWNER,WORLD);
        check(!m.locked()&&!m.isDirty()&&m.save(new CompoundTag()).equals(legacy));
        check(m.study(a)&&m.isDirty()&&!m.study(a)&&!m.study(b)&&!m.study(null));
        check(m.sheet.record(same.x(),same.z(),0x01010101)&&!m.study(same));
        check(m.lore().range()==80&&m.lore().lines().size()==4&&m.lore().needs(1));
        var first=m.save(new CompoundTag());
        var reloaded=SurveyMap.read(first,OWNER,WORLD);
        check(!reloaded.locked()&&reloaded.lore().equals(m.lore())&&!reloaded.study(a));
        check(reloaded.sheet.record(b.x(),b.z(),0x01010101)&&reloaded.study(b));
        var earned=reloaded.save(new CompoundTag());
        var next=SurveyMap.read(earned,OWNER,WORLD);
        check(!next.locked()&&next.lore().trained()&&next.lore().range()==104);
        check(next.lore().bearings().get(0).equals(a)&&next.lore().bearings().get(1).equals(b));
        check(next.lore().lines().size()==4&&!next.study(same)&&!next.study(a)&&!next.study(b));
        check(next.save(new CompoundTag()).equals(earned)&&clean.pin().equals(next.pin()));
        check(TrailLore.EMPTY.add(b).add(a).trained()&&!next.lore().needs(3));
        check(!next.sheet.known(-184,-656)&&!next.sheet.known(300,300));
        check(SurveyWalk.actorRadius(104,104)==64&&SurveyWalk.actorRadius(80,44)==44);
        check(SurveyMap.read(earned,new UUID(7,52),WORLD).locked()&&SurveyMap.read(earned,OWNER,"other").locked());
        var valid=earned.getCompound("trailLore");
        opaque(legacy,valid,b); // second origin never mapped here
        opaque(earned,IntTag.valueOf(1),b);
        var unknown=valid.copy();unknown.putInt("v",2);opaque(earned,unknown,b);
        unknown=valid.copy();unknown.putBoolean("more",true);opaque(earned,unknown,b);
        for(var invalid:new int[][]{new int[0],new int[1],new int[15],{0,N,1,0,-112,0,N,1,0,-112},
                {-1,N,1,0,-112},{0,4,1,0,-112},{0,N,-1,0,-112},{0,N,1,0,-560}}){
            var altered=valid.copy();altered.putIntArray("exits",invalid);opaque(earned,altered,b);
        }
        System.out.printf("TRAIL_LORE_RULES_OK checks=%d towns=%d gates=%d base=80 trained=104 actors=64%n",n,towns,exits);
    }
}
