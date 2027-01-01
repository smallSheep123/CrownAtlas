package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.zip.InflaterInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import static cn.crownatlas.IsleWatch.*;
import static java.lang.Math.*;

/** Read the isolated White Sail QA region. The original mode audits only
 * the existing route and clear water. Built additionally requires every
 * new step, the ladder's backing and an unobstructed view from the skiff. */
public final class IsleWatchCheck {
    private static final int X=2640,Z=-192,Y=48;
    private static final int W=48,D=128,H=96;
    private final String[] states=new String[W*D*H];
    private int checked;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    private static int index(int x,int y,int z){
        if(x<X||x>=X+W||z<Z||z>=Z+D||y<Y||y>=Y+H)throw new AssertionError("outside fort");
        return x-X+W*(z-Z+D*(y-Y));
    }
    private IsleWatchCheck(Path folder)throws IOException{
        try(var region=new RandomAccessFile(folder.resolve("r.5.-1.mca").toFile(),"r")){
            for(int x=X;x<X+W;x+=16)for(int z=Z;z<Z+D;z+=16){
                region.seek(4L*((x>>4&31)+32*(z>>4&31)));
                int loc=region.readInt();
                if(loc==0)continue;
                region.seek((loc>>>8)*4096L);
                int length=region.readInt();
                check(length>1&&length<=(loc&255)*4096-4&&region.readUnsignedByte()==2,"bad region");
                var bytes=new byte[length-1];
                region.readFully(bytes);
                try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(bytes)))){
                    var root=NbtIo.read(in);
                    check(root.getInt("xPos")==x>>4&&root.getInt("zPos")==z>>4,"wrong chunk");
                    if(!root.getString("Status").endsWith("full"))continue;
                    for(var entry:root.getList("sections",Tag.TAG_COMPOUND)){
                        var section=(CompoundTag)entry;
                        int y=section.getByte("Y")*16;
                        if(y>=Y&&y<Y+H)read(x,y,z,section.getCompound("block_states"));
                    }
                }
            }
        }
    }
    private void read(int x,int y,int z,CompoundTag blocks){
        var palette=blocks.getList("palette",Tag.TAG_COMPOUND);
        if(palette.isEmpty())return;
        var names=new String[palette.size()];
        for(int i=0;i<names.length;i++){
            var state=palette.getCompound(i);
            String name=state.getString("Name").replace("minecraft:","");
            var props=state.getCompound("Properties");
            if(name.equals("water")&&!props.getString("level").equals("0"))name="flow";
            if(name.endsWith("_stairs")){
                name+="/"+props.getString("facing")+"/"+props.getString("half")+"/"+props.getString("shape");
            }else if(name.endsWith("_slab"))name+="/"+props.getString("type");
            else if(name.equals("ladder"))name+="/"+props.getString("facing");
            names[i]=name;
        }
        int bits=max(4,32-Integer.numberOfLeadingZeros(names.length-1)),per=64/bits;
        var data=blocks.getLongArray("data");
        for(int i=0;i<4096;i++){
            int id=names.length==1?0:(int)(data[i/per]>>>((i%per)*bits))&((1<<bits)-1);
            states[index(x+(i&15),y+(i>>8),z+(i>>4&15))]=names[id];
        }
    }
    private String block(int x,int y,int z){
        String got=states[index(x,y,z)];
        if(got==null)throw new AssertionError("missing full chunk at "+x+","+y+","+z);
        checked++;
        return got;
    }
    private void require(int x,int y,int z,String name){
        String got=block(x,y,z);
        if(!got.equals(name))throw new AssertionError(x+","+y+","+z+" expected "+name+" found "+got);
    }
    private void walk(int x,int y,int z){
        require(x,y+1,z,"air");require(x,y+2,z,"air");require(x,y+3,z,"air");
        String at=block(x,y,z);
        check(switch(at){
            case "packed_mud","coarse_dirt","gravel","grass_block","spruce_planks","polished_andesite",
                    "andesite","stone_bricks","cracked_stone_bricks","chiseled_stone_bricks" -> true;
            default -> at.endsWith("_slab/bottom")||at.endsWith("/bottom/straight");
        },"unsafe path "+x+","+y+","+z+" on "+at);
    }
    private void approach(){
        for(int k=0;k<=100;k++){
            double t=k/100.;
            int x=(int)floor(2656.5+18*t),z=(int)floor(-80.5-42*t);
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                for(int y=62;y<=66;y++)require(x+dx,y,z+dz,y<=63?"water":"air");
            }
        }
        require(2656,95,-165,"stone_bricks");require(2656,95,-164,"chiseled_stone_bricks");
        require(2656,85,-174,"stone_brick_stairs/south/bottom/straight");
        require(2643,108,-186,"waxed_cut_copper_slab/bottom");
        for(int y=89;y<=102;y++)require(2645,y,-187,"ladder/south");
        double feet=84;
        for(int z=-140;z>=-169;z--){
            int y=88;
            while(y>83&&block(2656,y,z).equals("air"))y--;
            walk(2656,y,z);
            double next=y+(block(2656,y,z).endsWith("_slab/bottom")?.5:1);
            check(abs(next-feet)<=.5,"broken old approach at "+z);feet=next;
        }
        for(int x=2656;x<=2660;x++)walk(x,88,-169);
        for(int z=-169;z>=-176;z--)walk(2660,88,z);
        for(int x=2660;x<=2671;x++)walk(x,88,-176);
    }
    private void original(){
        require(PIER_X,63,LIP_Z,"water");
        require(LOOK_X,88,-176,"grass_block");
        for(int[] tree:new int[][]{{2666,-144},{2667,-147},{2670,-149}}){
            check(IsleWatch.leaveOpen(tree[0],tree[1]),"blocked field of view");
            require(tree[0],93,tree[1],"birch_log");
        }
        check(Atlas.at(LOOK_X,-176).y()+31==LOOK_Y,"tower datum");
    }
    private void stair(int x,int y,int z,String facing){
        walk(x,y,z);
        check(block(x,y,z).endsWith("_stairs/"+facing+"/bottom/straight"),"wrong stairs "+x+","+y+","+z);
    }
    private void ascent(){
        for(int x=2673;x<=2675;x++){
            for(int z=LIP_Z;z>=-129;z--){
                walk(x,64,z);
                require(x,64,z,z==LIP_Z?"dark_oak_slab/bottom":"spruce_slab/bottom");
            }
            walk(x,64,-130);stair(x,65,-131,"north");
            for(int z=-132;z>=-133;z--)walk(x,65,z);
        }
        for(int y=65;y<=67;y++)require(2676,y,LIP_Z,"stripped_spruce_log");
        require(2676,68,LIP_Z,"dark_oak_fence");require(2676,69,LIP_Z,"waxed_cut_copper");
        require(2676,70,LIP_Z,"lantern");
        for(int z=-132;z>=-133;z--){
            for(int x=2672;x>=2665;x--)stair(x,66+2672-x,z,"west");
            for(int x=2664;x>=2663;x--)walk(x,73,z);
        }
        for(int x=2664;x>=2663;x--)stair(x,74,-134,"north");
        for(int z=-135;z>=-136;z--){
            for(int x=2664;x>=2663;x--)walk(x,74,z);
            for(int x=2662;x>=2657;x--)stair(x,75+2662-x,z,"west");
            for(int x=2656;x>=2655;x--)walk(x,80,z);
        }
        for(int z=-137;z>=-139;z--)for(int x=2656;x>=2655;x--)stair(x,81-137-z,z,"north");
        for(int x=2671;x>=2665;x--)require(x,67+2672-x,-131,"spruce_fence");
        for(int x=2662;x>=2657;x--)require(x,76+2662-x,-134,"spruce_fence");
    }
    private void tower(){
        for(int x=2671;x<=LOOK_X;x++)walk(x,88,-176);
        for(int z=-176;z>=-179;z--)walk(LOOK_X,88,z);
        for(int y=89;y<=LOOK_Y;y++){
            require(LOOK_X,y,-180,"ladder/south");require(LOOK_X,y,-181,"stone_bricks");
        }
        for(int z=-179;z<=-173;z++)walk(LOOK_X,LOOK_Y-1,z);
        require(LOOK_X,LOOK_Y,LOOK_Z,"waxed_cut_copper");
        require(LOOK_X,LOOK_Y-1,LOOK_Z,"chiseled_stone_bricks");
        require(LOOK_X,LOOK_Y-2,LOOK_Z,"stripped_dark_oak_log");
        require(LOOK_X,137,-176,"waxed_cut_copper_slab/bottom");
        // Three unobstructed rays to the high front beam from the boat.
        for(int dx=-2;dx<=2;dx+=2){
            require(LOOK_X+dx,112,LOOK_Z,"stripped_dark_oak_log");
            for(int i=0;i<900;i++){
                double t=i/900.;
                int z=(int)floor(-80.5-91*t);
                if(z==LOOK_Z)break;
                require((int)floor(2656.5+(19+dx)*t),(int)floor(64.7+47.8*t),z,"air");
            }
        }
    }
    public static void main(String...args)throws IOException{
        if(args.length!=2||!args[0].equals("original")&&!args[0].equals("built"))
            throw new IllegalArgumentException("original|built QA-region-directory");
        var test=new IsleWatchCheck(Path.of(args[1]));
        test.approach();
        if(args[0].equals("original"))test.original();
        else{test.ascent();test.tower();}
        System.out.println("ISLE_WATCH mode="+args[0]+" blocks="+test.checked+" fairway=clear oldGate=true armoury=true");
    }
}
