package cn.crownatlas;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.InflaterInputStream;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestRoute.*;
import static java.lang.Math.*;

/** With no arguments, check the march itself. An optional completed QA
 * region directory also checks the foot, coach and spectator envelopes. */
final class WestRouteCheck {
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }
    private static double d(Vec3 a,Vec3 b){return hypot(a.x-b.x,a.z-b.z);}
    private final CoachMotion.Line line=CoachMotion.route(134,123);
    private final CoachMotion.Pose[] axis=new CoachMotion.Pose[278*8+1];
    private final Saved saved;
    private double tight=Double.POSITIVE_INFINITY,road=tight,tail,step,error;
    private int samples;
    private WestRouteCheck(Saved saved){this.saved=saved;}

    // The coach centre is monotone in x here. Compare to the original
    // survey, not a straight east-west line across the inside of a bend.
    private double bank(Vec3 a){
        int l=0,r=axis.length-1;
        while(r-l>1){
            int m=(l+r)/2;
            if(axis[m].x()>a.x)l=m;else r=m;
        }
        var p=axis[l];
        double angle=toRadians(p.yaw());
        return (a.x-p.x())*cos(angle)+(a.z-p.z())*sin(angle);
    }

    private void plan(Plan plan,int ticks,int front,int rear){
        int end=duration(plan),leaders=0,tails=0;
        check(end==ticks,"phase length "+plan+" "+end);
        Vec3[] atTick=new Vec3[24];
        double[] y=new double[24];
        for(int t=0;t<=end;t++){
            for(int i=0;i<24;i++){
                var p=at(i,plan,t);
                if(t>0){
                    double stride=d(atTick[i],p);
                    check(stride<=.16001,"step");
                    if(stride<1e-6)check(p.equals(at(i,plan,end)),"early pause");
                }else{
                    check(p.equals(at(i,Plan.PASS,0))&&p.equals(at(i,plan,-1)),"changed muster");
                }
                for(int j=0;j<i;j++)tight=min(tight,d(atTick[j],p));
                atTick[i]=p;
                samples++;
                // Only the west contingent turning into the south field
                // may cross. No one can be posted on the carriage lane.
                boolean turn=plan==Plan.BATTLE&&SandFront.side(i)==1
                        &&abs(p.x-11440.5)<.25&&p.z>=7997.5&&p.z<8004;
                if(!turn){
                    double offset=bank(p);
                    if(plan!=Plan.BATTLE||t<500)
                        check(SandFront.side(i)==1?offset<0:offset>0,"wrong bank");
                    road=min(road,abs(offset));
                }
                if(saved!=null){
                    double sole=saved.foot(p.x,p.z,.31);
                    error=max(error,abs(sole-p.y));
                    if(t>0)step=max(step,abs(sole-y[i]));
                    y[i]=sole;
                }
            }
            if(leaders==0&&atTick[0].x>=atTick[3].x)leaders=t;
            if(tails==0&&atTick[20].x>=atTick[22].x)tails=t;
            tail=max(tail,max(d(atTick[0],atTick[20]),d(atTick[3],atTick[22])));
        }
        check(leaders==front&&tails==rear,"crossing "+plan+" "+leaders+" "+tails);
        for(int i=0;i<24;i++){
            var last=atTick[i];
            check(last.equals(at(i,plan,Integer.MAX_VALUE)),"no stopped pose");
            if(plan==Plan.BATTLE){
                double depth=SandFront.bow(i)?20:i%3==0?12:16;
                check(last.x==CENTER.x+(SandFront.side(i)==1?-depth:depth)
                        &&last.z==8030.5-(i/6)*4,"misplaced rank "+i);
                if(saved!=null)saved.view(last);
            }else{
                var camp=camp(SandFront.side(i));
                check((last.x>WATCH.x)==(SandFront.side(i)==1),"wrong camp");
                check(abs(last.x-camp.x)<=5&&abs(last.z-camp.z)==2,"outside camp");
                check(facing(i)==(last.z<camp.z?0:180),"facing away from aisle");
                check(last.equals(at(i,Plan.PASS,duration(Plan.PASS))),"different camp");
                if(saved!=null){
                    check(saved.foot(last.x,last.z,.31)==last.y,"camp seat "+i);
                    check(saved.foot(camp.x,camp.z,.31)==camp.y,"aisle");
                }
            }
            follow(i,plan);
        }
    }

    // A man held up in traffic should round the same corners rather than
    // stride across the loop to his time-indexed mark. Feed the final
    // order from muster onwards, with the actual .32 walking dead band.
    private void follow(int i,Plan plan){
        int end=duration(plan);
        var p=at(i,plan,0);
        boolean north=false,south=false;
        for(int t=0;t<=end+10;t++){
            var aim=goal(i,plan,end,p);
            double span=d(aim,p);
            check(span<=1.31,"shortcut");
            if(span<.32)break;
            var next=p.lerp(aim,.16/span);
            if(saved!=null){
                var probe=p.lerp(aim,min(1,.83/span));
                double delta=saved.foot(probe.x,probe.z,.31)-saved.foot(p.x,p.z,.31);
                check(abs(delta)<=1.01,"unwalkable next order");
            }
            p=next;
            north|=p.z<7993&&p.x>11455&&p.x<11467;
            south|=p.z>8017&&abs(p.x-(SandFront.side(i)==1?11440.5:11480.5))<.5;
        }
        check(d(p,at(i,plan,end))<.32,"did not regroup "+plan+" "+i+" "+p);
        check(north==(plan==Plan.DETOUR&&SandFront.side(i)==1),"missed byway");
        check(south==(plan==Plan.BATTLE),"missed field");
    }

    private void run(){
        check(line!=null&&line.length()>278,"Goldvale road");
        for(int i=0;i<axis.length;i++)axis[i]=line.at(134,i*.125);
        for(int x=11439;x<=11488;x++)for(int z=8014;z<=8034;z++){
            var c=Atlas.at(x,z);
            check(!(c.reserved()||c.water()||c.road()||c.span()||c.quay()||c.spur()),"field overwritten");
        }
        if(saved!=null)saved.road(line);
        check(roadEnd(Plan.PASS)==1251&&roadEnd(Plan.DETOUR)==1316,"camp turns");
        plan(Plan.PASS,1533,626,805);
        plan(Plan.DETOUR,1582,647,825);
        plan(Plan.BATTLE,822,0,0);
        check(tight>=1.7&&tail<28.61,"column spacing "+tight+" / "+tail);
        check(road>1.06,"carriage clearance "+road);
        check(step<=.6&&error<.60,"grade "+step+" sole error "+error);
        var survey=saved==null?"line":String.format(Locale.ROOT,"region chunks=%d step=%.3f error=%.3f",
                saved.chunks.size(),step,error);
        System.out.printf(Locale.ROOT,"WEST_ROUTE_OK source=%s soldiers=24 samples=%d gap=%.3f tail=%.3f "
                +"bank=%.3f pass=1533 detour=1582 battle=822%n",survey,samples,tight,tail,road);
    }
    public static void main(String[] args){
        if(args.length>1)throw new IllegalArgumentException("WestRouteCheck [region-directory]");
        new WestRouteCheck(args.length==0?null:new Saved(Path.of(args[0]))).run();
    }

    /** Read-only zlib chunks. Only retain surface codes, rejecting water,
     * unknown obstructions, absent chunks and cells outside this survey. */
    private static final class Saved {
        final Path dir;
        final Map<Long,int[]> chunks=new HashMap<>();
        Saved(Path dir){this.dir=dir;}

        void road(CoachMotion.Line line){
            double previous=0;
            for(int i=0;i<=270*8;i++){
                var pose=line.at(134,i*.125);
                double y=foot(pose.x(),pose.z(),.72);
                if(i>0)check(abs(y-previous)<=.6,"coach step");
                previous=y;
            }
            var p=new Vec3(11721.5,71,8124.5);
            double y=foot(p.x,p.z,.31);
            check(y==p.y,"start");
            for(Vec3 end:List.of(new Vec3(11721.5,0,7996.5),new Vec3(11521.5,0,7996.5),
                    new Vec3(11481.5,0,7997.5),new Vec3(11460.5,0,7998.5),WATCH)){
                int n=(int)ceil(d(p,end)*8);
                for(int i=1;i<=n;i++){
                    var a=p.lerp(end,i/(double)n);
                    double sole=foot(a.x,a.z,.31);
                    check(abs(sole-y)<=.6,"approach step");
                    y=sole;
                }
                p=end;
            }
            check(y==WATCH.y,"watch height");
        }
        void view(Vec3 post){
            var eye=WATCH.add(0,1.62,0);
            var body=new Vec3(post.x,foot(post.x,post.z,.31)+1.35,post.z);
            int n=(int)ceil(d(eye,body)*4);
            for(int i=0;i<=n;i++){
                var a=eye.lerp(body,i/(double)n);
                check(a.y>foot(a.x,a.z,.03),"field hidden from watch");
            }
        }

        // Quarter-cell collision mesh. A block-wide height alone would
        // miss a high edge or false step on sloped paving near a railing.
        private static final int SLAB=173;
        private static final double[][] TOP=new double[SLAB+1][16];
        static {
            Arrays.fill(TOP[0],1);Arrays.fill(TOP[SLAB],.5);
            int soft=28;
            for(int band=0;band<2;band++)for(int v=1;v<80;v++){
                int mask=0;boolean mid=false;
                double[] corners=new double[4];
                for(int i=0,q=v;i<4;i++,q/=3){
                    int drop=q%3;
                    if(drop==2)mask|=1<<i;
                    if(drop==1)mid=true;
                    corners[i]=.5*(band+1)-.25*drop;
                }
                mesh(mid?++soft:14*band+mask,corners);
            }
            for(int mask=1;mask<=14;mask++){
                int count=Integer.bitCount(mask),tip=count==1?mask:15-mask;
                double[] corners=new double[4];
                for(int i=0;i<4;i++)
                    corners[i]=(count==1||count==3)&&(tip&(5<<(i&1)))==0?.5:(mask&(1<<i))==0?1:0;
                mesh(158+mask,corners);
            }
        }
        private static void mesh(int code,double[] h){
            double centre=(h[0]+h[1]+h[2]+h[3])*.25;
            for(int j=0;j<=4;j++)for(int i=0;i<=4;i++){
                double x=i*.25,z=j*.25;
                double y=z<=x&&x+z<=1?h[0]*(1-x-z)+h[1]*(x-z)+centre*(2*z)
                        :x<=z&&x+z<=1?h[0]*(1-x-z)+h[3]*(z-x)+centre*(2*x)
                        :x>=z?h[1]*(x-z)+h[2]*(x+z-1)+centre*(2-2*x)
                        :h[3]*(z-x)+h[2]*(x+z-1)+centre*(2-2*z);
                for(int b=max(0,j-1);b<=min(j,3);b++)for(int a=max(0,i-1);a<=min(i,3);a++)
                    TOP[code][a+b*4]=max(y,TOP[code][a+b*4]);
            }
        }
        double foot(double x,double z,double r){
            int left=(int)floor((x-r)*4),right=(int)ceil((x+r)*4);
            int north=(int)floor((z-r)*4),south=(int)ceil((z+r)*4);
            double y=0;
            for(int j=north;j<south;j++)for(int i=left;i<right;i++){
                int cx=i>>6,cz=j>>6;
                long key=((long)cx<<32)|(cz&0xffffffffL);
                var chunk=chunks.get(key);
                if(chunk==null)chunks.put(key,chunk=load(cx,cz));
                int tile=chunk[(j>>2&15)*16+(i>>2&15)];
                if(tile<=0)throw new AssertionError("blocked or absent at "+x+","+z);
                y=max(y,(tile>>8)+TOP[tile&255][(j&3)*4+(i&3)]);
            }
            return y;
        }

        private static final Set<String> LAND=Set.of("red_sandstone","orange_terracotta","terracotta",
                "sandstone","gravel","mud_bricks","stone_bricks","polished_granite","packed_mud","andesite",
                "cobblestone","sand","stone","red_sand","dirt","coarse_dirt","grass_block","rooted_dirt",
                "tuff","cobbled_deepslate","brown_terracotta","smooth_sandstone","red_terracotta","light_gray_terracotta");
        private static int surface(CompoundTag cell){
            var name=cell.getString("Name");
            var props=cell.getCompound("Properties");
            if(name.startsWith("crownatlas:pave_")){
                int code=Integer.parseInt(props.getString("cut"));
                check(code>0&&code<SLAB,"paving");
                return code;
            }
            if(!name.startsWith("minecraft:"))return -1;
            var key=name.substring(10);
            if(LAND.contains(key))return 0;
            if(key.endsWith("_slab")&&"bottom".equals(props.getString("type"))
                    &&"false".equals(props.getString("waterlogged")))return SLAB;
            return switch(key){
                case "air","cave_air","void_air","grass","tall_grass","dead_bush","fern","poppy",
                        "cornflower","oxeye_daisy","dandelion","lily_of_the_valley","red_mushroom","brown_mushroom"->-2;
                default->-1;
            };
        }
        private int[] load(int x,int z){
            int[] out=new int[256],high=new int[256];
            var file=dir.resolve("r."+(x>>5)+"."+(z>>5)+".mca");
            try(var f=new RandomAccessFile(file.toFile(),"r")){
                f.seek(4L*((x&31)+32*(z&31)));
                int loc=f.readInt();
                if(loc==0)throw new IOException("missing chunk "+x+","+z);
                f.seek((loc>>>8)*4096L);
                int size=f.readInt();
                if(size<=1||size+4>(loc&255)*4096||f.readUnsignedByte()!=2)throw new IOException("unexpected chunk");
                var buf=new byte[size-1];f.readFully(buf);
                try(var in=new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(buf)))){
                    var root=NbtIo.read(in);
                    if(root.getInt("xPos")!=x||root.getInt("zPos")!=z||!root.getString("Status").endsWith("full"))
                        throw new IOException("unfinished chunk "+x+","+z);
                    var sections=root.getList("sections",Tag.TAG_COMPOUND);
                    for(int j=0;j<sections.size();j++){
                        var section=sections.getCompound(j);
                        int h=section.getByte("Y")*16;
                        if(h<48||h>176)continue;
                        var b=section.getCompound("block_states");
                        var palette=b.getList("palette",Tag.TAG_COMPOUND);
                        int n=palette.size();
                        if(n==0)continue;
                        int bits=max(4,32-Integer.numberOfLeadingZeros(n-1)),per=64/bits;
                        int[] codes=new int[n];
                        for(int k=0;k<n;k++)codes[k]=surface(palette.getCompound(k));
                        if(n==1&&codes[0]==-2)continue;
                        var data=b.getLongArray("data");
                        for(int q=4095;q>=0;q--){
                            int i=q&255,y=h+(q>>8);
                            if(y<=high[i])continue;
                            int id=n==1?0:(int)(data[q/per]>>>((q%per)*bits))&((1<<bits)-1);
                            int code=codes[id];
                            if(code==-2)continue;
                            high[i]=y;
                            out[i]=code<0?-1:(y<<8)|code;
                        }
                    }
                }
            }catch(IOException e){throw new UncheckedIOException(e);}
            return out;
        }
    }
}
