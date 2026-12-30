package cn.crownatlas;

import java.util.Locale;
import static java.lang.Math.*;
import static cn.crownatlas.EscortTrail.*;

/** Offline regression for the measured foot profile and route geometry.
 * Compare nominal surfaces with the live atlas survey; only the game can
 * approve a particular loaded block, railing, visitor or existing save. */
public final class EscortTrailCheck {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static double distance(Point a,Point b){return hypot(a.x()-b.x(),a.z()-b.z());}
    private static void anchor(Point p,double y){
        check(p.y()==y,"changed foot "+p);
        survey(p);
    }
    private static void survey(Point p){
        var c=Atlas.at((int)floor(p.x()),(int)floor(p.z()));
        check(!c.water()&&!c.span()&&abs(c.y()+1-p.y())<=1.1,"outside terrain probe");
    }
    private static void anchors(){
        anchor(HIRER,83);anchor(START,83.5);anchor(CONTACT,84.5);anchor(END,84);anchor(RECEIVER,84);
        double[] heights={83.25,83.25,83.5,84,85,85};
        for(int i=0;i<6;i++){
            var a=slot(i);
            anchor(a,heights[i]);
            for(int j=0;j<i;j++)check(distance(a,slot(j))>=1.8,"overlapping deployment");
            check(i<3?distance(a,START)>=2&&distance(a,START)<4:
                    distance(a,CONTACT)>3.5&&distance(a,CONTACT)<8,"wrong slot");
        }
        check(slot(3).z()<CONTACT.z()&&slot(4).z()>CONTACT.z(),"one-sided ambush");
        check(distance(START,HIRER)>=3&&distance(START,HIRER)<=5,"missing village employer");
        check(distance(END,RECEIVER)>2&&distance(END,RECEIVER)<4,"shelter handover");
        check(!PackHalt.occupied(END.x(),END.z(),.72)&&!PackHalt.occupied(RECEIVER.x(),RECEIVER.z(),.31),
                "occupied the feeding bay");
    }
    private static void geometry(boolean woods){
        var r=route(woods);
        check(r.length()>(woods?204:180)&&r.length()<(woods?205:181),"shortened journey");
        check(r.at(-1).equals(START)&&r.at(r.length()+1).equals(END),"end clamping");
        double closest=500,peak=0,spacing=100,drift=0;
        int count=0;
        for(double m=0;m<r.length();m+=.025){
            var at=r.at(m);
            var after=r.at(m+.50);
            peak=max(peak,abs(at.y()-after.y()));
            check(distance(at,after)<=.50001&&peak<=.501,"step or warp");
            check(abs(at.yaw()-r.at(m+.1).yaw())<=6.5,"sudden turn");
            closest=min(closest,distance(at,CONTACT));
            var left=r.at(m,-1.05);var right=r.at(m,1.05);
            check(abs(distance(left,right)-2.1)<.00001,"lost flank");
            for(var p:new Point[]{at,left,right}){
                if(count%8==0)survey(p);
                check(distance(p,RECEIVER)>1.8&&distance(p,HIRER)>2.5,"blocked the approaches");
                double projected=r.project(p.x(),p.z(),m+2);
                drift=max(drift,abs(m-projected));
                check(abs(m-projected)<.1,"projection crossed leg");
            }
            check(abs(r.project(at.x(),at.z(),m-1)-m)<.00001,"missed centreline");
            if(m>3&&m+2<r.length()){
                for(var guard:new Point[]{r.at(m+2,-1.05),r.at(m+2,1.05),r.at(m-3)})
                    spacing=min(spacing,distance(at,guard));
            }
            count++;
        }
        check(spacing>1.4,"guard cut through mule");
        check(woods?closest>7.5:closest<.02,"wrong encounter branch");
        check(r.project(END.x(),END.z(),0)<=16.00001&&r.project(START.x(),START.z(),r.length())>=r.length()-16.00001,
                "projection skipped the journey");
        System.out.printf(Locale.ROOT,"TRAIL_RUN woods=%b metres=%.2f fork=%.2f merge=%.2f contact=%.2f "+
                "footStep=%.4f lateralDrift=%.3f spacing=%.3f samples=%d%n",
                woods,r.length(),r.fork(),r.merge(),closest,peak,drift,spacing,count);
    }
    private static void profiles(){
        var road=route(false);var grove=route(true);
        double[][] marks={{0,83.5},{10,83},{20,82.59375},{30,82.25},{40,81.84375},{45,81.75},
                {60,82.25},{70,82.5},{80,82.75},{90,83},{100,83.34375},{110,83.59375},
                {120,84},{130,84.25},{136,84.5},{152,84.75},{168,84.25},{175,84},{180,84}};
        for(var mark:marks)anchor(road.at(mark[0]),mark[1]);
        for(double s:new double[]{130,140,148,157,160})anchor(grove.at(s),84);
        anchor(grove.at(168),84.5);
        check(road.fork()==grove.fork()&&grove.merge()-road.merge()>23,"branch disconnected");
        for(double s=0;s<=road.fork();s+=.05)check(road.at(s).equals(grove.at(s)),"different start");
        for(double s=0;s<road.length()-road.merge();s+=.05){
            var a=road.at(road.merge()+s);var b=grove.at(grove.merge()+s);
            check(distance(a,b)<.00001&&a.y()==b.y(),"different last mile");
        }
    }
    public static void main(String[] args){
        anchors();profiles();geometry(false);geometry(true);
        System.out.println("ESCORT_TRAIL_OK footProfile=measured branches=2 formation=3 anchors=11");
    }
}