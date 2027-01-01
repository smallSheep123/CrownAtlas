package cn.crownatlas;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.InflaterInputStream;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.SouthLanding.*;
import static cn.crownatlas.PassageClearance.Status.CLEAR;
import static java.lang.Math.*;

/** Dry highway seam, continuous half courses, berth and ladder clearance.
 * An optional fresh QA region directory replays the built route, including
 * both notice boards. Missing chunks never fall back to the terrain plan. */
public final class SouthLandingCheck {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static int top(int x,int z){return deck(x,z)?2*Y:tread(x,z);}
    private static int walkway(Saved saved){
        int cells=0,steps=0;
        var river=Outflow.channels[1];
        for(int x=TURN-1;x<=X;x++)for(int z=FORK;z<=Z+11;z++){
            int h=top(x,z);
            if(h==0)continue;
            String here=x+","+z;
            var c=Atlas.at(x,z);
            check(!c.road()&&!c.span()&&!c.spur()&&!c.quay()&&!c.reserved(),"occupied "+here);
            check(leaveOpen(x,z),"tree root "+here);
            check(river.distance(x,z)>river.lightOffset(z),"shipping reserve "+here);
            if(!deck(x,z)){
                check(!c.water()&&abs(2*c.y()+2-h)<=3,"bank cut "+here);
                if((h&1)!=0)steps++;
                if(saved!=null)saved.path(x,z,h);
            }else check(tread(x,z)==0&&c.bed()<=Y-1,"deck cut "+here);
            int east=top(x+1,z),south=top(x,z+1);
            check((east==0||abs(east-h)<=1)&&(south==0||abs(south-h)<=1),"step "+here);
            cells++;
        }
        // Walk the reverse route too. A half-course down is also a half-course up.
        for(int x=TURN-1;x<=TURN+1;x++){
            int start=FORK+(x<TURN?1:0);
            var road=Atlas.at(x,start-1);
            check(road.road()&&!road.span()&&road.route()==Routes.KING,"wrong fork "+x);
            check(abs(2*road.y()+2+(road.step()?1:0)-top(x,start))<=1,"shoulder "+x);
            for(int z=start;z<=centre(TURN);z++)check(tread(x,z)==170,"gap "+x+","+z);
        }
        for(int x=TURN;x<=X;x++){
            int z=centre(x);
            check(x==TURN||abs(z-centre(x-1))<=1,"broken bend "+x);
            for(int i=-1;i<=1;i++)check(top(x,z+i)>0,"narrow aisle "+x);
        }
        for(int x=X-1;x<=X;x++)for(int z=Z-2;z<=Z+2;z++)
            check(deck(x,z)&&top(x,z)==132,"boarding "+x+","+z);
        check(steps>30&&Atlas.at(5710,2637).span(),"missing hill or arch");
        return cells;
    }

    private static Tile built(int x,int y,int z){
        boolean ladder=abs(z-Z)==9;
        if(x==X+1){
            if(y<=63)return Tile.WATER;
            return ladder&&y<=65?Tile.RUNG:Tile.AIR;
        }
        if(y>=66)return Tile.AIR;
        if(x==X&&ladder)return Tile.POST;
        return deck(x,z)&&y==65?Tile.DECK:Tile.OTHER;
    }
    private static int failClosed(){
        record Cell(int x,int y,int z){}
        var required=new HashSet<Cell>();
        check(inspect((x,y,z)->{required.add(new Cell(x,y,z));return built(x,y,z);}),"intact landing");
        for(var c:required)check(!inspect((x,y,z)->x==c.x&&y==c.y&&z==c.z?Tile.OTHER:built(x,y,z)),
                "missing state admitted "+c);
        for(int z:new int[]{2745,2763})for(int y=64;y<66;y++)
            check(required.contains(new Cell(5707,y,z)),"missing ladder check");
        for(int x=5705;x<=5706;x++)for(int z=2752;z<=2756;z++)for(int y=65;y<=69;y++)
            check(required.contains(new Cell(x,y,z)),"missing boarding check");
        check(!inspect((x,y,z)->y<=63?Tile.WATER:Tile.AIR),"old shoreline opened");
        return required.size();
    }
    private static int berth(Saved saved){
        int poses=0;
        // A straight departure in either direction, including the wide beam
        // passing both rungs. Backing beside the post must work at every step.
        Set<Long> sounded=new HashSet<>(),surveyed=new HashSet<>();
        for(float yaw:new float[]{0,180})for(int eighth=-144;eighth<=144;eighth++){
            var hull=new PassageClearance.Footprint(ShipFrame.of(5711.875,2754.5+eighth*.125,yaw));
            check(hull.scan((x,z,keel)->{
                if(keel&&sounded.add(((long)x<<32)|z)){
                    var c=Atlas.at(x,z);
                    check(c.water()&&!c.span()&&c.bed()<=61&&x>X,"keel "+x+","+z);
                }
                if(x==5707&&abs(z-2754)==9){
                    check(Outflow.channels[1].distance(x,z)>Outflow.channels[1].lightOffset(z),"rung in channel");
                    check(!hull.overlaps(x+.125,z+.5,.125,.5,false),"ladder clip");
                }
                if(saved!=null&&abs(z-Z)<=13&&surveyed.add(((long)x<<32)|(z<<1)|(keel?1:0)))
                    saved.clear(x,z,keel);
                return CLEAR;
            })==CLEAR,"hull sweep");
            poses++;
        }
        return poses;
    }
    public static void main(String... args){
        var saved=args.length==0?null:new Saved(Path.of(args[0]));
        int cells=walkway(saved),required=failClosed(),poses=berth(saved);
        if(saved!=null)saved.pier();
        System.out.printf("SouthLandingCheck OK path+deck=%d required=%d hullPoses=%d survey=%s%n",
                cells,required,poses,saved==null?"chart":"saved");
    }

    // Read-only, limited to the QA path and mooring. Vanilla 1.20.1 uses
    // padded palette entries and Zlib region chunks.
    static final class Saved implements SouthLanding.Survey {
        final Path folder;
        final Map<Integer,String[]> chunks=new HashMap<>();
        final Set<String> notices=new HashSet<>();
        final Map<Long,String> spindleSigns=new HashMap<>();
        Saved(Path folder){this.folder=folder;}
        private String[] load(int cx,int cz){
            String[] states=new String[32*256];
            var path=folder.resolve("r."+(cx>>5)+"."+(cz>>5)+".mca");
            try(var f=new RandomAccessFile(path.toFile(),"r")){
                f.seek(4L*((cx&31)+32*(cz&31)));
                int loc=f.readInt();
                check(loc!=0,"missing chunk "+cx+","+cz);
                f.seek((loc>>>8)*4096L);
                int len=f.readInt();
                check(len>1&&len+4<=(loc&255)*4096&&f.readUnsignedByte()==2,"invalid chunk");
                byte[] buf=new byte[len-1];f.readFully(buf);
                try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(buf)))){
                    var root=NbtIo.read(in);
                    check(root.getInt("xPos")==cx&&root.getInt("zPos")==cz&&root.getString("Status").endsWith("full"),"unfinished chunk");
                    for(var e:root.getList("block_entities",Tag.TAG_COMPOUND)){
                        var block=(net.minecraft.nbt.CompoundTag)e;
                        if(!block.getBoolean("is_waxed"))continue;
                        String text=block.getCompound("front_text").getList("messages",Tag.TAG_STRING).toString();
                        long stamp=net.minecraft.core.BlockPos.asLong(block.getInt("x"),block.getInt("y"),block.getInt("z"));
                        if(stamp!=0&&stamp==block.getCompound("ForgeData").getLong("crownatlas:spindle_landing_v1"))
                            spindleSigns.put(stamp,text);
                        for(String key:new String[]{"slope","vineyard","pier","bay"})
                            if(text.contains("journey.crownatlas.south_landing."+key))notices.add(key);
                    }
                    for(var s:root.getList("sections",Tag.TAG_COMPOUND)){
                        var section=(net.minecraft.nbt.CompoundTag)s;
                        int y0=16*section.getByte("Y");
                        if(y0<48||y0>80)continue;
                        var blocks=section.getCompound("block_states");
                        var palette=blocks.getList("palette",Tag.TAG_COMPOUND);
                        int n=palette.size();if(n==0)continue;
                        String[] names=new String[n];
                        for(int i=0;i<n;i++){
                            var state=palette.getCompound(i);
                            var props=state.getCompound("Properties");
                            String id=state.getString("Name").replace("minecraft:","");
                            if(id.equals("water")&&!props.getString("level").equals("0"))id="flow";
                            if(id.equals("ladder")&&!props.getString("waterlogged").equals("false"))id="wet_rung";
                            if(id.equals("ladder")||id.endsWith("_wall_sign"))id+="/"+props.getString("facing");
                            if(id.endsWith("_slab"))id+="/"+props.getString("type");
                            names[i]=id;
                        }
                        int bits=max(4,32-Integer.numberOfLeadingZeros(n-1)),per=64/bits;
                        long[] data=blocks.getLongArray("data");
                        for(int y=max(62,y0);y<=min(93,y0+15);y++)for(int k=0;k<256;k++){
                            int offset=(y-y0)*256+k;
                            int id=n==1?0:(int)(data[offset/per]>>>((offset%per)*bits))&((1<<bits)-1);
                            states[(y-62)*256+k]=names[id];
                        }
                    }
                }
            }catch(IOException io){throw new UncheckedIOException(io);}
            return states;
        }
        String at(int x,int y,int z){
            String[] chunk=chunks.computeIfAbsent((x>>4)*65536+(z>>4),key->load(x>>4,z>>4));
            return Objects.requireNonNull(chunk[(y-62)*256+(z&15)*16+(x&15)],"missing block");
        }
        @Override public Tile read(int x,int y,int z){
            return switch(at(x,y,z)){
                case "spruce_planks","oak_planks" -> Tile.DECK;
                case "spruce_log" -> Tile.POST;
                case "ladder/east" -> Tile.RUNG;
                case "water" -> Tile.WATER;
                case "air","cave_air" -> Tile.AIR;
                default -> Tile.OTHER;
            };
        }
        private static final Set<String> SURFACE=Set.of("packed_mud","coarse_dirt","rooted_dirt","andesite","stone_bricks");
        void path(int x,int z,int h){
            int top=(h-1)/2;
            String block=at(x,top,z);
            check((h&1)==1?block.endsWith("_slab/bottom"):SURFACE.contains(block),
                    "floor "+x+","+z+" "+block);
            for(int y=top+1;y<=top+3;y++)check(read(x,y,z)==Tile.AIR,"canopy "+x+","+y+","+z);
        }
        void clear(int x,int z,boolean keel){
            if(keel)for(int y=62;y<=63;y++)check(read(x,y,z)==Tile.WATER,"low water "+x+","+z);
            for(int y=keel?64:71;y<=86;y++){
                Tile t=read(x,y,z);
                check(t==Tile.AIR||x==5707&&abs(z-Z)==9&&y<=65&&t==Tile.RUNG,"obstruction "+x+","+y+","+z);
            }
        }
        void pier(){
            check(inspect(this),"saved pier");
            for(int x=ROOT;x<=X;x++)for(int z=Z-11;z<=Z+11;z++)if(deck(x,z)){
                boolean post=x==X&&abs(z-Z)==9;
                check(read(x,Y-1,z)==(post?Tile.POST:Tile.DECK),"deck "+x+","+z);
            }
            check(at(5573,86,2701).equals("spruce_wall_sign/north")&&at(5687,67,2756).equals("spruce_wall_sign/west")
                    &&notices.size()==4,"missing notice");
        }
    }
}
