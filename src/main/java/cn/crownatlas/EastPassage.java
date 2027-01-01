package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import static java.lang.Math.*;

/** Pilot notes for one actual boat. The needle points relative to the
 * bow. It neither changes input nor grants a survey of an unseen place. */
final class EastPassage {
    private static final String PREFIX="journey.crownatlas.skiff.east_";
    static final int ARCH=9345,TURN=8800;
    record Fix(int x,int z,String landmark){}
    record Hint(String arrow,String label,int metres){}
    private static final class Chart {
        static final List<Fix> LINE=line();
        private static List<Fix> line(){
            var marks=new ArrayList<Fix>();
            var port=HarbourPlan.ALL[2];
            marks.add(new Fix(port.x(HarbourPlan.SLIP,HarbourPlan.LIP),port.z(HarbourPlan.SLIP,HarbourPlan.LIP),"home"));
            marks.add(new Fix(port.x(0,190),port.z(0,190),null));
            marks.add(new Fix(port.x(0,260),port.z(0,260),"lights"));
            marks.add(new Fix(TURN,-900,"lake"));
            var east=Outflow.channels[2];
            marks.add(new Fix(east.head,east.z(east.head),"mouth"));
            for(int x=east.head+48;x<ARCH-18;x+=48)marks.add(new Fix(x,east.z(x),null));
            marks.add(new Fix(ARCH,east.z(ARCH),"arch"));
            for(int x:new int[]{9400,9438,EastQuay.X})marks.add(new Fix(x,east.z(x),null));
            marks.add(new Fix(EastQuay.X,EastQuay.Z,"landing"));
            return List.copyOf(marks);
        }
    }
    private final int way;
    private int next;
    private EastPassage(int direction){
        way=direction;
        next=direction>0?1:course().size()-2;
    }
    static List<Fix> course(){return Chart.LINE;}
    static EastPassage from(BlockPos origin){
        if(origin.equals(HarbourSlip.AMBER.berth()))return new EastPassage(1);
        if(origin.equals(HarbourSlip.EAST.berth()))return new EastPassage(-1);
        return null;
    }

    private static String arrow(double degrees){
        double diff=IEEEremainder(degrees,360);
        double magnitude=abs(diff);
        if(magnitude<6)return "↑";
        if(magnitude>154)return "↓";
        return diff>0?magnitude<=42?"↗":"→":magnitude<=42?"↖":"←";
    }
    Hint hint(double x,double z,double yaw){
        var path=course();
        for(;;){
            var a=path.get(next-way);var b=path.get(next);
            double dx=b.x+.5-x,dz=b.z+.5-z,dist=hypot(dx,dz);
            int u=b.x-a.x,v=b.z-a.z;
            double len=hypot(u,v),along=(u*dx+v*dz)/len,cross=abs(v*dx-u*dz)/len;
            boolean last=next==0||next==path.size()-1;
            double radius=len<=24?3:len<100?7:14;
            // Don't skip a switchback on the far side of the river mouth.
            // A boat that leaves this corridor can explore in peace.
            if(!last&&(dist<radius||along<=0&&dist<radius*2)){
                next+=way;continue;
            }
            if(cross>145||along>len+145||along< -145)return null;
            int point=next;
            while(b.landmark==null){
                point+=way;
                var c=path.get(point);
                dist+=hypot(c.x-b.x,c.z-b.z);b=c;
            }
            return new Hint(arrow(-toDegrees(atan2(dx,dz))-yaw),b.landmark,(int)round(dist));
        }
    }
    void guide(ServerPlayer p,BridgeSkiff boat){
        // The player can turn back, including before reaching the next mark.
        // Offer precisely the same physical step as the dismount handler.
        if(boat.dryStep(p)!=null){
            p.displayClientMessage(Component.translatable(PREFIX+"step",Component.keybind("key.sneak")),true);
            return;
        }
        var note=hint(boat.getX(),boat.getZ(),boat.getYRot());
        if(note!=null)p.displayClientMessage(Component.translatable(PREFIX+"bearing",note.arrow,
                Component.translatable(PREFIX+note.label),note.metres),true);
    }
}
