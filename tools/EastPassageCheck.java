package cn.crownatlas;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.EastQuay.*;
import static cn.crownatlas.HarbourSlip.*;
import static java.lang.Math.*;

/** Check live-world topology, both directions of the bow-relative pilot, and the existing road-sheet ledger. */
public final class EastPassageCheck {
    private static int depth=99,air=99;
    private static final Set<Long> seen=new HashSet<>();
    private static void check(boolean ok,String detail){
        if(!ok)throw new AssertionError(detail);
    }
    private static void clear(int x,int z){
        if(!seen.add(BlockPos.asLong(x,64,z)))return;
        var c=Atlas.at(x,z);
        if(c.bed()>61||c.quay()||c.spur()||c.span()!=c.road()||
                c.reserved()&&!(x<=9340&&x>=9200&&abs(z+470)<=16))
            throw new AssertionError("ground "+x+","+z+" "+c);
        depth=min(depth,63-c.bed());
        if(c.span()){
            int n=RiverSpan.air(x,z,c);
            check(n>=23,"bridge air "+n);air=min(air,n);
        }
        for(var lamp:Atlas.tile(x,z).lights)
            if(max(abs(lamp.x()-x),abs(lamp.z()-z))<=(lamp.kind()<2?1:4))throw new AssertionError("lamp "+lamp);
        for(var p:Atlas.tile(x,z).places)
            if(max(abs(p.x()-x),abs(p.z()-z))<=34)throw new AssertionError("landmark "+p);
        for(var p:LakeSpot.ALL)
            if(max(abs(x-p.x),abs(z-p.z))<=LakeSpot.EDGE)throw new AssertionError("island "+p.id);
        for(var p:SeaMarks.sites())if(abs(p.x()-x)<=p.rx()&&abs(p.z()-z)<=p.rz())throw new AssertionError("shoal "+p);
        check(abs(x-TURN_X)>1||z!=TURN_Z,"spar");
        check(abs(x-X)>2||z<Z,"dock");
    }
    private static void sweep(double x,double z){
        int bx=(int)floor(x),bz=(int)floor(z);
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)clear(bx+i,bz+j);
    }
    private static void station(){
        var start=FirstStop.AMBERFORD;
        check(start.feet().equals(new BlockPos(9362,66,-470))&&start.yaw==90,"existing central jetty");
        check(AMBER.post().equals(new BlockPos(9341,65,-487))&&EAST.post().equals(new BlockPos(9462,65,-2272)),"posts");
        for(var a:List.of(AMBER,EAST)){
            check(target(a.post().above())==a&&approach(a.x(),a.z())==a,"slip");
            check(target(a.post().above(3))==null,"wrong target");
            sweep(a.berth().getX()+.5,a.berth().getZ()+.5);
        }
        check(EastPassage.from(ISLAND.berth())==null&&EastPassage.from(WATCH.berth())==null,"pilot leaked");
        check(EastPassage.from(AMBER.berth()).hint(0,0,0)==null,"off course");
        var channel=Outflow.channels[2];
        check(Atlas.at(EastPassage.ARCH,channel.z(EastPassage.ARCH)).span(),"bridge");
        check(Atlas.at(TURN_X,TURN_Z).bed()<61,"spar depth");
        for(int x=X-5;x<=X+5;x++)for(int z=Z;z<=Z+14;z++){
            var c=Atlas.at(x,z);
            check((x>>4)==(X>>4)&&(z>>4)==(Z>>4)&&!c.reserved()&&!c.road()&&!c.span()&&
                    !c.quay()&&!c.spur()&&c.bed()<=(z==Z+14?66:65),"occupied landing "+x+","+z);
            for(int a=x-Outflow.SHIPPING-1;a<=x+Outflow.SHIPPING+1;a++)
                check(hypot(x-a,z-channel.z(a))>Outflow.SHIPPING+1,"encroaches on shipping");
        }
        var points=EastPassage.course();
        double length=0;
        double x=AMBER.berth().getX()+.5,z=AMBER.berth().getZ()+.5;
        for(int i=1;i<points.size();i++){
            var mark=points.get(i);
            double bx=(i==points.size()-1?EAST.berth().getX():mark.x())+.5;
            double bz=(i==points.size()-1?EAST.berth().getZ():mark.z())+.5;
            int steps=(int)ceil(hypot(bx-x,bz-z)*2);
            for(int t=1;t<=steps;t++)sweep(x+(bx-x)*t/steps,z+(bz-z)*t/steps);
            length+=hypot(bx-x,bz-z);x=bx;z=bz;
        }
        check(length>2700&&length<3200&&air<99,"east arm");
        System.out.println("corridor="+round(length)+"m minDepth="+depth+" air="+air);
    }
    // Follow only the visible hints. Sampling the message every 12 ticks
    // deliberately has more inertia than the client smoke run's helm.
    private static void pilot(HarbourSlip start,HarbourSlip end,double offset){
        var guide=EastPassage.from(start.berth());
        double x=start.berth().getX()+.5,z=start.berth().getZ()+.5,yaw=start.heading()+offset;
        double vx=0,vz=0;
        var marks=new ArrayList<String>();
        for(int i=0;i<1280;i++){
            var note=guide.hint(x,z,yaw);
            if(note==null)throw new AssertionError("lost pilot "+x+","+z+" "+marks);
            if(marks.isEmpty()||!marks.get(marks.size()-1).equals(note.label()))marks.add(note.label());
            if(hypot(x-end.x()-.5,z-end.z()-.5)<=3.15){
                var expected=start==AMBER?List.of("lights","lake","mouth","arch","landing"):
                        List.of("arch","mouth","lake","lights","home");
                check(marks.equals(expected),"wrong legs "+marks);
                check(note.metres()<=3,"wrong distance");return;
            }
            int turn=switch(note.arrow()){
                case "↗"->12;case "→"->46;case "↓"->64;case "↖"->-12;case "←"->-46;case "↑"->0;
                default->throw new AssertionError(note);
            };
            double power=abs(turn)>12?0:note.metres()<28?.007:.034;
            for(int step=0;step<12;step++){
                yaw+=turn/12d;
                vx=.9*vx-sin(toRadians(yaw))*power;vz=.9*vz+cos(toRadians(yaw))*power;
                x+=vx;z+=vz;
                if(hypot(x-end.x()-.5,z-end.z()-.5)>2.95)sweep(x,z);
            }
        }
        throw new AssertionError("never arrived "+x+","+z+" "+marks);
    }
    private static void ledger(){
        var owner=new UUID(121,160);var other=new UUID(121,163);
        check(RoadCharts.centre(9520,-470)==PORT&&RoadCharts.centre(9480,-2810)==KEEP,"chart ids");
        for(int mask=0;mask<8;mask++){
            var b=new VoyageBook();
            b.credit(owner,10);
            if((mask&1)!=0)check(b.buyChart(owner,PORT,b.coins(owner)),"port");
            if((mask&2)!=0)check(b.buyChart(owner,KEEP,b.coins(owner)),"keep");
            if((mask&4)!=0)b.credit(owner,-b.coins(owner));
            long coins=b.coins(owner);
            var old=b.save(new CompoundTag());
            b=VoyageBook.read(old.copy());
            int n=2-Integer.bitCount(mask&3);
            check(!b.locked()&&!b.isDirty()&&b.copyEastCharts(null)<0&&!b.isDirty(),"invalid principal");
            check(b.copyEastCharts(owner)==n&&b.isDirty()==(n>0),"new sheets");
            var tag=b.save(new CompoundTag());
            if(n==0)check(tag.equals(old),"duplicate transaction");
            var after=VoyageBook.read(tag.copy());
            var sheets=after.charts(owner);
            check(!after.locked()&&sheets.ids().length==2&&sheets.bought(PORT)&&sheets.bought(KEEP)&&
                    !after.charts(other).any()&&after.coins(owner)==coins,"road charts");
            check(after.copyEastCharts(owner)==0&&!after.buyChart(owner,KEEP,coins)&&
                    !after.isDirty()&&after.save(new CompoundTag()).equals(tag),"revisit");
            check(after.copyEastCharts(other)==2&&after.coins(other)==6,"independent copies");
            tag.putInt("version",1001);
            var locked=VoyageBook.read(tag.copy());
            check(locked.locked()&&locked.copyEastCharts(owner)<0&&locked.save(new CompoundTag()).equals(tag),"invalid book");
        }
    }
    public static void main(String[] args){
        station();
        for(int i=-16;i<=16;i+=8){pilot(AMBER,EAST,i);pilot(EAST,AMBER,i);}
        ledger();
        System.out.println("EastPassageCheck OK columns="+seen.size()+" pilots=10 ledgers=8");
    }
}
