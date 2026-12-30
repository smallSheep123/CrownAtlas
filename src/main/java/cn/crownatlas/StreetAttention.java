package cn.crownatlas;

/** Local angles and short, staggered attention spans, independent of save time. */
final class StreetAttention {
    private StreetAttention(){}
    static boolean inView(double dx,double dy,double dz,float yaw,boolean following,boolean player){
        double d2=dx*dx+dz*dz;
        double range=player?(following?7:5.5):(following?4:3.4);
        if(!(d2>=.24&&d2+dy*dy<=range*range&&Math.abs(dy)<=2.1))return false;
        double angle=Math.toRadians(yaw);
        double forward=dz*Math.cos(angle)-dx*Math.sin(angle);
        return forward>=(following?-.22:.055)*Math.sqrt(d2);
    }
    static int hold(int id,int tick,boolean visitor){
        return visitor?17+Math.floorMod(id+tick/7,19):11+Math.floorMod(id-tick/11,9);
    }
    static int pause(int id,int tick){
        return 83+Math.floorMod(id^tick,89);
    }
}
