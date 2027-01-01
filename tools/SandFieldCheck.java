package cn.crownatlas;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.InflaterInputStream;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandField.*;
import static java.lang.Math.*;

/** No server, edits or synthetic terrain. Run without arguments for the
 * survey, with a closed field QA region directory to verify actual standards,
 * or with a pre-field region directory and 'legacy' for untouched terrain. */
public final class SandFieldCheck {
    private final Saved saved;
    private int checks,visible,shots;
    private double grade,flank,margin=99;
    SandFieldCheck(Saved saved){this.saved=saved;}
    private void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    // SlopingStreet.bank adds a half-course only on the low side of a
    // one-block rise. The actual cut, material and air are checked on disk.
    private static final int[] CORNER={1,3,2,9,0,6,8,12,4};
    private static double bank(int x,int z){
        var c=Atlas.at(x,z);
        int high=0,low=0,relief=0;
        for(int j=0;j<9;j++){
            var n=Atlas.at(x+j%3-1,z+j/3-1);
            int d=n.y()-c.y();
            if(d>0)high|=CORNER[j];
            if(d<0)low|=CORNER[j];
            relief=max(relief,abs(d));
        }
        return c.y()+1+(high>0&&high<15&&low==0&&relief==1?.5:0);
    }
    double marchFeet(int x,int z){
        return ground(x,z,true);
    }
    private double feet(int x,int z){
        return ground(x,z,false);
    }
    private double ground(int x,int z,boolean march){
        var c=Atlas.at(x,z);
        if(c.water()||c.road()||c.quay()||c.spur()||c.span()||c.reserved()||c.district()!=7)
            throw new AssertionError("not open sandstone "+x+","+z+" "+c);
        return saved==null?bank(x,z):march?saved.open(x,z):saved.feet(x,z);
    }
    private void place(Vec3 p){
        double y=feet((int)floor(p.x),(int)floor(p.z));
        if(p.y!=y||!inside(p))throw new AssertionError("foot "+p+" actual="+y);
        checks++;
    }
    private void step(double y,double previous,int x,int z){
        grade=max(grade,abs(y-previous));
        if(grade>.6)throw new AssertionError("step "+x+","+z+" "+previous+" -> "+y);
        checks++;
    }
    private void walk(){
        check(RealmAtlas.of(123)==RealmAtlas.WHEAT&&RealmAtlas.of(134)==RealmAtlas.COPPER&&
                RealmAtlas.of(135)==RealmAtlas.COPPER,"jurisdictions");
        var north=CoachMotion.station(134,123);
        var south=CoachMotion.station(134,135);
        check(north.x()==11601.5&&north.z()==7996.5&&south.x()==11721.5&&
                south.z()==8116.5&&south.y()==71&&south.yaw()==0,"wrong stands");
        var road=CoachMotion.route(134,135);
        double y=71;
        for(int z=8116;z<=8209;z++){
            var p=road.at(134,z-8116);
            var c=Atlas.at(11721,z);
            check(abs(p.x()-11721.5)<.01&&abs(p.z()-z-.5)<.01&&c.road()&&!c.span()&&!c.water(),"southbound road");
            double h=saved==null?c.y()+1+(c.step()?.5:0):saved.feet(11721,z);
            if(z==8124)check(h==71,"changed starting height");
            step(h,y,11721,z);y=h;
        }
        for(int x=11722;x<=11742;x++){
            var c=Atlas.at(x,8209);
            double h=saved!=null?saved.feet(x,8209):c.road()?c.y()+1+(c.step()?.5:0):bank(x,8209);
            step(h,y,x,8209);y=h;
        }
        place(watch());place(center());
        check(watch().equals(new Vec3(11742.5,y,8209.5))&&watch().z==center().z&&center().x-watch().x==23,
                "turn east from south road");
        for(int z=8205;z<=8213;z++)check(feet(11742,z)==70,"uneven flag approach");
        for(int side=1;side<=2;side++){
            var p=Vec3.atBottomCenterOf(flag(side));
            place(p);
            check(p.x==watch().x&&p.z-watch().z==(side==1?-4:4),"reversed standards");
        }
        check(!inside(null)&&!inside(center().add(35.1,0,0))&&!inside(center().add(0,11,0))&&
                !inside(new Vec3(11721.5,71,8209.5))&&!inside(center().add(0,0,Double.NaN)),"field bounds");
        for(int m=0;m<160;m++){
            var a=road.at(134,m);
            check(!inside(new Vec3(a.x()+5,71,a.z())),"formation reaches passengers");
        }
    }
    private boolean sight(Vec3 p){
        for(int j=1;j<100;j++){
            var v=watch().lerp(p,j*.01);
            if(feet((int)floor(v.x),(int)floor(v.z))>=v.y+1.5)return false;
        }
        return true;
    }
    private void ranks(){
        // Two metres each side of the formation for sidesteps and recovery.
        // A fighter can climb a single block off-line; keep every assigned
        // file and the pedestrian approach within a normal walking step.
        for(int x=11757;x<=11775;x++)for(int z=8183;z<=8235;z++){
            double h=feet(x,z);
            if(x>11757)flank=max(flank,abs(h-feet(x-1,z)));
            if(z>8183)flank=max(flank,abs(h-feet(x,z-1)));
            if(flank>1.01)throw new AssertionError("flank blocked at "+x+","+z);
        }
        var posts=new HashSet<Vec3>();
        for(int i=0;i<24;i++){
            var p=post(i);var a=approach(i);
            place(p);place(a);
            int local=i%6,sign=local<3?-1:1;
            boolean bow=local==2||local==4;
            int depth=bow?20:local==0||local==3?12:16;
            check(posts.add(p)&&posts.add(a)&&p.x==11759.5+4*(i/6)+(bow?2:0)&&
                    p.z-center().z==depth*sign&&a.z-p.z==sign*5&&p.x==a.x,"colliding or reversed ranks");
            if(sight(p))visible++;
            else check(depth>12,"front rank obscured from verge");
            int x=(int)floor(p.x);
            double last=a.y;
            for(int j=0;j<=depth+5;j++){
                int z=(int)floor(a.z)-j*sign;
                double h=feet(x,z);
                step(h,last,x,z);last=h;
            }
        }
        for(int g=0;g<4;g++){
            var a=post(6*g+2);var b=post(6*g+4);
            check(a.x==b.x&&b.z-a.z==40,"staggered shooting lane");
            for(int i=0;i<24;i++)
                if(i%6!=2&&i%6!=4)check(abs(post(i).x-a.x)>=2,"file blocks bow");
            lane((int)a.x,(int)a.z,(int)b.z);
            for(int r=3;r<=8;r++)lane((int)a.x,(int)center().z-r,(int)center().z+r);
        }
        check(visible>=20&&margin>.3,"masked files visible="+visible+" bow margin="+margin);
    }
    private void lane(int x,int start,int end){
        double a=feet(x,start),b=feet(x,end);
        for(int z=start;z<=end;z++)for(int dx=-1;dx<=1;dx++){
            double ray=a+1.5+(b-a)*(z-start)/(end-start);
            margin=min(margin,ray-feet(x+dx,z));shots++;
        }
    }
    public static void main(String[] args){
        if(args.length>2||args.length==2&&!args[1].equals("legacy"))
            throw new IllegalArgumentException("SandFieldCheck [region-directory [legacy]]");
        var c=new SandFieldCheck(args.length==0?null:new Saved(Path.of(args[0])));
        c.walk();c.ranks();
        if(c.saved!=null)c.check(c.saved.banners==(args.length==2?0:30),"standard blocks="+c.saved.banners);
        System.out.printf(Locale.ROOT,"SAND_FIELD_OK source=%s checks=%d approach=114 turn=8209 offset=44 "+
                "front=24 ranks=48 grade=%.2f flank=%.2f visible=%d bowCells=%d margin=%.3f flags=%s%n",
                c.saved==null?"survey":args.length==2?"legacy":"region",c.checks,c.grade,c.flank,c.visible,c.shots,c.margin,
                c.saved==null?"-":c.saved.banners);
    }

    /** Read only the relevant vertical band of zlib-compressed 1.20.1
     * chunks. A .6 m wide actor at a block centre touches all four outer
     * quarters of a sloping tile, hence its highest corner is the sole. */
    static final class Saved {
        private final Path dir;
        private final Map<Integer,double[]> chunks=new HashMap<>();
        private int banners;
        Saved(Path dir){this.dir=dir;}
        private static final Set<String> GROUND=Set.of("red_sandstone","orange_terracotta","terracotta","sandstone",
                "gravel","mud_bricks","stone_bricks","polished_granite","packed_mud","andesite","cobblestone");
        private static final double[] CUT=cuts();
        private static double[] cuts(){
            var y=new double[173];int n=28;
            Arrays.fill(y,159,173,1);
            for(int band=0;band<=1;band++)for(int v=1;v<80;v++){
                int mask=0,drop=2;boolean soft=false;
                for(int k=0,q=v;k<4;k++,q/=3){
                    if(q%3==2)mask|=1<<k;
                    if(q%3==1)soft=true;
                    drop=min(drop,q%3);
                }
                y[soft?++n:14*band+mask]=(band+1)*.5-drop*.25;
            }
            return y;
        }
        private static String banner(int x,int y,int z){
            int side=z==flag(1).getZ()?1:z==flag(2).getZ()?2:0;
            if(side==0)return null;
            int dx=x-flag(side).getX(),h=y-flag(side).getY();
            boolean north=side==1;
            if(dx==0&&h>=0&&h<=6){
                if(h==0)return north?"mossy_stone_bricks":"cut_red_sandstone";
                return h==6?"lantern":"stripped_dark_oak_log";
            }
            if(dx==3&&(h==5||h==(north?3:4)))return north?"lime_wool":"orange_wool";
            if((dx==1||dx==2)&&h>=3&&h<=5){
                if(h!=4)return north?"lime_wool":"orange_wool";
                return north?"yellow_wool":dx==1?"brown_wool":"white_wool";
            }
            return null;
        }
        private double[] load(int x,int z){
            double[] out=new double[256];int mask=0;
            int[] highest=new int[256];
            var file=dir.resolve("r."+(x>>5)+"."+(z>>5)+".mca");
            try(var f=new RandomAccessFile(file.toFile(),"r")){
                f.seek(4L*((x&31)+32*(z&31)));
                int at=f.readInt();
                if(at==0)throw new IOException("absent "+x+","+z);
                f.seek((at>>>8)*4096L);int size=f.readInt();
                if(size<=1||size+4>(at&255)*4096||f.readUnsignedByte()!=2)throw new IOException("invalid chunk");
                var buf=new byte[size-1];f.readFully(buf);
                try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(buf)))){
                    var root=NbtIo.read(in);
                    if(root.getInt("xPos")!=x||root.getInt("zPos")!=z||!root.getString("Status").endsWith("full"))
                        throw new IOException("unfinished "+x+","+z);
                    var all=root.getList("sections",Tag.TAG_COMPOUND);
                    for(int j=0;j<all.size();j++){
                        var section=all.getCompound(j);int h=section.getByte("Y")*16;
                        if(h!=64&&h!=80)continue;
                        mask|=h==64?1:2;
                        var b=section.getCompound("block_states");var palette=b.getList("palette",Tag.TAG_COMPOUND);
                        int n=palette.size(),bits=max(4,32-Integer.numberOfLeadingZeros(n-1)),per=64/bits;
                        double[] tops=new double[n];String[] names=new String[n];var data=b.getLongArray("data");
                        for(int k=0;k<n;k++){
                            var p=palette.getCompound(k);var name=p.getString("Name");var props=p.getCompound("Properties");
                            names[k]=name;
                            if(name.equals("minecraft:air")||name.equals("minecraft:cave_air"))continue;
                            if(name.startsWith("crownatlas:pave_"))tops[k]=CUT[Integer.parseInt(props.getString("cut"))];
                            else if(name.startsWith("minecraft:")&&GROUND.contains(name.substring(10)))tops[k]=1;
                            else if(name.endsWith("_slab")&&props.getString("type").equals("bottom")
                                    &&props.getString("waterlogged").equals("false"))tops[k]=.5;
                            else tops[k]=Double.NaN;
                        }
                        for(int q=0;q<4096;q++){
                            int id=n==1?0:(int)(data[q/per]>>>((q%per)*bits))&((1<<bits)-1);
                            if(tops[id]==0)continue;
                            int i=q&255,y=h+(q>>8),wx=x*16+(i&15),wz=z*16+(i>>4);
                            String wanted=banner(wx,y,wz);
                            if(wanted!=null){
                                if(!names[id].equals("minecraft:"+wanted))
                                    throw new IOException("wrong standard at "+wx+","+y+","+wz+" "+names[id]);
                                banners++;
                            }else if(y>highest[i]){
                                highest[i]=y;out[i]=y+tops[id];
                            }
                        }
                    }
                }
                if(mask!=3)throw new IOException("incomplete sections");
            }catch(IOException ex){throw new UncheckedIOException(ex);}
            return out;
        }
        double open(int x,int z){
            double h=chunks.computeIfAbsent((x>>4)*65536+(z>>4),i->load(x>>4,z>>4))[(z&15)*16+(x&15)];
            if(!(h>=66&&h<=74))throw new AssertionError("unknown or blocked on approach at "+x+","+z+" top="+h);
            return h;
        }
        double feet(int x,int z){
            double h=open(x,z);
            if(!(h>=67&&h<=72))throw new AssertionError("unknown or blocked at "+x+","+z+" top="+h);
            return h;
        }
    }
}
