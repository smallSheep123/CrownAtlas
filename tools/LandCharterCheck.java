package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.LandCharterSites.Site.*;

/** Headless checks of the surveyed bounds, permission predicate and NBT.
 * Live command dispatch, event cancellation and prediction need a Forge world. */
public final class LandCharterCheck {
    private LandCharterCheck(){}
    private static int checks;
    private static void check(boolean ok,String why){
        checks++;
        if(!ok)throw new AssertionError(why);
    }
    private static void expect(int x,int y,int z,LandCharterSites.Site expected){
        var actual=LandCharterSites.at(x,y,z);
        check(actual==expected,"at "+x+","+y+","+z+" expected "+expected+" got "+actual);
    }
    private static LandCharter.Setting reload(LandCharter.Setting initial)throws IOException{
        var out=new ByteArrayOutputStream();
        var data=initial.save(new CompoundTag());
        NbtIo.writeCompressed(data,out);
        var copy=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        check(copy.equals(data),"binary round trip");
        return new LandCharter.Setting(copy);
    }
    private static void setting()throws IOException{
        var first=new LandCharter.Setting();
        var second=new LandCharter.Setting(new CompoundTag());
        check(!first.enabled()&&!first.isDirty()&&!second.enabled(),"default must be off");
        first.set(false);
        check(!first.isDirty(),"no change must not force a write");
        first.set(true);
        check(first.enabled()&&first.isDirty()&&!second.enabled(),"independent worlds");
        first=reload(first);
        first.set(true);
        check(first.enabled()&&!first.isDirty(),"duplicate enable");
        first.set(false);
        check(first.isDirty()&&!reload(first).enabled(),"disable and reload");
        var bad=new CompoundTag();
        bad.putByte("enabled",(byte)2);
        check(!new LandCharter.Setting(bad).enabled(),"non-boolean byte");
        bad.putInt("enabled",1);
        check(!new LandCharter.Setting(bad).enabled(),"wrong tag");
        check(LandCharter.governed(GameType.SURVIVAL,false),"ordinary survival");
        check(!LandCharter.governed(GameType.SURVIVAL,true),"operator");
        for(var mode:List.of(GameType.CREATIVE,GameType.ADVENTURE,GameType.SPECTATOR))
            check(!LandCharter.governed(mode,false),"unexpected mode "+mode);
    }
    private static void plots(){
        // Greenfields lodge. Its east doorway sits on the front wall, not on the approach.
        expect(-10,82,19,HOUSE);expect(-10,83,19,HOUSE);expect(-9,82,19,OPEN);
        expect(-26,81,12,HOUSE);expect(-27,81,12,OPEN);expect(-26,81,11,OPEN);
        expect(-18,81,26,HOUSE);expect(-18,81,27,OPEN);
        for(int x:new int[]{-17,-16}){
            expect(x,80,19,OPEN);expect(x,81,19,HOUSE);
            expect(x,91,19,HOUSE);expect(x,92,19,OPEN);
        }
        expect(18,82,19,OPEN); // dwelling
        expect(18,81,-19,HOUSE);expect(16,83,48,HOUSE);
        // West-facing lodge and north-facing hall in Birch. Both axes are negative.
        expect(-79,113,-785,HOUSE);expect(-80,113,-785,OPEN);
        expect(-70,112,-756,HOUSE);expect(-70,112,-757,OPEN);
        // Redridge. Probe four different gate offsets and a wall away from the road.
        expect(131,157,-1537,WALL);expect(-71,155,-1371,WALL);
        expect(-246,176,-1601,WALL);expect(-81,178,-1735,WALL);
        expect(131,153,-1537,OPEN);expect(131,175,-1537,OPEN);
        expect(135,169,-1568,WALL);expect(136,169,-1568,OPEN);
    }
    private static void roads(){
        expect(0,78,-125,OPEN);expect(0,79,-125,ROAD);expect(3,81,-125,ROAD);
        expect(4,79,-125,OPEN);expect(0,82,-125,OPEN);
        expect(0,82,40,ROAD);expect(0,85,40,ROAD);expect(0,86,40,OPEN);
        expect(6,82,40,OPEN);expect(35,82,0,ROAD);
        // The arch is solid from y=70, with a navigable opening beneath it.
        expect(203,69,0,OPEN);expect(203,70,0,BRIDGE);expect(203,74,3,BRIDGE);
        expect(203,75,3,OPEN);expect(203,72,4,OPEN);expect(208,66,4,OPEN);
        expect(209,66,4,BRIDGE);expect(210,69,5,BRIDGE);expect(210,70,5,OPEN);
        expect(937,68,38,BRIDGE);expect(938,68,42,OPEN);
        expect(-400,83,250,OPEN);expect(-1024,245,256,OPEN);expect(-9999,293,-2999,OPEN);
        expect(-18,-65,19,OPEN);expect(-18,512,19,OPEN);
    }
    private static void targets(){
        var slab=new BlockPos(203,74,3);
        var outside=slab.south();
        var hit=new BlockHitResult(Vec3.atCenterOf(slab),Direction.SOUTH,slab,false);
        check(LandCharter.protectedAt(slab)&&!LandCharter.protectedAt(outside),"in-place slab vs adjacent space");
        check(LandCharter.bucketTarget(hit,true,false).equals(slab),"pickup");
        check(LandCharter.bucketTarget(hit,false,true).equals(slab),"waterlogging");
        check(LandCharter.bucketTarget(hit,false,false).equals(outside),"ordinary pour");
        var fromElsewhere=new BlockHitResult(Vec3.atCenterOf(outside),Direction.NORTH,outside,false);
        check(LandCharter.protectedAt(LandCharter.bucketTarget(fromElsewhere,false,false)),"pour from outside");
        var wilderness=new BlockPos(-400,83,250);
        var blocks=new ArrayList<>(List.of(outside,slab,wilderness,new BlockPos(-10,82,19),slab));
        blocks.removeIf(LandCharter::protectedAt);
        check(blocks.equals(List.of(outside,wilderness)),"blast removed unrelated blocks");
        check(!blocks.removeIf(LandCharter::protectedAt),"repeated filter");
    }
    private static void ferry(FerryTrail.Dock d,FerryTrail.Dock other)throws IOException{
        var post=d.post();
        var sign=new CompoundTag();
        var parts=new HashMap<BlockPos,FerryCharter.Part>();
        for(int x=0;x<=4;x++)for(int z=-2;z<=2;z++){
            var at=new BlockPos(d.lip()-x*d.side(),64,d.z()+z);
            parts.put(at.below(),FerryCharter.Part.PILE);
            parts.put(at,x==0?FerryCharter.Part.LIP:FerryCharter.Part.BOARD);
        }
        for(int y=61;y<=67;y++)parts.put(post.atY(y),y==65?FerryCharter.Part.COPPER:
            y==67?FerryCharter.Part.LAMP:FerryCharter.Part.POST);
        parts.put(d.placard(),FerryCharter.Part.SIGN);
        check(parts.size()==56,"landing size");
        for(var pos:parts.keySet()){
            check(!LandCharter.protectedAt(pos),"old world coordinate reserved "+pos);
            check(FerryCharter.part(d,pos)==parts.get(pos),"wrong fitting "+pos);
        }
        check(!FerryCharter.intact(d,sign,(at,kind)->true),"unmarked imitation");
        FerryCharter.mark(sign,d);
        var data=new ByteArrayOutputStream();
        NbtIo.writeCompressed(sign,data);
        var saved=NbtIo.readCompressed(new ByteArrayInputStream(data.toByteArray()));
        check(FerryCharter.intact(d,saved,(at,kind)->parts.get(at)==kind),"marker round trip");
        check(!FerryCharter.intact(other,saved,(at,kind)->true),"moved sign");
        for(var missing:parts.keySet())
            check(!FerryCharter.intact(d,saved,(at,kind)->!at.equals(missing)),"claimed partial landing "+missing);
        // Check the exact box, including board headroom and both wet layers.
        for(int x=d.lip()-6;x<=d.lip()+6;x++)for(int z=d.z()-4;z<=d.z()+4;z++)
            for(int y=60;y<=68;y++){
                var at=new BlockPos(x,y,z);
                var expected=parts.get(at);
                if(d.board(x,z)&&y>=65&&y<=66)expected=FerryCharter.Part.SPACE;
                if(Math.abs(x-d.berth().getX())<=1&&Math.abs(z-d.z())<=1&&y>=62&&y<=66)
                    expected=y<64?FerryCharter.Part.WATERWAY:FerryCharter.Part.SPACE;
                check(FerryCharter.part(d,at)==expected,"bank or berth mismatch "+at);
            }
    }
    public static void main(String[] args)throws IOException{
        setting();plots();roads();targets();
        ferry(FerryTrail.WEST,FerryTrail.EAST);
        ferry(FerryTrail.EAST,FerryTrail.WEST);
        System.out.println("LAND_CHARTER_OK checks="+checks+" defaults=off reloads=2 liveForge=false");
    }
}
