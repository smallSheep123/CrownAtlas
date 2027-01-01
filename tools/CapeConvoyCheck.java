package cn.crownatlas;

import cn.crownatlas.LakeCourse.Pose;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.CapeConvoy.*;
import static cn.crownatlas.PassageClearance.Status.CLEAR;
import static java.lang.Math.*;

/** Sea, not just river water: every square of the measured field must be
 * below the natural coastline and unchanged by the outflow's excavation. */
public final class CapeConvoyCheck implements PassageClearance.Survey {
    private static final int WEST=5470,EAST=5626,NORTH=15656,SOUTH=15872;
    private final SeaMarks.Site[] rocks=SeaMarks.sites().stream().filter(s->
            DeltaCourse.district(s.x(),s.z())).toArray(SeaMarks.Site[]::new);
    private final boolean[] chart=new boolean[256*512];
    private double coast=-Double.MAX_VALUE,rig=999,beam=999,traffic=999;
    private int depth=999,columns,checks,reads;
    private void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private boolean field(int x,int z){return x>=WEST&&x<=EAST&&z>=NORTH&&z<=SOUTH;}
    @Override public PassageClearance.Status column(int x,int z,boolean keel){
        if(x<5400||x>=5656||z<15440||z>=15952)throw new AssertionError("outside chart");
        int index=x-5400+256*(z-15440);
        if(chart[index])return CLEAR;
        chart[index]=true;columns++;
        var cell=Atlas.at(x,z);
        if(cell.bed()>61||cell.road()||cell.span()||cell.reserved()||cell.quay()||cell.spur())
            throw new AssertionError("obstacle "+x+","+z);
        for(var b:Atlas.tile(x,z).lights)if(max(abs(b.x()-x),abs(b.z()-z))<=(b.kind()<2?1:4))
            throw new AssertionError("buoy "+b);
        for(var r:rocks)if(abs(r.x()-x)<=r.rx()&&abs(r.z()-z)<=r.rz())throw new AssertionError("reef "+r);
        for(var p:Atlas.tile(x,z).places)if(max(abs(p.x()-x),abs(p.z()-z))<=34)throw new AssertionError("site "+p);
        if(field(x,z)){
            double natural=Relief.natural(x,z);
            coast=max(coast,Relief.coast(x,z));depth=min(depth,63-cell.bed());
            if(coast>=0||Outflow.bed(x,z,natural)!=natural||Inland.distance(x,z)<=0||depth<5)
                throw new AssertionError("not open sea at "+x+","+z);
        }
        return CLEAR;
    }
    private static Pose pose(int t,int k){return k==0?at(t):wing(t,k-1);}
    private static double axis(ShipFrame a,ShipFrame b,double u,double v,double c,double s){
        return max(abs(a.u(b.x(),b.z()))-u*(1+c)-v*s,abs(a.v(b.x(),b.z()))-v*(1+c)-u*s);
    }
    private static double gap(ShipFrame a,ShipFrame b,double u,double v){
        double c=abs(a.c()*b.c()+a.s()*b.s()),s=abs(a.c()*b.s()-a.s()*b.c());
        return max(axis(a,b,u,v,c,s),axis(b,a,u,v,c,s));
    }
    private void path(){
        for(int z=NORTH;z<=SOUTH;z++)for(int x=WEST;x<=EAST;x++)column(x,z,true);
        check(at(0).equals(DeltaCourse.at(true,true,0))&&at(LAST).equals(at(0))&&
                at(LAST).equals(DeltaCourse.at(true,false,DeltaCourse.last(true,false)))&&
                START>0&&STOP<TURN&&count()==3,"wrong berth, departure or split");
        var decks=new DeckMotion[4];
        double parallel=0;
        for(int t=0;t<=LAST;t++)for(int i=0;i<4;i++){
            var p=pose(t,i);var a=pose(max(0,t-1),i);
            double d=hypot(p.x()-a.x(),p.z()-a.z()),turn=IEEEremainder(p.yaw()-a.yaw(),360);
            check(d<.375001&&abs(p.speed()-a.speed())<.004&&abs(turn)<1&&
                    p.speed()>=0&&p.speed()<=.375&&abs(d-.5*(p.speed()+a.speed()))<.0001,"speed");
            if(t==0){
                decks[i]=new DeckMotion();decks[i].reset(p.x(),p.z(),p.yaw());
            }else{
                decks[i].accept(p.x(),p.z());
                check(decks[i].advance(p.yaw(),round(p.speed()*200)/200.),"walking deck");
            }
            if(i>0){
                check(p.openSide()==0&&p.yaw()==0&&(p.speed()==0)==(t<=START||t>=STOP),"escort rail");
                if(t>=FORM&&t<=BREAK)check(p.speed()==at(t).speed()&&abs(p.z()-at(t).z())<1e-6,
                        "unstable formation");
                check(field((int)floor(p.x()-7.25),(int)floor(p.z()-12.5))&&
                        field((int)floor(p.x()+7.25),(int)floor(p.z()+12.5)),"escort left surveyed water");
            }else if(t>FORM&&t<=BREAK)parallel+=d;
            for(int sub=0;sub<2;sub++){
                double x=sub==0?p.x():(a.x()+p.x())/2,z=sub==0?p.z():(a.z()+p.z())/2;
                float yaw=(float)(p.yaw()-turn*sub*.5);
                var h=new PassageClearance.Footprint(ShipFrame.of(x,z,yaw));
                check(SailingLane.safe(x,z,yaw)&&h.scan(this)==CLEAR&&
                        !h.overlaps(5586.5,15514.5,2.5,11.5,false),"hull, yard or landing");
                for(int sign:new int[]{-1,1})
                    check(!h.overlaps(5589+3./32,15514.5+sign*9,3./32,.5,false),"ladder");
            }
            for(int j=0;j<4;j++)if(j!=i){
                var q=pose(t,j);
                var b=pose(max(0,t-1),j);
                traffic=min(traffic,max(abs(p.x()-b.x()),abs(p.z()-b.z())));
                beam=min(beam,gap(p.frame(),q.frame(),4.5,12.5));
                rig=min(rig,gap(p.frame(),q.frame(),7.25,8));
            }
        }
        System.out.printf(Locale.ROOT,"CAPE_FIELD width=%d length=%d depth=%d coast=%.2f columns=%d hullGap=%.2f yardGap=%.2f traffic=%.2f parallel=%.3f turn=%d last=%d%n",
                EAST-WEST+1,SOUTH-NORTH+1,depth,coast,columns,beam,rig,traffic,parallel,TURN,LAST);
        check(traffic>16.5&&rig>=5.49&&beam>=10.99&&parallel>149,"insufficient clearance");
    }
    private LakeLaunch read(CompoundTag t)throws Exception{
        var buf=new ByteArrayOutputStream();NbtIo.writeCompressed(t,buf);reads++;
        return LakeLaunch.readSouth(NbtIo.readCompressed(new ByteArrayInputStream(buf.toByteArray())));
    }
    private void book()throws Exception{
        var boat=LakeLaunch.freshSouth(5569.5,15514.5);
        var who=new UUID(99,1);var other=new UUID(99,2);
        var ids=new HashSet<UUID>();ids.add(boat.ship());
        for(int i=0;i<count();i++)ids.add(LakeWings.identity(boat.ship(),i));
        var ship=boat.ship();var token=boat.pierToken();
        var call=PacketPier.WEST.from(PacketPier.CAPE);
        check(ids.size()==4&&boat.atCape()&&!boat.startCape(ship)&&!LakeLaunch.freshSouth(false).startCape(who)&&
                !LakeLaunch.freshSouth(5500.5,10596.5).startCape(who),"wrong origin");
        check(boat.remember(who,at(0).x()-2,67,at(0).z())&&!boat.startCape(other)&&boat.startCape(who)&&
                !boat.startCape(who)&&!boat.start(who)&&boat.offshore()&&boat.previewEmpty(token,PacketPier.WEST,call)==null,
                "missing drill");
        for(int i=0;i<LAST;i++){
            var p=at(i);
            check(boat.tick()==i&&boat.length()==LAST&&boat.pose().equals(p)&&boat.owns(who)&&
                    boat.remember(who,p.frame().wx(-2,0),67,p.frame().wz(-2,0)),"lost passenger");
            if(i==0||i==FORM||i==BREAK||i==TURN||i==LAST-1){
                var raw=boat.save(new CompoundTag());
                check(raw.getInt("v")==7&&raw.getInt("wings")==3&&LakeLaunch.read(raw).locked(),"wrong file");
                boat=read(raw);
                check(!boat.locked()&&boat.offshore()&&boat.ship().equals(ship)&&!boat.sailing()&&boat.tick()==i&&
                        boat.rejoin(who,p.frame().wx(-2,0),67,p.frame().wz(-2,0))!=null&&
                        SpindleRestPlan.target(boat)<0&&boat.restPlan(who)==null&&!boat.resume(other)&&
                        !boat.advance(who)&&boat.resume(who)&&!boat.missBerth(who),"wrong rejoin");
                if(i==FORM)for(int k=0;k<7;k++){
                    var bad=raw.copy();
                    switch(k){
                        case 0->bad.putInt("v",6);case 1->bad.putInt("wings",2);case 2->bad.putString("origin","west");
                        case 3->bad.putBoolean("upstream",false);case 4->bad.putInt("tick",LAST);
                        case 5->bad.putString("leg","cape");case 6->bad.putString("state","BERTH");
                    }
                    var locked=read(bad);
                    check(locked.locked()&&locked.save(new CompoundTag()).equals(bad),"changed invalid drill");
                }
            }
            check(boat.advance(who),"frozen deck");
        }
        check(boat.tick()==0&&boat.atCape()&&!boat.convoy()&&boat.ship().equals(ship)&&
                boat.save(new CompoundTag()).getInt("v")==6&&boat.clear(who)&&
                !boat.callEmpty(token,PacketPier.WEST,call),"wrong landing or stale call");
        var onCall=read(boat.save(new CompoundTag()));
        check(onCall.callEmpty(onCall.pierToken(),PacketPier.WEST,call)&&onCall.atFerry(),"lost empty calls");
        check(boat.start(who)&&!boat.convoy()&&boat.length()==DeltaCourse.last(true,true),"lost normal service");
        for(int i=0;i<500;i++)check(boat.advance(who),"normal advance");
        var here=boat.pose();
        check(boat.remember(who,here.x(),67,here.z())&&boat.pause(who)&&boat.restPlan(who)!=null,"lost cabin rest");
    }
    public static void main(String... args)throws Exception{
        var test=new CapeConvoyCheck();test.path();test.book();
        System.out.println("CAPE_CONVOY_OK checks="+test.checks+" reads="+test.reads);
    }
}
