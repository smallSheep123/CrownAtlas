package cn.crownatlas;

import static cn.crownatlas.ShipWatch.*;
import static java.lang.Math.*;

/** Real deck paths and watch positions. A close guard can cross a blade,
 * never cut through visitors or a mast. All distances in hull coordinates. */
public final class BladeReachCheck {
    private static int trials,covered;
    private static double longest;
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static boolean trial(int side,int cargo,int parcels,double x,double z){
        var deck=new ShipWatch();
        deck.parcels(parcels);
        var floor=new SparFloor();
        floor.x=side*3;floor.z=RaidLadderPath.FORE;
        int strike=-1;
        for(int tick=-160;tick<232;tick++){
            deck.clearVisitors();deck.avoid(x,z);
            deck.avoid(-side*2.75,6.5);
            if(tick>=0)deck.avoid(floor.x,floor.z);
            deck.alarm.set(side,9*side,0,tick>=0,floor.x,floor.z);
            deck.alarm.cover=true;
            deck.alarm.spent=strike>=0&&tick>=strike+7;
            deck.tick(true,false,false,true,parcels!=0,false,6,2,5200,13000);
            if(tick<0)continue;
            var watch=deck.hand(3);
            if(strike>=0){
                if(tick<strike+7)check(watch.gear==Gear.SWORD,"early sword loss");
                else{
                    check(watch.gear==Gear.EMPTY&&watch.pose==Pose.SHELTER,"rearmed watch");
                    if(tick>=strike+26)return true;
                }
                continue;
            }
            floor.scene(cargo,x,z,parcels);
            for(int i=0;i<4;i++)floor.avoid(deck.hand(i).u(),deck.hand(i).v());
            floor.avoid(-side*2.75,6.5);
            if(hypot(floor.x-x,floor.z-z)>2.44||!floor.open(x,z)){floor.approach();continue;}
            if(watch.gear!=Gear.SWORD||watch.pose!=Pose.GUARD)return false;
            double t=floor.crossBlade(watch.u(),watch.v());
            if(t<0)return false;
            double reach=hypot(floor.x+(x-floor.x)*t-watch.u(),floor.z+(z-floor.z)*t-watch.v());
            check(t>=.16&&t<=.78&&reach<=1.86,"long arm");
            longest=max(longest,reach);
            strike=tick;
        }
        return false;
    }
    public static void main(String...args){
        var f=new SparFloor();
        f.x=.64;f.z=3.9;f.scene(0,.64,6.1);
        check(f.open(.64,6.1)&&f.crossBlade(-1.1,5)<0,"through mast");
        f.x=0;f.z=8.1;f.scene(0,0,6.15);
        f.avoid(-1.68,7);
        check(f.crossBlade(-1.68,7)>0,"own footprint");
        f.avoid(-.83,7);
        check(f.open(0,6.15)&&f.crossBlade(-1.68,7)<0,"through guest");
        f.x=0;f.z=-3;f.scene(0,0,1);
        check(f.crossBlade(-1,0)<0,"out of reach");
        for(int side:new int[]{-1,1})for(int cargo=0;cargo<=6;cargo++)for(int parcels=0;parcels<4;parcels++){
            check(!trial(side,cargo,parcels,-side*2.4,1.3),"cover reached waist");
            for(double u:new double[]{1.15,1.35,1.55,1.75,1.95,2.15})
                for(double v:new double[]{7.56,7.8,8.05,8.30,8.51}){
                    boolean hit=trial(side,cargo,parcels,-side*u,v);
                    if(hit)covered++;
                    trials++;
                    check(hit,"missed cover "+side+" "+cargo+" "+parcels+" at "+u+","+v);
                }
        }
        System.out.printf("BLADE_REACH bothSides=%d covered=%d longest=%.3f%n",trials,covered,longest);
    }
}
