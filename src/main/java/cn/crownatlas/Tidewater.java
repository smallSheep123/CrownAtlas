package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.Relief.*;

/** Ocean passages terminate at named forts. A pier, including any jetty on
 * the inland lake, cannot create a destination by itself. */
final class Tidewater {
    record Haven(String name,int x,int z,int style){
        int sign(){return Integer.signum(z);}
        int dir(){return sign()>0?0:2;}
        int distance(int z){return (z-this.z)*sign();}
        int riverMouth(){return (int)Math.round(offshore(x))-Math.abs(z);}
        int portZ(){return z+sign()*160;}
        int channelX(int v){
            double curve=(Math.sin(v*.0038+style)*122+Math.sin(v*.0081)*38)*
                    fade((v-520)/361.)*fade((riverMouth()-v)/520.);
            return x+(int)Math.round(curve);
        }
        int waterZ(int v){return z+sign()*v;}
        int lightOffset(int v){
            return buoyGap(15,channelX(v+6)-channelX(v-6));
        }
        double width(int v){
            return 48+12*Math.sin(v*.0043)+8*Math.sin(v*.0019)+58*fade((665-v)/200.)+
                    94*fade((v-riverMouth()+1400)/740.);
        }
    }
    // Ordered west to east within each coast.
    static final Haven[] cities={
        new Haven("霜帆城",-8872,-13915,4),new Haven("北岬城",3644,-11378,5),
        new Haven("盐崖城",-16369,11613,6),new Haven("双桅城",-12305,11616,7),
        new Haven("琥珀城",-9681,12983,8)
    };
    static final int[][] lanes={{0,1},{2,3},{3,4}};
    record Beacon(int x,int z,int kind,int id){}
    static Haven city(int x,int z){
        for(var h:cities)if(h.x==x && h.z==z)return h;
        return null;
    }
    static double offshore(int x){return 17230+151*Math.sin(x*.0013)+143*Math.sin(x*.00062);}
    static Haven reach(int x,int z){
        if(Math.abs(z)<11400)return null;
        for(var h:cities)if(Math.abs(h.x-x)<=650 && h.distance(z)>128 && h.distance(z)<h.riverMouth()+350)return h;
        return null;
    }
    static double channel(int x,int z,double land){
        Haven h=reach(x,z);
        if(h==null)return land;
        int v=h.distance(z),u=Math.abs(x-h.channelX(v));
        double gap=u-h.width(v);
        if(gap>175)return land;
        double approach=fade((v-154)/104.);
        double apron=v<=309?66:v<=327?66-(v-309)*10./18:mix(56,46,fade((v-327)/84.));
        double beach=apron+fade((gap+18)/40)*22+Math.max(0,gap)*.112;
        if(v<430&&u<=80)beach=apron;
        double blend=approach*fade((173-gap)/145.);
        if(v>431)beach=mix(beach,Math.min(beach,land),fade((v-431)/109.));
        return mix(land,beach,blend);
    }
    // The route book samples 12-block chords. Protect the normal width
    // on slanted reaches: 7.5 half-beam, 2.13 for a diagonal buoy box,
    // two blocks of steering room and half a block for rounding.
    static int buoyGap(int base,int rise){
        return Math.max(base,(int)Math.ceil(Math.hypot(12,rise)*12.13/12));
    }
    static List<Beacon> lights(){
        List<Beacon> list=new ArrayList<>();
        for(var h:cities){
            int m=h.riverMouth();
            for(int v=446;v<m-110;v+=174){
                int mid=h.channelX(v),z=h.waterZ(v),delta=h.sign()*h.lightOffset(v);
                list.add(new Beacon(mid+delta,z,0,h.style));
                list.add(new Beacon(mid-delta,z,1,h.style));
            }
            for(int side:new int[]{-1,1}){
                int v=m-995;
                list.add(new Beacon(h.channelX(v)+side*47,h.waterZ(v),2,side*h.sign()>0?0:1));
            }
            list.add(new Beacon(h.x,h.waterZ(m+34),3,h.style));
        }
        for(int[] lane:lanes){
            Haven a=cities[lane[0]],b=cities[lane[1]];
            int n=(int)Math.ceil((b.x-a.x)/176.);
            for(int i=1;i<n;i++){
                int x=(int)mix(a.x,b.x,(double)i/n),z=a.sign()*(int)Math.round(offshore(x));
                list.add(new Beacon(x,z-19,0,i));
                list.add(new Beacon(x,z+19,1,i));
            }
        }
        return list;
    }
}
