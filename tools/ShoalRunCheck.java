package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import static cn.crownatlas.ShoalTrail.*;
import static cn.crownatlas.ShoalRun.*;
import static java.lang.Math.*;

/** Optional argument: read-only region directory from a fresh Amberford
 * crossing. The same swept columns are then verified on the real blocks. */
public final class ShoalRunCheck {
    private static final Set<Long> swept=new HashSet<>();
    private static int arch,depth=99,air=99;
    private static SouthLandingCheck.Saved saved;
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private static PassageClearance.Status column(int x,int z,boolean keel){
        if(swept.add(BlockPos.asLong(x,keel?62:71,z))){
            var c=Atlas.at(x,z);
            if(c.bed()>61||c.quay()||c.spur()||c.reserved()||c.span()!=c.road())
                throw new AssertionError("obstruction "+x+" "+z+" "+c);
            depth=min(depth,63-c.bed());
            if(c.span()){
                int clear=RiverSpan.air(x,z,c);
                if(clear<23)throw new AssertionError("pier "+x+" "+z);
                air=min(air,clear);arch++;
            }
            for(var light:Atlas.tile(x,z).lights)if(max(abs(x-light.x()),abs(z-light.z()))<=4)
                throw new AssertionError("signal lamp "+light);
            for(var p:Atlas.tile(x,z).places)if(max(abs(x-p.x()),abs(z-p.z()))<=34)
                throw new AssertionError("quay side building "+p);
            check(abs(x-EastQuay.X)>6||z<EastQuay.Z-3||z>EastQuay.Z+14,"chart hut");
            check(tread(x,z)==0,"walkway");
            if(saved!=null)saved.clear(x,z,keel);
        }
        return PassageClearance.Status.CLEAR;
    }
    private static void passage(){
        int crossings=0;
        Set<java.util.UUID> ids=new HashSet<>();
        for(int lane=0;lane<COUNT;lane++){
            check(ids.add(identity(lane)),"duplicated identity");
            double last=0,metres=0;
            boolean through=false;
            for(int t=0;t<=LAST;t++){
                var pos=at(t,lane);
                var f=pos.frame();
                check(f.covers(f.x(),f.z(),0)&&pos.openSide()==0,"ticketed freighter");
                check(new PassageClearance.Footprint(f).scan(ShoalRunCheck::column)==PassageClearance.Status.CLEAR,
                        "obstructed approach");
                if(Atlas.at((int)floor(f.x()),(int)floor(f.z())).span())through=true;
                if(t>0){
                    var prev=at(t-1,lane);
                    double d=hypot(f.x()-prev.x(),f.z()-prev.z());
                    check(d>0&&d<=.30001&&abs(pos.speed()-last)<=.005001&&prev.yaw()==pos.yaw(),"ship jumped");
                    metres+=d;
                }
                last=pos.speed();
                for(int i=0;i<lane;i++){
                    var other=at(t,i);
                    check(abs(f.v(other.x(),other.z()))<1e-7&&abs(f.u(other.x(),other.z()))>14.5,
                            "rig overlap or stagger");
                }
            }
            check(abs(metres-132)<1e-6&&last==0&&through,"did not cross bridge");
            crossings++;
        }
        check(crossings==4&&arch>100&&air>=23&&depth>1,"wrong convoy");
    }
    private static void path(){
        check(centre(BASE)==9456&&centre(FORK)==9393&&height(BASE)==132&&height(FORK)==177,"bad approach");
        for(int i=9455;i<=9461;i++)check(tread(i,-2268)==132,"gap at hut");
        int prev=132;
        for(int z=BASE;z<=FORK;z++){
            int x=centre(z),h=height(z);
            check(abs(prev-h)<=1&&abs(x-centre(max(BASE,z-1)))<=1,"steep bend "+z);
            for(int dx=-1;dx<=1;dx++){
                var c=Atlas.at(x+dx,z);
                int built=tread(x+dx,z);
                if(z==FORK&&dx<=0){
                    check(c.road()&&!c.span()&&built==0&&2*(c.y()+1)+(c.step()?1:0)==h,"lost road");
                    continue;
                }
                check(!c.road()&&!c.spur()&&!c.reserved()&&h==built,"overwritten route "+x+","+z);
                if(z>=-2260)check(abs(2*(c.y()+1)-h)<=3&&!c.water(),"bank cut "+x+","+z);
                if(saved!=null){
                    int floor=(h-1)/2;
                    var block=saved.at(x+dx,floor,z);
                    check((h&1)==1?block.endsWith("_slab/bottom"):!block.equals("air")&&!block.equals("water"),"missing step");
                    for(int y=floor+1;y<=floor+3;y++)
                        check(saved.at(x+dx,y,z).equals("air"),"canopy "+(x+dx)+","+y+","+z);
                }
            }
            prev=h;
        }
        var keep=Atlas.graph.towns.get(EastQuay.KEEP);
        var gate=keep.entrance(Routes.S);
        check(gate.x()==9514&&gate.z()==-2636,"gate moved");
        var road=RegionalRoads.at(keep.id(),Routes.S);
        check(road.to()==EastQuay.PORT,"wrong cart road");
        double length=0;
        int last=177;
        for(int i=road.line().size()-1;i>0;i--){
            var a=road.line().get(i);
            var b=road.line().get(i-1);
            int n=(int)ceil(a.dist(b)*3);
            for(int j=0;j<n;j++){
                var p=a.at(b,j/(double)n);
                int x=(int)round(p.x()),z=(int)round(p.z());
                if(z>FORK||z<gate.z())continue;
                var c=Atlas.at(x,z);
                int h=2*(c.y()+1)+(c.step()?1:0);
                if(!c.road()||abs(h-last)>1)throw new AssertionError("road break "+x+","+z+" "+last+" "+c);
                last=h;length+=a.dist(b)/n;
            }
        }
        check(length>520&&last==240,"short approach "+length+" "+last);
        for(int x=9345;x<=9358;x++){
            var c=Atlas.at(x,-2215);
            if(c.road())check(c.span()&&c.y()+1==DECK&&!c.step(),"missing balcony");
        }
    }
    private static void ledger(){
        var s=new ShoalRun();
        check(!s.advance(true,5)&&s.release()&&!s.release(),"unauthorised advance");
        for(int i=0;i<LAST;i++){
            var prior=s.save(new net.minecraft.nbt.CompoundTag());
            s=read(prior);
            check(!s.locked()&&s.moving()&&!s.release()&&!s.advance(false,10+i)&&s.step()==i,"hold or resume");
            check(s.advance(true,10+i)&&s.step()==i+1,"lost step");
        }
        var end=s.save(new net.minecraft.nbt.CompoundTag());
        s=read(end);long ready=9+LAST+WAIT;
        check(!s.moving()&&!s.release()&&!s.advance(true,ready)&&!s.renew(ready-1,true)&&!s.renew(ready,false)&&
                s.renew(ready,true)&&s.release(),"cooldown or second wave");
        for(String k:new String[]{"v","go","step","next"}){
            var t=end.copy();t.remove(k);
            var bad=read(t);
            check(bad.locked()&&!bad.release()&&!bad.advance(true,1)&&!bad.isDirty(),"accepted incomplete clock");
        }
        end.putInt("v",2);check(read(end).locked(),"accepted future version");
    }
    public static void main(String[] args){
        if(args.length>0)saved=new SouthLandingCheck.Saved(Path.of(args[0]));
        path();ledger();passage();
        System.out.println("SHOAL_RUN_OK ships=4 ticks="+LAST+" columns="+swept.size()+" arch="+arch+
                " depth="+depth+" air="+air+" slope="+(FORK-BASE)+" gate=163 reloads="+LAST+" region="+(saved!=null));
    }
}
