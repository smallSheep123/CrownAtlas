package cn.crownatlas;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.InflaterInputStream;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import static cn.crownatlas.PassageClearance.*;
import static cn.crownatlas.PassageClearance.Status.*;
import static java.lang.Math.*;

/** Replay the production footprint at every server tick. The atlas survey
 * supplies conservative reservations. An optional read-only 'region' folder
 * adds actual Java 1.20.1 save columns around all five harbour entrances.
 * No launcher, world creation or chunk writes. */
public final class PassageClearanceCheck implements PassageClearance.Survey {
    private static final int SHALLOW=1, SOLID=2, HIGH=4;
    private static final int MASK=(1<<17)-1;
    private final long[] keys=new long[MASK+1];
    private final byte[] flags=new byte[MASK+1];
    private final Saved[] ports=new Saved[9];
    private long calls,water,overhang;
    private int least=999;
    private int failedX,failedZ;

    private static void check(boolean valid,String message){
        if(!valid)throw new AssertionError(message);
    }
    private static final class Saved {
        static final int W=80,D=160;
        final int x0,z0;
        final byte[] blocks=new byte[W*D];
        final boolean[] visited=new boolean[W*D];
        int checked,unavailable;
        Saved(Path folder,HarbourPlan h)throws IOException{
            x0=(h.x-32)&~15;
            z0=min(h.z(0,176),h.z(0,319))&~15;
            Arrays.fill(blocks,(byte)-1);
            int chunks=0;
            for(int x=x0;x<x0+W;x+=16)for(int z=z0;z<z0+D;z+=16){
                int cx=x>>4,cz=z>>4;
                Path file=folder.resolve("r."+(cx>>5)+"."+(cz>>5)+".mca");
                if(!Files.isRegularFile(file)||Files.size(file)<8192)continue;
                try(var reader=new RandomAccessFile(file.toFile(),"r")){
                    reader.seek(4L*((cx&31)+32*(cz&31)));
                    int offset=reader.readInt()>>>8;
                    if(offset==0)continue;
                    reader.seek(4096L*offset);
                    int size=reader.readInt();
                    if(size<=1||size>255*4096||reader.readUnsignedByte()!=2)continue;
                    byte[] data=new byte[size-1];
                    reader.readFully(data);
                    try(var in=new DataInputStream(new InflaterInputStream(new java.io.ByteArrayInputStream(data)))){
                        var root=NbtIo.read(in);
                        if(!root.getString("Status").endsWith("full"))continue;
                        check(root.getInt("xPos")==cx&&root.getInt("zPos")==cz,"wrong chunk");
                        chunks++;
                        for(int dz=0;dz<16;dz++){
                            int row=x-x0+W*(z+dz-z0);
                            Arrays.fill(blocks,row,row+16,(byte)SHALLOW);
                        }
                        for(var item:root.getList("sections",Tag.TAG_COMPOUND)){
                            var section=(net.minecraft.nbt.CompoundTag)item;
                            int base=16*section.getByte("Y");
                            if(base<48||base>80)continue;
                            var states=section.getCompound("block_states");
                            var palette=states.getList("palette",Tag.TAG_COMPOUND);
                            if(palette.isEmpty())continue;
                            byte[] types=new byte[palette.size()];
                            for(int k=0;k<types.length;k++){
                                var state=palette.getCompound(k);
                                String name=state.getString("Name");
                                boolean air=name.equals("minecraft:air")||name.equals("minecraft:cave_air");
                                boolean water=name.equals("minecraft:water")&&state.getCompound("Properties").getString("level").equals("0");
                                types[k]=(byte)(air?0:water?1:2);
                            }
                            int bits=max(4,32-Integer.numberOfLeadingZeros(types.length-1)),per=64/bits;
                            long[] words=states.getLongArray("data");
                            for(int y=max(62,base);y<=min(86,base+15);y++)for(int u=0;u<256;u++){
                                int k=((y&15)<<8)+u;
                                int id=types.length==1?0:(int)(words[k/per]>>>((k%per)*bits))&((1<<bits)-1);
                                int i=x+(u&15)-x0+W*(z+(u>>4)-z0);
                                if(y==62)blocks[i]=(byte)(types[id]==1?0:SHALLOW);
                                if(y==63&&types[id]!=1)blocks[i]|=SHALLOW;
                                if(y>=64&&types[id]==2)blocks[i]|=y>=71?SOLID|HIGH:SOLID;
                            }
                        }
                    }
                }
            }
            System.out.printf("port=%d fullChunks=%d%n",h.id,chunks);
        }
        int read(int x,int z){
            int i=x-x0+W*(z-z0);
            check(x>=x0&&x<x0+W&&z>=z0&&z<z0+D,"outside sampled harbour");
            if(!visited[i]){
                visited[i]=true;
                if(blocks[i]<0)unavailable++;else checked++;
            }
            return blocks[i]<0?0:blocks[i];
        }
    }
    private byte survey(int x,int z){
        int c=LegacyFleetAudit.column(x,z);
        int mask=0;
        if(c<0){
            mask=SOLID|HIGH;
            if(c==-4)mask=SOLID;
            if(c==-5)for(var b:Atlas.tile(x,z).lights)
                if(b.kind()<2&&abs(b.x()-x)<=1&&abs(b.z()-z)<=1)mask=SOLID;
        }else{
            least=min(least,c&255);
            if((c&255)<2)mask|=SHALLOW;
            if(c>=256&&(c>>>8)-1<23)mask|=SOLID|HIGH;
        }
        for(var h:Tidewater.cities){
            if(abs(x-h.x())>32)continue;
            var plan=HarbourPlan.ALL[h.style()];
            int u=plan.u(x,z),v=plan.v(x,z);
            if(v<176||v>319)continue;
            // Include the new low finger even against a pre-finger save.
            if(u>=-23&&u<=-17&&v>=199&&v<=201)mask|=SOLID;
            var saved=ports[h.style()];
            if(saved!=null)mask|=saved.read(x,z);
        }
        return (byte)mask;
    }
    @Override public Status column(int x,int z,boolean keel){
        if(keel)water++;else overhang++;
        int slot=(x*39143+z*61997)&MASK;
        long key=((long)x<<32)^(z&0xffff_ffffL);
        if(keys[slot]!=key){keys[slot]=key;flags[slot]=survey(x,z);}
        int mask=flags[slot];
        if((mask&(keel?SHALLOW|SOLID:HIGH))==0)return CLEAR;
        failedX=x;failedZ=z;
        return (mask&SHALLOW)!=0?GROUND:OBSTACLE;
    }
    private void run(SailingLane lane){
        var course=VesselCourse.start(lane.from(),lane.to()).order(false,2,0,false);
        long begin=calls;
        do{
            if(++calls-begin>100_000)throw new AssertionError("stalled "+course);
            var f=new Footprint(ShipFrame.of(course.x(),course.z(),course.yaw()));
            var status=f.scan(this);
            if(status!=CLEAR)throw new AssertionError(status+"@"+failedX+","+failedZ+" "+course);
            if(course.arrived())break;
            course=course.tick();
        }while(true);
        System.out.printf(Locale.ROOT,"%d>%d checks=%d%n",lane.from(),lane.to(),calls-begin);
    }
    private Status chart(VesselCourse s){
        return new Footprint(ShipFrame.of(s.x(),s.z(),s.yaw())).scan(this);
    }
    private void approaches(SailingLane lane){
        int runs=0,stops=0,unsafe=0,stuck=0;
        int ticks=0;
        double far=0;
        var stations=new java.util.ArrayList<Double>();
        for(var site:SeaMarks.sites()){
            double s=lane.project(site.x()+.5,site.z()+.5,0);
            var p=lane.at(s);
            if(hypot(p.x()-site.x()-.5,p.z()-site.z()-.5)<150)stations.add(s);
        }
        for(int i=1;i<18;i++)stations.add(lane.length()*i/18);
        for(double s:stations)for(int side:new int[]{-1,1}){
            var p=lane.at(s);
            int heading=85;
            while(heading>0&&!SailingLane.safe(p.x(),p.z(),p.yaw()+side*heading))heading-=5;
            var course=new VesselCourse(lane.from(),lane.to(),s,p.x(),p.z(),p.yaw()+side*heading,
                    .5,0,true,2,false);
            if(chart(course)!=CLEAR||!SailingLane.safe(course.x(),course.z(),course.yaw()))continue;
            runs++;
            for(int j=0;j<190;j++){
                var next=course.tick();
                ticks++;
                if(chart(next)!=CLEAR){
                    if(unsafe++<3)System.out.printf("manual hazard %d,%d from %s%n",failedX,failedZ,course);
                    course=course.halt();
                    break;
                }
                course=next;
                if(course.anchor()){stops++;break;}
            }
            var target=lane.at(course.progress());
            far=max(far,hypot(target.x()-course.x(),target.z()-course.z()));
            course=course.order(false,2,0,false);
            boolean success=false;
            for(int j=0;j<1200;j++){
                var next=course.tick();
                ticks++;
                if(chart(next)!=CLEAR)next=PassageClearance.release(course,next,this::chart);
                if(next==null||next.anchor())break;
                if(hypot(course.x()-next.x(),course.z()-next.z())>.500001||abs(course.yaw()-next.yaw())>1.01)
                    throw new AssertionError("recovery jumped");
                course=next;
                var centre=lane.at(course.progress());
                if(hypot(centre.x()-course.x(),centre.z()-course.z())<1e-7&&
                        abs(IEEEremainder(centre.yaw()-course.yaw(),360))<.0001){success=true;break;}
            }
            if(!success&&stuck++<3)System.out.printf("blocked return %d,%d from %s%n",failedX,failedZ,course);
        }
        System.out.printf(Locale.ROOT,"manual %d>%d probes=%d ticks=%d guarded=%d reachedObstacle=%d stuck=%d far=%.2f%n",
                lane.from(),lane.to(),runs,ticks,stops,unsafe,stuck,far);
        check(unsafe==0&&stuck==0&&runs>=40&&far>80,"unrecoverable pilotage");
    }
    private void barrier(SailingLane lane){
        // Build an uncharted 12-block fence across the bow of a straying
        // vessel. It is not on the centre line and must never be ignored.
        double distance=lane.length()*.5;
        var p=lane.at(distance);
        var f=ShipFrame.of(p.x(),p.z(),p.yaw());
        var ship=new VesselCourse(lane.from(),lane.to(),distance,f.wx(21,0),f.wz(21,0),p.yaw(),.5,0,false,2,false);
        var initial=ShipFrame.of(ship.x(),ship.z(),ship.yaw());
        PassageClearance.Survey fence=(x,z,keel)->{
            double along=initial.v(x+.5,z+.5);
            if(keel&&along>=13.5&&along<=16.5&&abs(initial.u(x+.5,z+.5))<6)return OBSTACLE;
            return column(x,z,keel);
        };
        java.util.function.Function<VesselCourse,Status> test=s->
                new Footprint(ShipFrame.of(s.x(),s.z(),s.yaw())).scan(fence);
        check(test.apply(ship)==CLEAR,"fence overlaps initial pose");
        check(PassageClearance.release(ship,ship.tick(),s->UNLOADED)==null,"unloaded withdrawal");
        check(PassageClearance.release(ship,ship.tick(),s->OBSTACLE)==null,"solid withdrawal");
        int retries=0,steps=0;
        while(steps++<900){
            var next=ship.tick();
            if(test.apply(next)!=CLEAR){
                retries++;
                next=PassageClearance.release(ship,next,test);
                if(next==null)throw new AssertionError("fence trap "+ship);
            }
            check(!next.anchor()&&test.apply(next)==CLEAR,"fence bypass");
            check(hypot(ship.x()-next.x(),ship.z()-next.z())<=.500001&&abs(ship.yaw()-next.yaw())<1.01,"fence jump");
            ship=next;
            var goal=lane.at(ship.progress());
            if(hypot(ship.x()-goal.x(),ship.z()-goal.z())<1e-7&&ship.progress()>distance+40)break;
        }
        check(steps<=900&&retries>2,"no sustained recovery "+steps+" / "+retries);
        System.out.printf("fence %d>%d withdrawals=%d clearTicks=%d%n",lane.from(),lane.to(),retries,steps);
    }
    // Geometry plus hot chart queries, excluding Minecraft chunk/shape
    // lookups, rendering and first-use atlas construction.
    private void bench(SailingLane lane){
        var samples=new VesselCourse[128];
        for(int i=0;i<samples.length;i++){
            double distance=lane.length()*.5+i*.5;
            var p=lane.at(distance);
            samples[i]=new VesselCourse(lane.from(),lane.to(),distance,p.x(),p.z(),p.yaw(),.5,0,false,2,false);
            check(chart(samples[i].tick())==CLEAR,"warmup obstacle");
        }
        var times=new long[4096];
        for(int i=0;i<times.length;i++){
            long start=System.nanoTime();
            var next=samples[i%samples.length].tick();
            check(chart(next)==CLEAR,"benchmark obstacle");
            times[i]=System.nanoTime()-start;
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT,"hotChart %d>%d samples=%d p50=%.2f us p95=%.2f us%n",
                lane.from(),lane.to(),times.length,times[times.length/2]/1e3,times[times.length*95/100]/1e3);
    }
    private static void shapes(){
        var f=new Footprint(ShipFrame.of(.5,.5,0));
        check(!f.overlaps(5.5,.5,.5,.5,false),"flush dock is not in the hull");
        check(f.overlaps(5.49,.5,.5,.5,false),"edge scrape");
        check(!f.overlaps(5.49,.5,.125,.125,false),"narrow post outside the beam");
        check(!f.overlaps(3.5,12.5,.5,.5,false),"taper at bow");
        check(f.overlaps(7.5,-4.5,.5,.5,true),"projecting yard");
        var diagonal=new Footprint(ShipFrame.of(.5,.5,45));
        check(diagonal.overlaps(4,4,.5,.5,false),"oblique corner");
        check(f.scan((x,z,k)->x==0&&z==0?UNLOADED:CLEAR)==UNLOADED,"missing required chunk");
        check(f.scan((x,z,k)->x==12&&z==12?UNLOADED:CLEAR)==CLEAR,"outside footprint");
    }
    public static void main(String[] args)throws IOException{
        shapes();
        var check=new PassageClearanceCheck();
        boolean pilot=args.length>0&&args[0].equals("--pilot");
        if(pilot){
            for(int from:new int[]{7,4}){
                var lane=SailingLane.between(from,from+1);
                check.barrier(lane);
                check.approaches(lane);
                check.bench(lane);
            }
            return;
        }
        if(args.length>0)for(var h:Tidewater.cities)
            check.ports[h.style()]=new Saved(Path.of(args[0]),HarbourPlan.ALL[h.style()]);
        for(int from=4;from<=8;from++)for(int to=4;to<=8;to++){
            var lane=SailingLane.between(from,to);
            if(lane!=null)check.run(lane);
        }
        for(var h:Tidewater.cities){
            var port=check.ports[h.style()];
            if(port!=null)System.out.printf("port=%d savedColumns=%d surveyOnly=%d%n",h.style(),port.checked,port.unavailable);
        }
        System.out.printf("checks=%d keelColumns=%d rigOnly=%d minSurveyDepth=%d%n",check.calls,check.water,check.overhang,check.least);
    }
}
