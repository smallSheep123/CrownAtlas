package cn.crownatlas;

import java.io.*;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.PassageClearance.Status.CLEAR;
import static java.lang.Math.*;

/** Two-way physical channel including the shoal, bridge, both moorings
 * and both saved starting banks. No Minecraft server or loaded chunks. */
public final class SouthPacketCheck implements PassageClearance.Survey {
    private static final UUID GUEST=new UUID(70,1),OTHER=new UUID(70,2);
    private static int checks,reads;
    private final byte[] water=new byte[1160*820];
    private int air=999,columns,bridgeCells,depth=999,contacts;
    private static void check(boolean test,String cause){
        if(!test)throw new AssertionError(cause);
        checks++;
    }
    @Override public PassageClearance.Status column(int x,int z,boolean keel){
        int i=x-5550+(z-2000)*1160;
        if(i<0||i>=water.length||x<5550||x>=6710)throw new AssertionError("outside "+x+","+z);
        if(water[i]!=0)return CLEAR;
        var cell=Atlas.at(x,z);
        int bed=cell.bed();
        // The two timber platforms occupy only air above water.
        if(bed>61)throw new AssertionError("shoal "+x+","+z+" bed="+bed);
        depth=min(depth,64-bed);
        if(cell.road()||cell.span()){
            int clear=RiverSpan.air(x,z,cell);
            if(!cell.road()||!cell.span()||clear<23)throw new AssertionError("span "+x+","+z+" air="+clear);
            air=min(air,clear);bridgeCells++;
        }
        for(var lamp:Atlas.tile(x,z).lights){
            if(max(abs(x-lamp.x()),abs(z-lamp.z()))<=1)throw new AssertionError("float "+lamp);
        }
        water[i]=1;columns++;
        return CLEAR;
    }
    private void checkSweep(LakeCourse.Pose at){
        var hull=new PassageClearance.Footprint(at.frame());
        if(hull.scan(this)!=CLEAR)throw new AssertionError("ground "+at);
        // North-facing berth has the two ladders ahead, the T-head has
        // one on either side. Check the actual 3/16 ladder face.
        if(at.z()>2260&&at.x()>6500){
            check(!hull.overlaps(6553.5,2326.5,3.5,25.5,false),"bay pier");
            for(int z:new int[]{2307,2313})
                check(!hull.overlaps(6557+3./32,z+.5,3./32,.5,false),"bay ladder");
        }
        if(at.z()>2700&&at.x()<5800){
            check(!hull.overlaps(5704.5,2754.5,2.5,11.5,false),"vine pier");
            for(int z:new int[]{2745,2763})
                check(!hull.overlaps(5707+3./32,z+.5,3./32,.5,false),"vine ladder");
        }
        if(at.z()>2230&&at.z()<2275&&at.x()>6500){
            for(int x:new int[]{6559,6601}){
                if(hull.overlaps(x+.5,2257.5,1.5,1.5,false))contacts++;
            }
        }
    }
    private void survey(boolean upstream){
        double distance=0,maxStep=0,maxYaw=0;
        int bridge=SouthCourse.bridge(upstream),lamps=0;
        var prev=SouthCourse.at(upstream,0);
        for(int i=0;i<=SouthCourse.last(upstream);i++){
            var p=SouthCourse.at(upstream,i);
            var d=hypot(p.x()-prev.x(),p.z()-prev.z());
            maxStep=max(maxStep,d);distance+=d;
            maxYaw=max(maxYaw,abs(p.yaw()-prev.yaw()));
            check(d<=LakeCourse.CRUISE_SPEED+1e-7&&maxYaw<2,"large step/turn");
            check(abs(p.speed())<=LakeCourse.CRUISE_SPEED&&
                 (p.openSide()!=0)==(i==0||i==SouthCourse.last(upstream)),"bad motion");
            if(p.x()>6500&&(p.z()>2257.5)!=(prev.z()>2257.5))lamps++;
            checkSweep(p);
            checkSweep(new LakeCourse.Pose((p.x()+prev.x())*.5,(p.z()+prev.z())*.5,
                       (p.yaw()+prev.yaw())*.5f,p.speed(),0));
            prev=p;
        }
        var p=SouthCourse.at(upstream,bridge);
        var arch=Atlas.at((int)floor(p.x()),(int)floor(p.z()));
        check(lamps==1&&contacts==0&&arch.span()&&arch.road()&&bridgeCells>10,"no crossing");
        check(distance>1500,"short journey");
        System.out.printf("SOUTH_COURSE up=%s ticks=%d arch=%d x=%.2f z=%.2f metres=%.2f step=%.5f turn=%.3f%n",
                upstream,SouthCourse.last(upstream),bridge,p.x(),p.z(),distance,maxStep,maxYaw);
    }
    private static CompoundTag save(LakeLaunch l){return l.save(new CompoundTag());}
    private static LakeLaunch reload(LakeLaunch l)throws IOException{
        var output=new ByteArrayOutputStream();
        NbtIo.writeCompressed(save(l),output);
        CompoundTag disk=NbtIo.readCompressed(new ByteArrayInputStream(output.toByteArray()));
        var cold=LakeLaunch.readSouth(disk);reads++;
        check(!cold.locked()&&cold.river()&&cold.convoy()==l.convoy()&&cold.upstream()==l.upstream()&&
              cold.atVineyard()==l.atVineyard()&&cold.tick()==l.tick()&&cold.ship().equals(l.ship())&&
              cold.pose().equals(l.pose())&&!cold.sailing(),"changed bank or progress");
        check(LakeLaunch.read(disk).locked(),"Whiteport accepted a river launch");
        if(l.sailing())disk.putString("state","STOPPED");
        check(save(cold).equals(disk),"changed passenger");
        return cold;
    }
    private static void reject(CompoundTag t){
        var locked=LakeLaunch.readSouth(t);
        check(locked.locked()&&!locked.sailing()&&!locked.start(GUEST)&&!locked.resume(GUEST)&&
                !locked.advance(GUEST)&&save(locked).equals(t),"overwrote unreadable boat");
    }
    private static void ticket(boolean west)throws IOException{
        var boat=reload(LakeLaunch.freshSouth(west));
        var first=boat.ship();
        check((!west||!boat.start(GUEST,true))&&!boat.start(first),"upriver drill/invalid owner");
        for(int leg=0;leg<2;leg++){
            var before=boat.pose();
            check(boat.atVineyard()==west&&boat.docked()&&boat.start(GUEST),"wrong bank");
            check(boat.upstream()==west&&boat.pose().equals(before)&&!boat.pause(OTHER)&&!boat.start(GUEST),
                    "jumped between quays");
            int mark=SouthCourse.bridge(west);
            while(!boat.docked()){
                int t=boat.tick();
                if(t==0||t==1||t%250==0||t==mark||t==boat.length()-1){
                    var pos=boat.pose().frame();
                    check(boat.remember(GUEST,pos.wx(.2,2),67,pos.wz(.2,2)),"missing foot");
                    boat=reload(boat);
                    check(boat.rejoin(GUEST,pos.wx(.2,2),67,pos.wz(.2,2))!=null&&
                            boat.rejoin(OTHER,pos.wx(.2,2),67,pos.wz(.2,2))==null,"wrong guest");
                    check(!boat.advance(GUEST)&&!boat.resume(OTHER)&&boat.resume(GUEST),"anchor ignored");
                }
                check(!boat.advance(OTHER)&&boat.advance(GUEST)&&boat.tick()==t+1,"not a physical step");
            }
            west=!west;
            boat=reload(boat);
            check(boat.atVineyard()==west&&boat.ship().equals(first)&&!boat.advance(GUEST),"bad arrival");
        }
        var tag=save(boat);
        var invalid=tag.copy();invalid.remove("upstream");reject(invalid);
        invalid=tag.copy();invalid.putInt("course",0);reject(invalid);
        invalid=tag.copy();invalid.putInt("tick",boat.length()+1);reject(invalid);
        invalid=tag.copy();invalid.putInt("tick",1);reject(invalid);
        invalid=tag.copy();invalid.putBoolean("upstream",!boat.upstream());reject(invalid);
        check(boat.start(GUEST)&&boat.advance(GUEST)&&boat.stop(GUEST)&&boat.abandon(GUEST)&&boat.recall()
                &&boat.atVineyard()==west,"abandoned ship returned to wrong bank");
    }
    private static void missing(boolean west)throws IOException{
        var boat=LakeLaunch.freshSouth(west);
        var home=boat.pose();
        check(boat.start(GUEST)&&!boat.missBerth(GUEST),"early turn");
        while(boat.tick()+1<boat.length())check(boat.advance(GUEST),"approach");
        var p=boat.pose();
        var finalPose=boat.at(boat.length());
        check(boat.remember(GUEST,p.x(),67,p.z())&&!boat.missBerth(OTHER)&&boat.missBerth(GUEST)&&
                !boat.docked()&&!boat.sailing()&&boat.owns(GUEST)&&boat.pose().equals(finalPose),"exposed damaged pier");
        boat=reload(boat);
        check(boat.rejoin(GUEST,p.x(),67,p.z())!=null&&boat.resume(GUEST),"no return on reload");
        while(!boat.docked())check(boat.advance(GUEST),"return");
        check(boat.pose().equals(home)&&boat.atVineyard()==west,"changed home");
    }
    private static void escorted(boolean noPier)throws IOException{
        var boat=reload(LakeLaunch.freshSouth(false));
        var id=boat.ship();
        check(boat.start(GUEST,true)&&!boat.upstream()&&boat.convoy()&&SouthConvoy.count()==3,"downstream escort");
        var current=save(boat);
        check(current.getInt("v")==4&&current.getInt("wings")==3,"escort envelope");
        var bad=current.copy();bad.putBoolean("upstream",true);reject(bad);
        bad=current.copy();bad.putInt("wings",2);reject(bad);
        bad=current.copy();bad.putInt("v",3);reject(bad);
        bad=current.copy();bad.remove("wings");reject(bad);
        bad=current.copy();bad.putString("state","BERTH");bad.remove("visitor");bad.putInt("tick",boat.length());reject(bad);
        int bridge=SouthCourse.bridge(false);
        while(boat.tick()+1<boat.length()){
            int tick=boat.tick();
            if(tick%200==0||tick==bridge||tick==SouthConvoy.BREAK||tick==SouthConvoy.FORM){
                var fore=boat.pose().frame();
                check(boat.remember(GUEST,fore.wx(.4,1),67,fore.wz(.4,1)),"deck crossed");
                if(tick==bridge)check(boat.pause(GUEST),"anchor under arch");
                boat=reload(boat);
                check(boat.rejoin(GUEST,fore.wx(.4,1),67,fore.wz(.4,1))!=null&&
                        !boat.resume(OTHER)&&boat.resume(GUEST)&&boat.convoy()&&!boat.upstream(),"escort resumed");
            }
            check(boat.advance(GUEST)&&boat.tick()==tick+1&&boat.convoy(),"lost formation clock");
        }
        if(noPier){
            check(boat.missBerth(GUEST)&&boat.upstream()&&!boat.convoy()&&!boat.sailing()&&
                    boat.tick()==0&&save(boat).getInt("v")==3,"unsafe return");
            check(reload(boat).resume(GUEST),"resume without wing boats");
        }else{
            check(boat.advance(GUEST)&&boat.atVineyard()&&!boat.convoy()&&save(boat).getInt("v")==3,"escort at berth");
            boat=reload(boat);
            check(id.equals(boat.ship())&&!boat.start(GUEST,true)&&boat.start(GUEST)&&boat.upstream(),"return arm");
        }
    }
    public static void main(String[] args)throws IOException{
        escorted(false);
        escorted(true);
        var proof=new SouthPacketCheck();
        for(boolean upstream:new boolean[]{false,true}){
            proof.survey(upstream);
            ticket(upstream);
            missing(upstream);
        }
        var white=LakeLaunch.fresh();
        reject(save(white));
        check(white.start(GUEST,true),"missing convoy");
        reject(save(white));
        check(!LakeLaunch.KEY.equals(LakeLaunch.SOUTH_KEY),"same record");
        System.out.printf("SOUTH_PACKET_OK checks=%d reads=%d columns=%d bridgeCells=%d headroom=%d minDepth=%d%n",
                checks,reads,proof.columns,proof.bridgeCells,proof.air,proof.depth);
    }
}
