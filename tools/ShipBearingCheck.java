package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.ShipWatch.*;
import static cn.crownatlas.ShipWatch.Pose.*;
import static cn.crownatlas.ShipWatch.Gear.*;

/** Full-speed, centreline passages. The live route additionally tests real
 * chunks, actual NPC equipment and the legal cast event. */
public final class ShipBearingCheck {
    private static int ticks,probes,land,signal,meet,guide,hauls,pulls,active,helps,shifted;
    private static int shortest=999,wave,ledger,drill,idles,ignored,slots;
    private static double gap=10,speed;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static final class View {
        String name;
        int signs,grips;
        boolean cast;
        View(String n){name=n;}
        void complete(){
            check(signs>0&&signs<=44,"missing or repeated gesture "+name);
            if(name.startsWith("G")){
                meet++;if(signs!=0)guide++;
                if(cast){
                    hauls++;shortest=min(shortest,grips);
                    check(grips>=10,"late mate "+name);
                    pulls++;
                }else {check(grips==0,"NPC cast for the player");ignored++;}
            }else{
                land++;if(signs!=0)signal++;
            }
        }
    }
    private static void sail(int leg,int weather,boolean participate){
        final int from=leg/10,to=leg%10;
        var lane=SailingLane.between(from,to);
        var c=VesselCourse.start(from,to).order(false,2,0,false);
        var w=new ShipWatch();var original=new ShipWatch();
        w.parcels(3);original.parcels(3);
        int target=0,age=-1,scan=0,sections=0,streak=0,lastSection=-1;
        Task lastTask=Task.NONE;
        boolean wet=weather==1,dim=weather!=0;
        SeaOutlook.Site coast=null;
        View view=null;
        double[] x=new double[4],z=new double[4];
        for(int t=1;t<=51000;t++){
            c=c.tick();ticks++;
            var f=ShipFrame.of(c.x(),c.z(),c.yaw());
            w.clearVisitors();original.clearVisitors();
            for(int i=0;i<4;i++){x[i]=w.hand(i).u();z[i]=w.hand(i).v();}
            int key=0,act=-1;
            double u=0,v=0,y=0;
            var site=MooringPass.at(c);
            if(site!=null){
                double range=site.along()-c.progress();
                u=f.u(site.x(),site.z());v=f.v(site.x(),site.z());
                y=MooringPass.fishing(1,site.index())?66.35:65.04;
                if(participate&&range<=16.75&&age<0)age=0;
                if(age>=0)act=age++;
                if(act<36&&range>=-22)key=site.index()+1;
                if(participate){
                    w.avoid(site.side()*3.15,.6);original.avoid(site.side()*3.15,.6);
                }
                scan=0;
            }else{
                age=-1;
                if(--scan<=0){
                    scan=20;coast=SeaOutlook.nearest(f.x(),f.z(),94);probes++;
                }
                if(coast!=null){
                    u=f.u(coast.x()+.5,coast.z()+.5);v=f.v(coast.x()+.5,coast.z()+.5);
                    int r=wet?73:dim?84:94;
                    if(v>0&&u*u+v*v<=r*r){
                        var plan=SeaOutlookPlan.of(coast);
                        int h=SeaOutlookPlan.TOP;
                        while(h>0&&plan.get(SeaOutlookPlan.column(0,0),h)==SeaOutlookPlan.Tile.SKIP)h--;
                        check(h>0,"absent summit");y=63.5+h;key=-coast.id();
                    }
                }
            }
            if(key!=target){
                if(view!=null)view.complete();
                view=key==0?null:new View((key>0?"G":"land")+leg+"/"+weather+":"+abs(key));
                target=key;
            }
            if(key==0)w.bearing.clear();else w.bearing.set(key,u,v,y,dim,act);
            int port=lane.length()-c.progress()<=210?to:from;
            w.tick(true,false,false,false,wet,wet,port,2,c.progress(),lane.length());
            original.tick(true,false,false,false,wet,wet,port,2,c.progress(),lane.length());
            if(w.available()!=original.available())shifted++;
            int section=segment(c.progress(),lane.length());
            if(section!=lastSection||w.available()!=lastTask)streak=0;
            lastSection=section;lastTask=w.available();
            if(lastTask!=Task.NONE){
                ledger++;
                if(++streak>=100)sections|=1<<section;
            }
            var mate=w.hand(0);var h=w.hand(3);
            for(int i=0;i<4;i++){
                var a=w.hand(i);double d=hypot(a.u()-x[i],a.v()-z[i]);speed=max(speed,d);
                check(d<=.062501&&(d>1e-8)==(a.pose==WALK),"jump or slide");
                check(!ShipFrame.nearParcel(3,a.u(),a.v()),"parcel");
                for(int j=0;j<i;j++){
                    var b=w.hand(j);
                    gap=min(gap,hypot(a.u()-b.u(),a.v()-b.v()));
                }
            }
            if(view!=null){
                if(h.gear==GLASS&&h.pose==WORK){
                    check(h.yaw==w.bearing.face(h),"not pointing at mark");
                    view.signs++;
                }
                if(dim&&mate.gear==LANTERN&&mate.pose==GUARD)wave++;
                if(mate.gear==LINE&&mate.pose==WORK){
                    check(act>=0&&u*mate.u()>0&&mate.yaw==w.bearing.face(mate),"wrong line");
                    view.grips++;active++;
                }
                if(act>=0)view.cast=true;
            }
            if(c.progress()==lane.length())break;
        }
        if(view!=null)view.complete();
        check(sections==255,"lost work segment "+leg+" "+sections);
        slots+=Integer.bitCount(sections);
    }
    private static void overlap(){
        var crew=new ShipWatch();
        for(int i=0;i<2200;i++){
            crew.bearing.set(1,17.5,40,66,true,i%35);
            crew.hand(0).busy=i>=500&&i<580;
            crew.hand(3).busy=i>=750&&i<830;
            boolean drill=i>=1000&&i<=1150;
            crew.tick(true,false,false,drill,false,false,6,2,300+.5*i,15000);
            var m=crew.hand(0);var w=crew.hand(3);
            if(crew.hand(0).busy){check(m.pose==TALK,"mate interrupted");idles++;}
            if(crew.hand(3).busy){check(w.pose==TALK,"watch interrupted");idles++;}
            if(drill){check(m.gear!=LINE&&m.gear!=LANTERN,"drill interrupted");ShipBearingCheck.drill++;}
            if(crew.available()!=Task.NONE&&crew.help(crew.available()))helps++;
            if(crew.helping(Task.EYES)||crew.helping(Task.TRIM))check(w.pose==WORK||w.gear==GLASS,"partner lost");
        }
    }
    // The passenger leaves the inboard position just before G. Before
    // this fix the crewman walked back to the centre of the station for
    // eight ticks and faced the bow while the line was still out.
    private static void standFast(){
        for(int side:new int[]{-1,1}){
            var watch=new ShipWatch();
            var mate=watch.hand(0);
            mate.feet.u=side*1.5;mate.feet.v=-4.625;
            double yaw=0;
            int aligned=0;
            for(int t=0;t<180;t++){
                watch.clearVisitors();
                watch.avoid(side*(t<139?1.74:3),t<139?-.1:.6);
                double x=side*17.5,z=77.38-t*.5;
                watch.bearing.set(1,x,z,66.35,false,t<145?-1:t-145);
                watch.tick(true,false,false,false,false,false,6,2,300+.5*t,15000);
                yaw+=max(-18,min(18,IEEEremainder(mate.yaw-yaw,360)));
                if(t>=145&&mate.pose==WORK&&mate.gear==LINE){
                    double desired=-toDegrees(atan2(x-mate.u(),z-mate.v()));
                    check(abs(IEEEremainder(yaw-desired,360))<=2,"turned from line on tick "+t);
                    aligned++;
                }
            }
            check(aligned==35,"left a safe working foothold "+aligned);
        }
    }
    public static void main(String...args){
        standFast();
        for(int l:new int[]{45,54,67,76,78,87})for(int sky=0;sky<3;sky++){
            sail(l,sky,true);sail(l,sky,false);
        }
        overlap();
        System.out.printf("ShipBearingCheck t=%d probes=%d land=%d/%d signs=%d/%d acted=%d/%d min=%d gripTicks=%d lit=%d "+
                "ignored=%d offers=%d shiftedTicks=%d gap=%.3f speed=%.4f busy=%d drill=%d coop=%d segments=%d%n",
                ticks,probes,signal,land,guide,meet,pulls,hauls,shortest,active,wave,ignored,ledger,shifted,gap,speed,idles,drill,helps,slots);
        check(gap>=.909&&active>0&&wave>0&&ignored==72&&hauls==72&&land==384&&slots==288,"coverage");
    }
}
