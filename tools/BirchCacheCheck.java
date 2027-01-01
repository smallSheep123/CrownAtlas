package cn.crownatlas;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.InflaterInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.BirchCache.*;

/** No live world required. Additional optional arguments are saved region/
 * folders. Inspect only the lodge's one palette, in either old or new terrain. */
public final class BirchCacheCheck {
    private static int checks;
    private static void check(boolean b,Object why){
        if(!b)throw new AssertionError(why);
        checks++;
    }
    private static void layout(){
        var plan=new HashMap<BlockPos,WildReach.Part>();
        WildReach.draw(64,-576,(x,z)->Atlas.at(x,z).y(),(x,y,z,s)->plan.put(new BlockPos(x,y,z),s));
        check(plan.get(CASK)==WildReach.Part.CACHE&&Collections.frequency(plan.values(),WildReach.Part.CACHE)==1,"cache");
        for(var p:List.of(CASK.north(),END,CASK.above()))check(plan.get(p)==WildReach.Part.LOGS,p);
        check(plan.get(BirchGuide.LAMP)==WildReach.Part.LAMP&&plan.get(BirchGuide.TABLE)==WildReach.Part.RATIONS,"existing route");
        int gates=0,rails=0,grass=0,seeds=0;
        for(int x=0;x<=7;x++)for(int z=-39;z<=-32;z++)if(chunk(x,z))seeds++;
        for(int u=-2;u<=2;u++)for(int v=-2;v<=2;v++){
            var at=PEN.offset(u,0,v);var cell=Atlas.at(at.getX(),at.getZ());
            check(cell.y()==99&&!cell.water()&&!cell.road()&&!cell.spur()&&!cell.reserved(),at);
            check(chunk(at.getX()>>4,at.getZ()>>4)&&!plan.containsKey(at),at);
            if(!edge(u,v)){grass++;continue;}
            int links=0;
            for(int d:new int[]{-1,1}){if(edge(u+d,v))links++;if(edge(u,v+d))links++;}
            check(links==2,at);
            if(at.equals(GATE))gates++;else rails++;
        }
        check(seeds==1&&gates==1&&rails==15&&grass==9,"closed fold and open pasture");
        for(double dx=-.25;dx<=.25;dx+=.05)for(double dz=-.25;dz<=.25;dz+=.05){
            var front=new Vec3(68.5+dx,101,-564.5+dz);var eye=front.add(0,1.62,0);
            var side=new Vec3(66.5+dx,101,-569.5+dz);var at=Vec3.atCenterOf(CASK);
            check(END.equals(clue(front))&&CASK.equals(clue(side)),"approach");
            check(new AABB(END).clip(eye,at).isPresent()||new AABB(CASK.above()).clip(eye,at).isPresent(),"not concealed");
            check(new AABB(END).clip(side.add(0,1.62,0),at).isEmpty()&&side.distanceTo(at)<4,"solo reach");
            var porch=new Vec3(71.5+dx,101,-563.5+dz);
            var west=new Vec3(66.5+dx,100,-570.5+dz);
            var lid=at.add(-.486,0,0);
            var corner=new AABB(69,101,-567,70,104,-566);
            check(STUMP.equals(clue(porch))&&corner.clip(porch.add(0,1.62,0),lid).isPresent(),"hidden at threshold");
            check(CASK.equals(clue(west))&&new AABB(CASK.north()).clip(west.add(0,1.62,0),lid).isEmpty()&&
                    west.distanceTo(at)<4,"outside approach");
        }
        check(TOP.equals(clue(new Vec3(71.5,101,-570.5)))&&plan.get(TOP)==WildReach.Part.LOGS,"seated view");
        check(STUMP.equals(clue(new Vec3(71.5,101,-562.5)))&&plan.get(STUMP)==WildReach.Part.STUMP,"porch view");
        for(var q:List.of(new Vec3(68.5,107,-569),new Vec3(61.5,100,-557.5),
                Vec3.atCenterOf(PEN),new Vec3(66,99,-569)))check(clue(q)==null,q);
    }
    private static CompoundTag read(Path region)throws IOException{
        try(var in=new RandomAccessFile(region.resolve("r.0.-2.mca").toFile(),"r")){
            in.seek(4*(4+32*(-36&31)));int offset=in.readInt()>>>8;
            check(offset>=2,"missing lodge");
            in.seek(4096L*offset);int bytes=in.readInt();check(bytes>1&&bytes<1048576&&in.readByte()==2,"zlib");
            var block=new byte[bytes-1];in.readFully(block);
            return NbtIo.read(new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(block))));
        }
    }
    private static void survey(Path path)throws IOException{
        var root=read(path);var blocks=new HashMap<BlockPos,String>();
        for(var raw:root.getList("sections",Tag.TAG_COMPOUND)){
            var sec=(CompoundTag)raw;if(sec.getByte("Y")!=6)continue;
            var b=sec.getCompound("block_states");var palette=b.getList("palette",Tag.TAG_COMPOUND);
            var data=b.getLongArray("data");int width=Math.max(4,32-Integer.numberOfLeadingZeros(palette.size()-1));
            int stride=64/width;
            for(int i=0;i<4096;i++){
                int n=data.length==0?0:(int)(data[i/stride]>>>((i%stride)*width))&((1<<width)-1);
                blocks.put(new BlockPos(64+(i&15),96+(i>>8),-576+((i>>4)&15)),palette.getCompound(n).getString("Name"));
            }
        }
        boolean old="minecraft:birch_log".equals(blocks.get(CASK));
        check(old||"minecraft:barrel".equals(blocks.get(CASK)),CASK);
        for(var p:List.of(CASK.north(),END,CASK.above()))check("minecraft:birch_log".equals(blocks.get(p)),p);
        for(int u=-2;u<=2;u++)for(int v=-2;v<=2;v++){
            var p=PEN.offset(u,0,v);
            String floor=blocks.get(p.below());String top=blocks.get(p);
            check(floor.equals("minecraft:grass_block")||!old&&!edge(u,v)&&floor.equals("minecraft:dirt"),floor);
            if(!old&&edge(u,v))check(top.equals(p.equals(GATE)?"minecraft:spruce_fence_gate":"minecraft:spruce_fence"),p);
            else check(Set.of("minecraft:air","minecraft:grass","minecraft:fern","minecraft:lily_of_the_valley").contains(top),p);
        }
        for(int h=101;h<=102;h++)for(int z=-574;z<=-566;z++)
            check(Set.of("minecraft:air","minecraft:grass","minecraft:fern").contains(blocks.get(new BlockPos(67,h,z))),z);
        System.out.println("BIRCH_REGION original="+old+" west=true rear=true");
    }
    public static void main(String[] args)throws IOException{
        layout();for(var folder:args)survey(Path.of(folder));
        System.out.println("BIRCH_CACHE_OK checks="+checks+" surveys="+args.length);
    }
}
