package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.GreenWay.*;

/** Survey cottage and loom house, both clocks and the actual street/bedside save
 * boundary. Vanilla body, occupied block and visitor checks run in the client. */
public final class GreenHomeCheck {
    private static final StreetLifeRoutes.Route ROUTE=locals()[0];
    private static final int[][] STREET={{17,-10,0},{17,-6,0},{6,-6,1},{4,0,2},{-4,0,3},
            {-5,8,4},{-5,14,5},{19,-10,0},{4,8,3},{4,19,8},{7,19,9}};
    private static final int[][] INDOORS={{7,82,19},{8,83,19},{10,83,19},{12,83,19},
            {21,83,19},{21,83,17},{22,83,17}};
    private static int checks,reads,samples;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static Vec3 stop(int i){return new Vec3(STREET[i][0]+.5,82,STREET[i][1]+.5);}
    private static CompoundTag at(int i,String shift){
        var tag=new CompoundTag();
        tag.putString("shift",shift);
        tag.putInt("node",i);tag.putInt("leg",i);tag.putInt("goal",i);
        tag.putDouble("x",stop(i).x);tag.putDouble("y",82);tag.putDouble("z",stop(i).z);
        return tag;
    }
    private static StreetLife.Resident reload(CompoundTag tag)throws Exception{
        return reload(ROUTE,tag);
    }
    private static StreetLife.Resident reload(StreetLifeRoutes.Route route,CompoundTag tag)throws Exception{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,out);
        var resume=new StreetLife.Resident(route);
        resume.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        reads++;
        return resume;
    }
    private static void follow(int start,int... points){
        for(int goal:points){
            check(ROUTE.next(start,points[points.length-1])==goal,"wrong turn "+start+" to "+goal);
            start=goal;
        }
    }
    private static void street()throws Exception{
        check(GREEN.equals(ROUTE.id())&&ROUTE.night()==10&&ROUTE.outward()==6&&
                ROUTE.dayGoal(0)==6&&ROUTE.dayGoal(6)==0&&ROUTE.dayGoal(10)==0,"day work unchanged");
        check(ROUTE.stops().length==STREET.length,"street survey");
        for(int i=0;i<STREET.length;i++){
            var p=ROUTE.stops()[i];
            check(p.x()==STREET[i][0]&&p.z()==STREET[i][1]&&p.y()==82&&p.parent()==STREET[i][2],"stop "+i);
            for(int target:new int[]{0,6,10}){
                int n=i;
                for(int k=0;k<STREET.length&&n!=target;k++)n=ROUTE.next(n,target);
                check(n==target,"stranded street stop "+i);
            }
        }
        follow(0,1,2,3,4,5,6);
        follow(6,5,4,3,8,9,10);
        follow(10,9,8,3,2,1,0);
        var old=reload(at(7,"NIGHT"));
        check(old.node==7&&old.leg==7&&old.goal==10&&old.saved.equals(stop(7))&&!old.home.active(),"old shelter");
        follow(7,0,1,2,3,8,9,10);
        check(reload(at(0,"DAY")).goal==0&&new StreetLife.Resident(locals()[1]).home==null,"other jobs changed");
        check(HouseholdPlan.daytime(12499)&&!HouseholdPlan.daytime(12500)&&
                !HouseholdPlan.daytime(22999)&&HouseholdPlan.daytime(23000),"shift boundaries");
    }
    private static void circuit()throws Exception{
        var resident=reload(at(HOME,"NIGHT"));
        var home=resident.home;
        var bed=home.bed;
        List<Vec3> way=bed.way();
        check(way.size()==INDOORS.length&&way.get(0).equals(stop(10)),"street join");
        check(bed.facing()==Direction.EAST&&bed.head().equals(new BlockPos(24,83,17))&&
                bed.foot().equals(new BlockPos(23,83,17))&&HearthRest.streetBed(bed.head())&&HearthRest.streetBed(bed.foot())&&
                !HearthRest.streetBed(new BlockPos(24,83,23))&&!bed.inn(),"wrong bed");
        check(BlockPos.containing(bed.aisle()).equals(bed.foot().west()),"partitioned exit");
        home.start(stop(HOME));
        for(int i=0;i<way.size();i++){
            int[] tile=INDOORS[i];
            Vec3 a=way.get(i),b=way.get(Math.min(i+1,way.size()-1));
            check(a.equals(new Vec3(tile[0]+.5,tile[1],tile[2]+.5))&&(a.x==b.x||a.z==b.z),"wrong indoor turn");
            check(home.target(true)==i&&home.target(false)==Math.min(i+1,way.size()-1),"clock reversal");
            int n=(int)Math.round(a.subtract(b).horizontalDistance()*32);
            for(int j=0;j<=n;j++){
                Vec3 p=n==0?a:a.lerp(b,(double)j/n);
                if(i==0)p=new Vec3(p.x,p.x<7.7?82:p.x<8.2?82.5:83,p.z);
                if(p.x>12.7&&p.x<19.3)p=p.add(0,.0625,0);
                check(home.mayResume(p),"lost stair or carpet "+p);
                var data=resident.write();
                var saved=data.getCompound("rest");
                saved.putDouble("x",p.x);saved.putDouble("y",p.y);saved.putDouble("z",p.z);
                var again=reload(data);
                check(again.home.active()&&again.home.feet().equals(p)&&again.saved.equals(stop(10))&&
                        again.home.target(true)==i,"indoor foot/anchor crossed");
                samples++;
            }
            if(i+1<way.size())home.arrived(false,b);
        }
        var asleep=resident.write();
        asleep.getCompound("rest").putBoolean("sleeping",true);
        var wake=reload(asleep);
        check(wake.write().equals(asleep)&&wake.home.feet().equals(bed.aisle()),"bed lease");
        for(int i=way.size()-1;i>=0;i--){
            check(wake.home.target(true)==i,"missing morning turn");
            wake.home.arrived(true,way.get(i));
        }
        check(!wake.home.active()&&!wake.write().contains("rest")&&wake.saved.equals(stop(10)),"return to street");
        var bad=asleep.copy();bad.getCompound("rest").putDouble("x",24.5);
        check(!reload(bad).home.active(),"resume inside mattress");
        bad=asleep.copy();bad.putString("shift","DAY");
        check(!reload(bad).home.active(),"foreign shift");
        bad=asleep.copy();bad.putDouble("x",16.5);
        check(!reload(bad).home.active(),"detached indoor leg");
        wake.home.reserve();
        check(reload(wake.write()).home.privateBed(),"forgot player-owned bed");
        var full=new CompoundTag();
        full.putInt("version",1);full.put(GREEN,asleep);
        check(StreetLife.load(full).save(new CompoundTag()).getCompound(GREEN).equals(asleep),"street ledger roundtrip");
    }
    private static void tailor()throws Exception{
        var job=MarketLife.Job.TAILOR;
        var route=MarketLife.workers()[job.ordinal()];
        check(job.closed(1249)&&!job.closed(1250)&&!job.closed(10399)&&job.closed(10400)&&
                route.night()==4&&route.dayGoal(4)==0,"loom hours");
        for(var r:MarketLife.workers())
            check((HearthRest.streetHome(r)!=null)==r.id().equals(job.id),"market assignment "+r.id());
        for(var r:FootTraffic.routes())check(HearthRest.streetHome(r)==null,"visitor assigned bed "+r.id());
        var moved=route.stops().clone();moved[route.night()]=moved[0];
        check(HearthRest.streetHome(new StreetLifeRoutes.Route(route.id(),route.role(),moved,
                route.night(),route.outward()))==null,"moved workshop used stale path");
        int[][] tiles={{-82,-1514},{-84,-1514},{-84,-1516},{-88,-1516},
                {-88,-1511},{-90,-1511},{-90,-1500},{-93,-1500}};
        var bed=HearthRest.streetHome(route).bed;
        check(bed.way().size()==tiles.length&&bed.facing()==Direction.SOUTH&&
                bed.head().equals(new BlockPos(-93,161,-1498))&&bed.foot().equals(new BlockPos(-93,161,-1499))&&
                HearthRest.streetBed(bed.head())&&HearthRest.streetBed(bed.foot())&&
                !HearthRest.streetBed(bed.head().east()),"loom bed or chest");
        var start=bed.way().get(0);
        var tag=new CompoundTag();tag.putString("shift","NIGHT");
        for(var key:List.of("node","leg","goal"))tag.putInt(key,route.night());
        tag.putDouble("x",start.x);tag.putDouble("y",start.y);tag.putDouble("z",start.z);
        var worker=reload(route,tag);
        worker.home.start(start);
        for(int i=0;i<tiles.length;i++){
            var p=bed.way().get(i);int next=Math.min(i+1,tiles.length-1);
            var q=bed.way().get(next);
            check(p.equals(new Vec3(tiles[i][0]+.5,161,tiles[i][1]+.5))&&(p.x==q.x||p.z==q.z)&&
                    worker.home.target(true)==i&&worker.home.target(false)==next,"loom turn "+i);
            int n=(int)Math.round(p.distanceTo(q)*16);
            for(int j=0;j<=n;j++){
                check(worker.home.mayResume(n==0?p:p.lerp(q,(double)j/n)),"loom walk "+i);
                samples++;
            }
            if(next!=i){
                worker.home.arrived(false,q);
                worker=reload(route,worker.write());
            }
        }
        check(worker.home.resumeYaw(0)==Direction.EAST.toYRot(),"unsafe wake by chest");
        var lease=worker.write();lease.getCompound("rest").putBoolean("sleeping",true);
        worker=reload(route,lease);
        check(worker.write().equals(lease),"loom lease");
        for(int i=tiles.length-1;i>=0;i--){
            check(worker.home.target(true)==i,"loom opening turn");
            worker.home.arrived(true,bed.way().get(i));
        }
        check(!worker.home.active()&&worker.saved.equals(start)&&route.next(route.night(),0)==0,
                "loom doorstep disconnected");
    }
    public static void main(String... args)throws Exception{
        street();circuit();tailor();
        System.out.printf("GREEN_HOME_OK checks=%d samples=%d compressed=%d legacy=true return=true tailor=true%n",checks,samples,reads);
    }
}
