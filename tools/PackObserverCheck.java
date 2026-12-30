package cn.crownatlas;

import java.util.ArrayList;
import static cn.crownatlas.PackRoad.*;
import static java.lang.Math.*;

/** Additional .20 integration check. Keep the mule's entire 117 m window
 * inside the handler's candidate area even on the sharpest return turn. */
public final class PackObserverCheck {
    private record At(double x,double z){}
    public static void main(String...args){
        var grid=new NearbyPlayers<At>();
        var list=new ArrayList<At>();
        double worst=0;
        long combinations=0;
        for(int i=0;i<period();i++){
            for(int side:new int[]{-SHOULDER,SHOULDER})for(int back:new int[]{-SHOULDER,SHOULDER}){
                var step=at(i,side,back);
                var mule=step.mule();var guide=step.guide();
                worst=max(worst,guide.distance(mule));
                list.clear();
                for(int dx:new int[]{-122,122})for(int dz:new int[]{-122,122}){
                    list.add(new At(mule.x()+dx,mule.z()+dz));
                    list.add(new At(guide.x()+dx,guide.z()+dz));
                }
                grid.bind(list,At::x,At::z);
                if(worst>6||!grid.at(guide.x(),guide.z()).equals(list))
                    throw new AssertionError("missing edge at "+i);
                grid.close();
                combinations++;
            }
        }
        System.out.println("PackObserverCheck paired="+combinations+" maxGap="+worst+" spare="+(128-117-worst));
    }
}
