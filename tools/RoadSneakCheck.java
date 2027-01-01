package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.EscortLedger.BOWMAN;
import static cn.crownatlas.EscortLedger.GUARDS;

/** East road. Range uses squared 3D feet distances in blocks, before the
 * existing home radius, loaded-chunk and actual line-of-sight checks. */
public final class RoadSneakCheck {
    private static int checks;
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks++;
    }

    private static void lane(double x,double z,boolean exposed){
        check(RoadWatch.exposed(x,z)==exposed,"lane "+x+","+z);
        for(boolean quiet:new boolean[]{false,true}){
            check(RoadWatch.notices(x,z,64,false,quiet,false)==exposed,"near the road");
            check(!RoadWatch.notices(x,z,64,true,quiet,false),"escort without alarm");
            check(RoadWatch.notices(x,z,324,false,quiet,true),"alarm outside lane");
            check(RoadWatch.notices(x,z,324,true,quiet,true),"alerted escort");
        }
    }

    private static void edge(double squared,boolean walk,boolean sneak){
        check(RoadWatch.notices(95,12,squared,false,false,false)==walk,"walking "+squared);
        check(RoadWatch.notices(95,12,squared,false,true,false)==sneak,"quiet "+squared);
        check(RoadWatch.notices(95,12,squared,false,true,true)==walk,"pursuit "+squared);
        check(RoadWatch.notices(95,12,squared,true,true,true)==walk,"escort sighting "+squared);
    }

    private static void approach(){
        // Ground from two earlier test worlds, no assertion about current terrain.
        // The south shoulder is one block above slot 3 at (89.5,84,5.5).
        double flank=5*5+1+14.2*14.2;
        check(RoadWatch.notices(84.5,19.7,flank,false,false,false),"plain view");
        for(int i=0;i<80;i++)
            check(!RoadWatch.notices(84.5,19.7,flank,false,true,false),"pause near first sentry");
        check(RoadWatch.notices(84.5,19.7,flank,false,false,false),"rise");
        check(RoadWatch.notices(83.75,19.7,flank,false,true,true),"crouch after contact");
        check(!RoadWatch.notices(89.5,17.75,1+12.25*12.25,false,true,false),"upper shoulder");
        check(RoadWatch.notices(89.5,17.15,1+11.65*11.65,false,true,false),"close in");
        // A second guard is farther away but receives the first one's alarm.
        check(!RoadWatch.notices(89.5,17.15,256,false,true,false),"second cold");
        check(RoadWatch.notices(89.5,17.15,256,false,true,true),"second alerted");
        check(!RoadWatch.notices(89.5,17.15,400,false,true,true),"beyond pursuit");
    }

    private static void rejoin()throws IOException{
        var camp=new RoadCamp();
        camp.report(GUARDS,8,0,300);
        camp.report(BOWMAN,17,2,320);
        var before=camp.save(new CompoundTag());
        for(int i=0;i<2;i++){
            var raw=new ByteArrayOutputStream();
            NbtIo.writeCompressed(camp.save(new CompoundTag()),raw);
            camp=RoadCamp.read(NbtIo.readCompressed(new ByteArrayInputStream(raw.toByteArray())));
            check(camp.count()==3&&camp.hp(GUARDS)==8&&camp.hp(BOWMAN)==17&&camp.arrows()==2,"same picket");
            check(before.equals(camp.save(new CompoundTag())),"saved camp changed");
            for(int age:new int[]{0,1,49,50}){
                boolean quiet=RoadWatch.settled(age,600+age,0);
                check(!quiet&&RoadWatch.notices(84.5,19.7,225,false,quiet,false),"login "+age);
            }
            check(RoadWatch.settled(51,651,0),"ordinary approach after login");
        }
        check(!RoadWatch.settled(500,999,1000),"returning survivor");
        check(RoadWatch.settled(501,1000,1000),"end of handover");
        check(RoadWatch.settled(502,1001,1000),"after handover");
        check(!RoadWatch.settled(1,1001,1000),"new player entity");
    }

    public static void main(String[] args)throws IOException{
        lane(Math.nextDown(84d),0,false);lane(84,-1.5,true);
        lane(84,Math.nextDown(-1.5),false);lane(102.5,0,true);
        lane(Math.nextUp(102.5),0,false);lane(103,Math.nextDown(3d),false);
        lane(103,3,true);lane(113,21,true);lane(113,Math.nextUp(21d),false);
        lane(Math.nextUp(113d),12,false);
        edge(0,true,true);edge(Math.nextDown(144d),true,true);edge(144,true,true);
        edge(Math.nextUp(144d),true,false);edge(Math.nextDown(361d),true,false);
        edge(361,true,false);edge(Math.nextUp(361d),false,false);
        edge(-1,false,false);edge(Double.NaN,false,false);edge(Double.POSITIVE_INFINITY,false,false);
        approach();
        rejoin();
        System.out.println("ROAD_SNEAK_OK checks="+checks+" reloads=2");
    }
}
