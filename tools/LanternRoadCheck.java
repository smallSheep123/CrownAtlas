package cn.crownatlas;

import java.util.Locale;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static java.lang.Math.*;

/** No game bootstrap. Sweep the arm, lantern pivot and four base corners
 * through walking and rest poses, using 16 model units per block. */
public final class LanternRoadCheck {
    private static void require(boolean test,String message){if(!test)throw new AssertionError(message);}
    public static void main(String[] args){
        int dark=0;
        for(int t=0;t<24000;t++){
            boolean actual=LanternRoad.dark(t);
            require(actual==LanternRoad.dark(t-24000)&&actual==LanternRoad.dark(t+24000),"day wrap");
            require(actual==(t>=12500&&t<23000),"night bounds");
            if(actual)dark++;
        }
        require(dark==10500,"night duration");
        int ids=0;
        for(int i=0;i<PilgrimWay.COUNT;i++){
            require(LanternRoad.traveller(((i&1)==0?"dispatch/":"herbs/")+(i/2)),"post road");
            ids++;
        }
        for(int i=0;i<GreenWay.COUNT;i++){
            var w=GreenWay.road(i);
            double v=GreenWay.pace(i);
            require(LanternRoad.traveller(GreenWay.id(i)),"cart road");
            ids++;
            var stop=w.point(w.last());
            double lateral=hypot(stop.x()-(LanternRoad.EAVES.getX()+.5),stop.z()-(LanternRoad.EAVES.getZ()+.5));
            require(lateral<=3.01&&stop.z()==30.5,"unlit approach");
            int duration=0,glance=0;
            for(int t=0;t<500;t++){
                var holder=w.locate(w.phase(w.length(),true)+t*v);
                if(holder.pause()<=0)break;
                duration++;
                if(LanternRoad.lookingUp(holder.pause(),v))glance++;
            }
            require(abs(glance-44)<=1&&duration==ceil(PilgrimWay.WAIT/v),"changed schedule");
        }
        for(String id:new String[]{GreenWay.GREEN,GreenWay.REED,"deck/1","quayload/4","sail_porter","harbour/5"})
            require(!LanternRoad.traveller(id),"wrong job");
        int poses=0;
        double clearance=100,pivot=0,swing=0;
        for(int n=0;n<2400;n++)for(float speed:new float[]{0,.09f,.16f,.33f,.7f,1})
            for(boolean low:new boolean[]{false,true}){
                float stride=n*.053f,age=n*.19f;
                float arm=LanternRoad.elbow(stride,speed,age,low);
                float pendulum=LanternRoad.sway(stride,speed,age);
                require(Float.isFinite(arm)&&arm<-.62&&arm>-1.22&&abs(pendulum)<.165,"invalid pose");
                swing=max(swing,abs(pendulum));
                var rot=new Quaternionf().rotationZYX(-.13f,-.15f,arm);
                var wrist=rot.transform(new Vector3f(1,8.9f,-.6f)).add(5,2,0);
                var inv=new Quaternionf(rot).rotateX(-arm).rotateY(.15f).rotateZ(.13f);
                var down=inv.transform(new Vector3f(0,1,0));
                pivot=max(pivot,down.distance(0,1,0));
                inv.rotateX((float)PI+pendulum).rotateY(.38f);
                for(int x:new int[]{-3,3})for(int z:new int[]{-3,3}){
                    var corner=inv.transform(new Vector3f(x,1-16*.935f,z).mul(.86f)).add(wrist);
                    require(corner.x>3.3f||corner.z<-2.8f,"lantern intersects body");
                    clearance=min(clearance,24-corner.y);
                }
                poses++;
            }
        require(pivot<1e-5&&clearance>1.5&&swing>.13,"grip drift or clipping");
        System.out.printf(Locale.ROOT,"LANTERN_CHECK ids=%d poses=%d floorMargin=%.3fpx drift=%.8f maxSway=%.2fdeg%n",
                ids,poses,clearance,pivot,toDegrees(swing));
    }
}
