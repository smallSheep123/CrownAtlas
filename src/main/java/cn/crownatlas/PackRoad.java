package cn.crownatlas;

import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static java.lang.Math.*;

/** One clock runs the handler, the following hoofprints and two loading stops.
 * Clock entries are ticks. The animal follows distance, not elapsed time:
 * it cannot run through its handler when a conversation stops the train. */
final class PackRoad {
    private PackRoad(){}
    static final String GUIDE="muleteer", BEAST="mule/0";
    static final int LAG=36, REST=216, SHOULDER=24;
    static final double STRIDE=.069, WIDTH=.061;
    record Mark(double x,double z,double dx,double dz) {
        float yaw(){return (float)toDegrees(atan2(-dx,dz));}
        Mark aside(int side){
            if(side==0)return this;
            return new Mark(x-dz*WIDTH*side,z+dx*WIDTH*side,dx,dz);
        }
        double distance(Mark other){return hypot(other.x-x,other.z-z);}
    }
    record Step(Mark guide,Mark mule,int stop,boolean east,boolean grain){
        boolean moving(){return stop<0;}
    }
    private static final class Survey {
        static final Stretch EAST=new Stretch(true),WEST=new Stretch(false);
    }
    static int period(){return Survey.EAST.ticks+Survey.WEST.ticks+2*REST;}
    static int start(){return (int)round(312/STRIDE);}
    static int back(){return REST+Survey.EAST.ticks;}
    static int cycle(long ticks){return (int)Math.floorMod(ticks,(long)period());}
    static Step at(int phase,int side,int tail){
        boolean east=phase<back();
        var now=east?Survey.EAST:Survey.WEST;
        var prior=east?Survey.WEST:Survey.EAST;
        int local=east?phase:phase-back();
        int step=max(0,local-REST),stop=local<REST?local:-1;
        var guide=now.at(step);
        var animal=step<LAG?prior.at(prior.ticks+step-LAG):now.at(step-LAG);
        return new Step(guide.aside(side),animal.aside(tail),stop,east,
                stop<0||stop>=REST/2?east:!east);
    }
    static int width(double x){
        // Both banks of the timber causeway have posts. Even a third of a
        // block off centre is too much at the two diagonal approaches.
        return x>39&&x<180||x>210&&x<265||x>301&&x<396||x>710&&x<747?SHOULDER:0;
    }
    /** A single scan of nearby people every five ticks. Do not swing the
     * panniers across someone arriving after we chose the passing side. */
    static final class Passing {
        private static final double SPACE=1.18,EDGE=SHOULDER*WIDTH;
        private double ahead,across,offset;
        private int flank,choice,lock;
        void begin(int side){
            ahead=20;across=0;offset=side*WIDTH;flank=0;
        }
        void watch(Mark heading,double dx,double dz){
            double along=heading.dx*dx+heading.dz*dz;
            if(along< -4||along>=20)return;
            double lateral=heading.dx*dz-heading.dz*dx+offset;
            // Count the occupied shoulders too. A player already standing
            // aside shouldn't have to move again for a second player.
            if(abs(lateral-EDGE)<SPACE)flank|=1;
            if(abs(lateral+EDGE)<SPACE)flank|=2;
            if(abs(lateral)>SPACE||along>ahead||along==ahead&&lateral>=across)return;
            ahead=along;across=lateral;
        }
        int finish(){
            if(ahead<20){
                if(lock==0){
                    if(ahead<5&&abs(offset)>EDGE*.5)choice=offset<0?-SHOULDER:SHOULDER;
                    else if(flank==1||flank==2)choice=flank==1?-SHOULDER:SHOULDER;
                    else choice=across>.05?-SHOULDER:SHOULDER;
                }
                lock=10;
            }else if(lock>0)lock--;
            else choice=0;
            return choice;
        }
        void clear(){choice=lock=0;}
    }

    static final class Clock {
        int phase=start();
        private final byte[] trail=new byte[LAG+1];
        private int tip;
        int side(){return trail[tip];}
        boolean centred(){for(byte p:trail)if(p!=0)return false;return true;}
        int tail(){return trail[(tip+1)%trail.length];}
        Step now(){return at(phase,side(),tail());}
        Step tryStep(int desired){
            int next=cycle(phase+1);
            int side=side();
            int limit=width(at(next,0,0).guide.x);
            int target=max(-limit,min(limit,desired));
            int aim=side+Integer.compare(target,side);
            return at(next,aim,trail[(tip+2)%trail.length]);
        }
        void advance(int desired){
            phase=cycle(phase+1);
            int limit=width(at(phase,0,0).guide.x);
            int side=side();
            tip=(tip+1)%trail.length;
            trail[tip]=(byte)(side+Integer.compare(max(-limit,min(limit,desired)),side));
        }
        void dormant(long elapsed){
            if(elapsed<=0)return;
            phase=cycle(phase+elapsed%period());
            Arrays.fill(trail,(byte)0);tip=0;
        }
        CompoundTag write(long time){
            var tag=new CompoundTag();
            tag.putInt("v",1);tag.putLong("time",time);tag.putInt("phase",phase);
            byte[] history=new byte[trail.length];
            for(int i=0;i<history.length;i++)history[i]=trail[(tip+i+1)%history.length];
            tag.putByteArray("trace",history);
            return tag;
        }
        static Clock read(CompoundTag tag){
            if(!tag.contains("v",Tag.TAG_INT)||tag.getInt("v")!=1||!tag.contains("time",Tag.TAG_LONG)||
                    tag.getLong("time")<0||!tag.contains("phase",Tag.TAG_INT))return null;
            int phase=tag.getInt("phase");
            byte[] history=tag.getByteArray("trace");
            if(phase<0||phase>=period()||history.length!=LAG+1)return null;
            var clock=new Clock();clock.phase=phase;clock.tip=LAG;
            for(int i=0;i<=LAG;i++){
                if(abs(history[i])>SHOULDER||i>0&&abs(history[i]-history[i-1])>1)return null;
                if(history[i]!=0&&width(at(cycle(phase-LAG+i),0,0).guide.x-2)==0&&
                        width(at(cycle(phase-LAG+i),0,0).guide.x+2)==0)return null;
                clock.trail[i]=history[i];
            }
            return clock;
        }
    }

    private record P(double x,double z) {
        double gap(P p){return hypot(x-p.x,z-p.z);}
        P mix(P p,double t){return new P(x+t*(p.x-x),z+t*(p.z-z));}
    }
    private static final class Stretch {
        final P[] points;
        final double[] along;
        final int ticks;
        Stretch(boolean east){
            var line=new ArrayList<P>();
            // Two turning circles keep the lead moving forward. The reins
            // are never reversed in place, even on the first departure.
            var road=ThroughWay.road();
            if(east){
                add(line,24.5,-3.4,21.3,-2.9,19.8,-1.4,19.8,1,21.4,2.8,24.9,3.4,28.4,2.9,33,.5);
                for(int i=0;i<=road.last();i++){
                    var p=road.point(i);
                    if(p.x()>35&&p.x()<755)line.add(new P(p.x(),p.z()));
                }
                add(line,757,38.5,761.5,41.3,764.6,42.3,768.1,42.3);
            }else{
                add(line,768.1,42.3,770.6,41.8,771.5,39.7,771.3,37.3,769.7,35.4,766.8,34.7,762.7,35.2,757,38.5);
                for(int i=road.last();i>=0;i--){
                    var p=road.point(i);
                    if(p.x()>35&&p.x()<755)line.add(new P(p.x(),p.z()));
                }
                add(line,33,.5,29.4,-2.3,27.3,-3.3,24.5,-3.4);
            }
            // Round the survey corners without cutting across a parapet.
            for(int pass=0;pass<3;pass++){
                var smooth=new ArrayList<P>();
                smooth.add(line.get(0));
                for(int i=1;i<line.size();i++){
                    var a=line.get(i-1);var b=line.get(i);
                    smooth.add(a.mix(b,.21));smooth.add(a.mix(b,.79));
                }
                smooth.add(line.get(line.size()-1));line=smooth;
            }
            points=line.toArray(P[]::new);along=new double[points.length];
            for(int i=1;i<points.length;i++)along[i]=along[i-1]+points[i-1].gap(points[i]);
            ticks=(int)round(along[along.length-1]/STRIDE);
        }
        private static void add(ArrayList<P> line,double... p){
            for(int i=0;i<p.length;i+=2)line.add(new P(p[i],p[i+1]));
        }
        Mark at(int step){
            double d=along[along.length-1]*step/ticks;
            int n=Arrays.binarySearch(along,d);
            int i=min(points.length-1,max(1,n>=0?n:-n-1));
            var a=points[i-1];var b=points[i];double gap=along[i]-along[i-1];
            var f=a.mix(b,(d-along[i-1])/gap);
            return new Mark(f.x,f.z,(b.x-a.x)/gap,(b.z-a.z)/gap);
        }
    }
}
