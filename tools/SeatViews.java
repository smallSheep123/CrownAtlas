package cn.crownatlas;
import java.util.Locale;
import static java.lang.Math.*;

/** Generate repeatable walk and camera coordinates from the same oriented
 * palace map used for navigation. Run with the project classes on the classpath. */
public final class SeatViews {
    static void shot(CityPlan c,String prefix,int u,int v,double y,double yaw,double pitch,int time,int walk){
        String k=c.estate.key.toLowerCase(Locale.ROOT);
        double x=c.t.x()+c.rx(72+u,-v)+.5,z=c.t.z()+c.rz(72+u,-v)+.5;
        // On a ramp the feet can be a quarter-block below the nominal paving.
        String feet=Double.isNaN(y)?"ground":String.format(Locale.ROOT,"%.3f",y);
        System.out.printf(Locale.ROOT,"%s_%s %.1f %s %.1f %.1f %.1f %d F1 %d %d%n",
                prefix,k,x,feet,z,((yaw+540+90*c.turn)%360)-180,pitch,time,walk,prefix.equals("roof")?77:39);
    }
    private static void neighbourhood(CityPlan c){
        var t=c.t;
        var plan=SettlementPlan.get(t.id());
        String k=c.estate.key.toLowerCase(Locale.ROOT);
        int d=plan.forum.gate;
        int at=c.capital()?64:52;
        int x=t.x()+Routes.DX[d]*at-Routes.DZ[d]*3,z=t.z()+Routes.DZ[d]*at+Routes.DX[d]*3;
        int ticks=c.capital()||c.rank==CityPlan.Rank.KEEP?96:62;
        System.out.printf(Locale.ROOT,"street_%s %.1f ground %.1f %d -10 %d F1 %d 48%n",k,x+.5,z+.5,(90+90*d+180)%360-180,1500+137*(t.id()%11),ticks);
        int qtr=c.axis(CityPlan.Ward.COMMON);
        int ax=CityPlan.sx(qtr),az=CityPlan.sz(qtr);
        double aim=toDegrees(atan2(-ax,az));
        System.out.printf(Locale.ROOT,"ward_%s %.1f %.1f %.1f %.1f 32 2250 F1 0 42%n",k,t.x()+13.5*ax,t.y()+58.0,t.z()+11.5*az,aim);
    }
    public static void main(String[] args){
        if(args.length>0&&args[0].equals("access")){
            for(var t:Atlas.graph.towns)if(t.kind()==4){
                var c=CityPlan.of(t);
                int height=c.capital()?176:c.rank==CityPlan.Rank.KEEP?140:159;
                System.out.printf(Locale.ROOT,"survey_%d %.1f %.1f %.1f 180 61 1920 F1 0 48%n",
                        t.id(),t.x()+.5,t.y()+height+.0,t.z()+55.5);
                if(c.style==Tradition.SAND)neighbourhood(c);
            }
            return;
        }
        boolean minor=args.length>0&&args[0].equals("boroughs");
        if(!minor){
            System.out.println("taproom -12.5 82.125 19.5 90 6 1800 F1 0 40");
            System.out.println("gate -70.5 ground -1341.5 180 -25 1350 F1 115 60");
        }
        for(var t:Atlas.graph.towns)if(t.kind()==4&&CityPlan.of(t).capital()!=minor){
            var c=CityPlan.of(t);
            neighbourhood(c);
            if(minor){
                var p=PalacePlan.of(c);
                int deck=p.floorY(c);
                int u=(t.id()&1)==0?46:-46;
                shot(c,"roof",u,-12,deck+(c.rank==CityPlan.Rank.KEEP?67:80),180-toDegrees(atan2(u,96)),32,1870,0);
                int hx=p.seat.u()+(int)round(sin(toRadians(p.viewYaw))*p.viewDist);
                int hv=p.seat.v()+(int)round(cos(toRadians(p.viewYaw))*p.viewDist);
                shot(c,"hall",hx,hv,deck+1.125,p.viewYaw,-8,1800,0);
                continue;
            }
            var q=RoyalPlan.of(c);
            int h=q.floorY(c);
            int u=switch(q){
                case BAY,GRAIN,IRON,FIR -> -51;case RED -> -39;case FROST -> 21;default -> 49;
            };
            int high=switch(q){case IRON,RED -> 111;case FIR,SAND,BAY -> 93;default -> 78;};
            shot(c,"roof",u,-22,h+high,180-toDegrees(atan2(u,103)),q==RoyalPlan.IRON?30:32,1820,0);
            var entry=q.entry;
            int steps=switch(q){case RED->88;case IRON->208;case FIR->224;case MAPLE->131;case RIVER->158;default->0;};
            int a=entry.u(),b=entry.v();
            int direction=a==-67?-90:180;
            shot(c,"gate",a,b,Double.NaN,
                    direction,q.rise>20?-25:-10,2360,steps);
            int[] pos=switch(q){
                case RED -> new int[]{-8,95,3,180};
                case FIR -> new int[]{5,88,0,180};
                case MAPLE -> new int[]{24,82,0,180};
                case GRAIN -> new int[]{-7,96,0,90};
                case FROST -> new int[]{-19,90,2,180};
                case IRON -> new int[]{22,96,3,180};
                case RIVER -> new int[]{2,90,0,180};
                case SAND -> new int[]{0,89,0,180};
                case BAY -> new int[]{-12,91,0,180};
            };
            shot(c,"hall",pos[0],pos[1],h+pos[2]+1.125,pos[3],q.seat.h()>pos[2]?-13:-6,1400,0);
            if(q==RoyalPlan.RED){
                shot(c,"trial",-8,80,h+1,180,-14,1600,144);
                System.out.println("trades -40.5 ground -1556.5 83 -10 1580 F1 0 38");
                System.out.println("library -84.5 175.125 -1581.5 180 12 2200 F1 0 42");
                System.out.println("armoury -26.5 160.125 -1524.5 -90 9 2200 F1 0 42");
                System.out.println("dayend -43.5 ground -1536.5 14 -7 12320 F1 0 40");
                System.out.println("city 14 316 -1443 160 38 1550 F1 0 95");
                System.out.println("clock -36.5 ground -1536.5 170 -18 1520 F1 0 50");
                System.out.println("square -23 192 -1541 143 29 1900 F1 0 52");
            }
            if(q==RoyalPlan.MAPLE)shot(c,"cross",-32,69,h+1,-90,0,1510,240);
            if(q==RoyalPlan.RIVER)System.out.println("canal 4498.5 89 -4707.5 90 34 1800 F1 0 48");
            if(q==RoyalPlan.RIVER)System.out.println("well 4458.5 ground -4681.5 16 -22 1900 F1 0 42");
            if(q==RoyalPlan.SAND)System.out.println("spring 8985.5 ground 2300.5 -7 -20 2800 F1 0 42");
            if(q==RoyalPlan.GRAIN)System.out.println("scales -12309.5 ground 11648.5 -171 -14 12440 F1 0 42");
        }
    }
}
