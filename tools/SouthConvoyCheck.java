package cn.crownatlas;

import cn.crownatlas.LakeCourse.Pose;
import java.util.Locale;
import static cn.crownatlas.PassageClearance.Status.CLEAR;
import static cn.crownatlas.SouthConvoy.*;
import static java.lang.Math.*;

/** The ordinary packet and both docks are covered by SouthPacketCheck.
 * Scan the additional formation water here. Check traffic for the entire
 * journey, including the packet overtaking the anchored ships on its turn. */
public final class SouthConvoyCheck implements PassageClearance.Survey {
    private static final int X=5632,Z=2480,W=160,D=240;
    private static final int START=FORM-RAMP,STOP=BREAK+RAMP;
    private final byte[] chart=new byte[W*D];
    private int depth=999,air=999,lights=999,columns,spans,scans,pairs,simultaneous;
    private double gap=999,traffic=999,range,step,turn,shared;
    private boolean under;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    private static void reject(Runnable work){
        try{work.run();}catch(IllegalArgumentException expected){return;}
        throw new AssertionError("accepted invalid escort tick or lane");
    }
    private byte chart(int x,int z){
        if(x<X||x>=X+W||z<Z||z>=Z+D)throw new AssertionError("outside survey "+x+","+z);
        int i=x-X+W*(z-Z);
        if(chart[i]!=0)return chart[i];
        var c=Atlas.at(x,z);
        if(c.bed()>61||c.road()!=c.span()||c.quay()||c.spur()||SouthLanding.deck(x,z)||
                SouthLanding.tread(x,z)!=0||x==SouthLanding.X+1&&abs(z-SouthLanding.Z)==9)
            throw new AssertionError("bed, pier, post or ladder "+x+","+z+" "+c);
        for(var b:Atlas.tile(x,z).lights){
            int margin=max(abs(x-b.x()),abs(z-b.z()))-(b.kind()<2?1:4);
            if(margin<=0)throw new AssertionError("navigation mark "+b);
            lights=min(lights,margin);
        }
        if(c.span()){
            var arch=RiverSpan.on(Atlas.tile(x,z),x,z,c.along(),c.route());
            int headroom=RiverSpan.air(x,z,c);
            if(arch==null||arch.x!=5718||arch.z!=2637||headroom<23)
                throw new AssertionError("pier or low arch "+x+","+z+" clearance="+headroom);
            air=min(air,headroom);spans++;
        }
        depth=min(depth,Relief.SEA-c.bed());columns++;
        return chart[i]=(byte)(c.span()?2:1);
    }
    @Override public PassageClearance.Status column(int x,int z,boolean keel){
        if(chart(x,z)==2&&keel)under=true;
        return CLEAR;
    }
    private boolean water(ShipFrame f){
        var hull=new PassageClearance.Footprint(f);
        under=false;
        check(hull.scan(this)==CLEAR,"ordinary clearance");
        // A quarter tick from either endpoint or midpoint: centre travels
        // <= .094 m, rotation sweeps <= .030 m at the far end of the bow.
        // A slightly expanded block test covers cells touched between samples.
        int cx=(int)floor(f.x()),cz=(int)floor(f.z());
        for(int x=cx-13;x<=cx+13;x++)for(int z=cz-13;z<=cz+13;z++)
            if(hull.overlaps(x+.5,z+.5,.65,.65,false)||hull.overlaps(x+.5,z+.5,.65,.65,true))chart(x,z);
        scans++;
        return under;
    }
    private static Pose ship(int t,int i){return i==0?SouthCourse.at(false,t):wing(t,i-1);}
    private static ShipFrame midpoint(Pose a,Pose b){
        return ShipFrame.of((a.x()+b.x())*.5,(a.z()+b.z())*.5,(a.yaw()+b.yaw())*.5f);
    }
    private void motion(int t,int i,DeckMotion deck){
        var a=ship(t-1,i);var b=ship(t,i);
        double dx=b.x()-a.x(),dz=b.z()-a.z(),angle=toRadians((a.yaw()+b.yaw())*.5);
        double d=hypot(dx,dz),yaw=abs(b.yaw()-a.yaw());
        if(!(d<=.375001&&b.speed()>=0&&b.speed()<=LakeCourse.CRUISE_SPEED&&
                yaw<.5&&abs(a.speed()-b.speed())<.00401&&
                abs(-dx*sin(angle)+dz*cos(angle)-(a.speed()+b.speed())*.5)<.0001&&
                abs(dx*cos(angle)+dz*sin(angle))<.001))throw new AssertionError("drift "+t+" #"+i+" "+a+" -> "+b);
        step=max(step,d);turn=max(turn,yaw);
        deck.accept(b.x(),b.z());
        check(deck.advance(b.yaw(),round(b.speed()*200)/200.),"lost physical deck");
        if(i==0){
            if(t>FORM&&t<=BREAK)shared+=d;
            return;
        }
        check(b.openSide()==0,"open escort rail");
        if(t<=START||t>=STOP){
            check(b.speed()==0&&b.equals(ship(t<=START?0:SouthCourse.last(false),i)),"moving at anchor");
        }else{
            check(b.speed()>0,"unplanned halt");
            var p=ship(t,0);
            if(t>=FORM&&t<=BREAK){
                var first=ship(FORM,i);var lead=ship(FORM,0);
                check(b.yaw()==p.yaw()&&b.speed()==p.speed()&&abs(b.x()-p.x()-first.x()+lead.x())<1e-8&&
                        abs(b.z()-p.z()-first.z()+lead.z())<1e-8,"left formation");
            }
        }
    }
    // Bounding rectangles enclose even the tapered ends of the decks. Test
    // all four separating axes, including when only the lead is turning.
    private static double axes(ShipFrame a,ShipFrame b,double u,double v,double c,double s){
        return max(abs(a.u(b.x(),b.z()))-u*(1+c)-v*s,abs(a.v(b.x(),b.z()))-v*(1+c)-u*s);
    }
    private static double clearance(ShipFrame a,ShipFrame b,double u,double v){
        double c=abs(a.c()*b.c()+a.s()*b.s()),s=abs(a.c()*b.s()-a.s()*b.c());
        return max(axes(a,b,u,v,c,s),axes(b,a,u,v,c,s));
    }
    private void traffic(ShipFrame a,ShipFrame b){
        // LakeFerry checks a 32 m traffic box against a one-block entity,
        // including each proposed next position against every previous one.
        traffic=min(traffic,max(abs(a.x()-b.x()),abs(a.z()-b.z())));
        if(traffic<=16.5)throw new AssertionError("traffic stop "+a+" "+b);
    }
    private static double extent(double x,double z){
        return max(max(4.5*x+8.5*z,.5*x+12.5*z),7.25*x+8*z);
    }
    private void inspect(){
        int last=SouthCourse.last(false),bridge=SouthCourse.bridge(false);
        check(count()==3&&0<START&&FORM<bridge&&bridge<BREAK&&STOP<last,"wrong leg");
        reject(()->wing(-1,0));reject(()->wing(last+1,0));reject(()->wing(bridge,-1));reject(()->wing(bridge,count()));
        var decks=new DeckMotion[4];
        var fleet=new ShipFrame[4];
        for(int i=0;i<4;i++){
            var p=ship(0,i);decks[i]=new DeckMotion();decks[i].reset(p.x(),p.z(),p.yaw());
        }
        for(int t=1;t<=last;t++){
            for(int i=0;i<4;i++)motion(t,i,decks[i]);
            for(int half=1;half>=0;half--){
                int crossing=0;
                for(int i=0;i<4;i++){
                    var p=ship(t,i);
                    var f=fleet[i]=half==1?midpoint(ship(t-1,i),p):p.frame();
                    if(t<START||t>STOP)continue;
                    if(water(f))crossing++;
                    var a=fleet[0];
                    range=max(range,max(abs(a.x()-f.x())+extent(abs(a.c()),abs(a.s()))+extent(abs(f.c()),abs(f.s())),
                            abs(a.z()-f.z())+extent(abs(a.s()),abs(a.c()))+extent(abs(f.s()),abs(f.c()))));
                }
                if(half==0&&crossing==4)simultaneous++;
                if(t==bridge&&half==0)check(crossing==4,"not all keels under the same bridge");
                for(int i=0;i<4;i++)for(int j=i+1;j<4;j++){
                    var a=fleet[i];var b=fleet[j];
                    traffic(a,b);
                    if(half==0){traffic(a,ship(t-1,j).frame());traffic(b,ship(t-1,i).frame());}
                    gap=min(gap,min(clearance(a,b,4.5,12.5),clearance(a,b,7.25,8)));
                    if(gap<=.3)throw new AssertionError("sail or deck contact "+t+" #"+i+"/"+j);
                    pairs++;
                }
            }
        }
        for(int i=0;i<4;i++){
            var p=ship(last,i);var d=decks[i];
            check(hypot(p.x()-d.x(),p.z()-d.z())<.01&&abs(p.yaw()-d.yaw())<.01,"deck failed to stop");
        }
        check(range<64,"moving escort beyond four chunks: "+range);
        check(simultaneous>=20&&spans>0,"incomplete bridge crossing: "+simultaneous);
        check(shared>=100&&lights<999,"short or unmarked route: "+shared+" lights="+lights);
        System.out.printf(Locale.ROOT,"SOUTH_CONVOY_OK ships=4 start=%d form=%d arch=%d break=%d stop=%d last=%d "+
                "shared=%.2f simultaneous=%d scans=%d columns=%d bridge=%d water=%d air=%d lights=%d "+
                "step=%.5f turn=%.3f pairs=%d gap=%.2f traffic=%.2f range=%.2f%n",
                START,FORM,bridge,BREAK,STOP,last,shared,simultaneous,scans,columns,spans,depth,air,lights,
                step,turn,pairs,gap,traffic,range);
    }
    public static void main(String[] args){new SouthConvoyCheck().inspect();}
}
