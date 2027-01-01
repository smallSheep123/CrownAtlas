package cn.crownatlas;

import cn.crownatlas.LakeCourse.Pose;
import java.util.Locale;
import static cn.crownatlas.LakeConvoy.*;
import static cn.crownatlas.PassageClearance.Status.CLEAR;
import static java.lang.Math.*;

/** Survey the new water only. Both harbour legs must be the exact poses
 * covered by LakeCourseCheck, including its ladder and gangway clearances. */
public final class LakeConvoyCheck implements PassageClearance.Survey {
    private static final int X=2464,Z=-16,W=384,D=144;
    private static final double[] LANES={4.5,21.5,55.5};
    private final boolean[] chart=new boolean[W*D];
    private int depth=999,columns,scans,pairs,lights;
    private double step,turn,gap=Double.POSITIVE_INFINITY,metres;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static void invalid(Runnable call){
        try{call.run();}catch(IllegalArgumentException expected){return;}
        throw new AssertionError("accepted invalid convoy position");
    }
    @Override public PassageClearance.Status column(int x,int z,boolean keel){
        if(x<X||x>=X+W||z<Z||z>=Z+D)throw new AssertionError("outside survey "+x+","+z);
        int index=(z-Z)*W+x-X;
        if(chart[index])return CLEAR;
        var cell=Atlas.at(x,z);
        if(x<=2473||cell.road()||cell.span()||cell.spur()||cell.quay()||cell.bed()>61)
            throw new AssertionError("harbour or shallow column "+x+","+z+" bed="+cell.bed());
        for(var b:Atlas.tile(x,z).lights)
            if(max(abs(x-b.x()),abs(z-b.z()))<=4)throw new AssertionError("light "+b);
        // Exclude even the dry-fringe decoration envelope of every island.
        // The northern ring fort's outside landing ends at (2674,-125).
        for(var island:Inland.isles)
            if(abs(x-island.x())<island.rx()*1.31+12&&abs(z-island.z())<island.rz()*1.31+12)
                throw new AssertionError("island perimeter "+x+","+z);
        depth=min(depth,Relief.SEA-cell.bed());
        columns++;chart[index]=true;
        return CLEAR;
    }
    private static Pose ship(int t,int i){return i==0?at(t):wing(t,i-1);}
    private void motion(int i,int tick,Pose a,Pose b,DeckMotion deck){
        double dx=b.x()-a.x(),dz=b.z()-a.z();
        double d=hypot(dx,dz),yaw=abs(b.yaw()-a.yaw()),angle=toRadians((b.yaw()+a.yaw())*.5);
        double along=-dx*sin(angle)+dz*cos(angle);
        if(!(d<=.375001&&abs(b.speed())<=.375&&yaw<2&&abs(b.speed()-a.speed())<=.00401&&
                abs(along-(a.speed()+b.speed())*.5)<.0001&&abs(dx*cos(angle)+dz*sin(angle))<.001))
            throw new AssertionError("discontinuous motion ship="+i+" tick="+tick+" "+a+" -> "+b);
        deck.accept(b.x(),b.z());
        check(deck.advance(b.yaw(),round(200*b.speed())/200.),"disconnected deck");
        step=max(step,d);turn=max(turn,yaw);
        if(i==0){
            metres+=d;
            check(b.openSide()==(tick==LAST?-1:0),"passenger gate open at sea");
            check(tick==BACKING||tick==LAST?b.speed()==0:tick<BACKING?b.speed()>0:b.speed()<0,"wrong gear");
            if((a.x()>=2469.5)!=(b.x()>=2469.5)){
                lights++;
                check(abs(b.z()-38.5)<1e-6&&abs(b.yaw())==90,"off-centre fairway");
            }
        }else{
            check(b.z()==LANES[i-1]&&b.yaw()==-90&&b.openSide()==0&&
                    b.speed()>=0&&b.x()>=a.x(),"escort lane or boarding");
            if(tick<=FORM-RAMP)check(b.equals(ship(0,i)),"drifting at departure");
            else if(tick>=BREAK+RAMP)check(b.equals(ship(LAST,i)),"drifting after release");
            else{
                check(b.speed()>0&&abs(b.x()-at(tick).x())+25<=64&&abs(b.z()-at(tick).z())+12<=64,
                        "moving escort outside four chunks of the deck");
                if(tick>=FORM&&tick<=BREAK)check(b.x()==at(tick).x()&&abs(b.speed()-at(tick).speed())<1e-9,
                        "escort out of formation");
            }
        }
    }
    private static ShipFrame halfway(Pose a,Pose b){
        return ShipFrame.of((a.x()+b.x())*.5,(a.z()+b.z())*.5,(a.yaw()+b.yaw())*.5f);
    }
    private void inspect(){
        invalid(()->at(-1));invalid(()->at(LAST+1));invalid(()->wing(-1,0));invalid(()->wing(LAST+1,1));
        invalid(()->wing(FORM,-1));invalid(()->wing(BREAK,3));
        check(at(0).equals(at(LAST))&&at(0).openSide()==-1&&LIGHTS==LakeCourse.LIGHTS&&
                LAST-BACKING==LakeCourse.LAST-LakeCourse.BACKING,"changed harbour");
        check(LIGHTS<FORM-RAMP&&FORM<BREAK&&BREAK+RAMP<TURN&&TURN<BACKING&&
                abs(at(TURN).x()-2823.5)<.25&&abs(at(TURN).yaw())<.4,"missing outside turn");
        double cruise=at(BREAK).x()-at(FORM).x();
        check(cruise>=140&&abs(at(FORM-RAMP).x()-2499.5)<.3&&abs(wing(0,0).x()-2535.5)<.2,
                "wrong start or too short");
        int first=0,last=LAST;
        while(first<FORM&&at(first).equals(LakeCourse.at(first)))first++;
        while(last>TURN&&at(last).equals(LakeCourse.at(LakeCourse.LAST-(LAST-last))))last--;
        check(first>LIGHTS&&last<BACKING&&at(first-1).x()>2487&&at(last+1).x()>2487&&
                at(first-1).yaw()==-90&&at(last+1).yaw()==90,"not spliced onto the original straights");
        var decks=new DeckMotion[4];
        for(int i=0;i<4;i++){
            var p=ship(0,i);decks[i]=new DeckMotion();decks[i].reset(p.x(),p.z(),p.yaw());
        }
        var fleet=new ShipFrame[4];
        for(int t=1;t<=LAST;t++){
            for(int i=0;i<4;i++)motion(i,t,ship(t-1,i),ship(t,i),decks[i]);
            for(int sample=0;sample<2;sample++){
                for(int i=0;i<4;i++){
                    var p=ship(t,i);
                    fleet[i]=sample==0?halfway(ship(t-1,i),p):p.frame();
                }
                for(int i=0;i<4;i++){
                    var own=fleet[i];var bounds=new PassageClearance.Footprint(own);
                    if(i==0?t>=first&&t<=last+1:t==1||t>FORM-RAMP&&t<=BREAK+RAMP){
                        check(bounds.scan(this)==CLEAR,"physical envelope blocked");scans++;
                    }
                    // Every other ship here is an east-facing escort. Its
                    // full deck rectangle safely encloses even the tapered bow.
                    for(int j=i+1;j<4;j++){
                        var other=fleet[j];
                        double x=other.x(),z=other.z();
                        if(bounds.overlaps(x,z,12.5,4.5,false)||bounds.overlaps(x,z,8,7.25,true)||
                                max(abs(own.x()-x),abs(own.z()-z))<16.5)
                            throw new AssertionError("hull, sail or traffic conflict "+i+"/"+j+" tick="+t);
                        gap=min(gap,hypot(own.x()-x,own.z()-z));pairs++;
                    }
                }
            }
        }
        for(int i=0;i<4;i++){
            var p=ship(LAST,i);var d=decks[i];
            check(hypot(p.x()-d.x(),p.z()-d.z())<.01&&abs(p.yaw()-d.yaw())<.01,"deck failed to stop");
        }
        check(lights==2&&gap>=17,"wrong gate or closest approach");
        System.out.printf(Locale.ROOT,
                "LAKE_CONVOY_OK ticks=%d lights=%d start=%d form=%d break=%d stop=%d turn=%d backing=%d "+
                "metres=%.2f shared=%.2f anchors=%.2f,%.2f maxStep=%.5f maxYaw=%.3f gap=%.2f "+
                "pairs=%d scans=%d columns=%d outerDepth=%d%n",
                LAST,LIGHTS,FORM-RAMP,FORM,BREAK,BREAK+RAMP,TURN,BACKING,metres,cruise,wing(0,0).x(),
                wing(LAST,0).x(),step,turn,gap,pairs,scans,columns,depth);
    }
    public static void main(String[] args){new LakeConvoyCheck().inspect();}
}
