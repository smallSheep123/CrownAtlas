package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import static java.lang.Math.*;

/** Compare every hoof to the handler's actual earlier position. No client. */
public final class PackRoadCheck {
    private static void ok(boolean value,String why){if(!value)throw new AssertionError(why);}
    private static void crowds(){
        var direction=new PackRoad.Mark(0,0,1,0);
        var lane=new PackRoad.Passing();
        int scans=0,queries=0;
        double closest=5;
        // Equal-distance players are encountered in arbitrary login order.
        lane.begin(0);lane.watch(direction,8,.5);lane.watch(direction,8,-.5);
        int first=lane.finish();lane.clear();
        lane.begin(0);lane.watch(direction,8,-.5);lane.watch(direction,8,.5);
        ok(lane.finish()==first,"passing depends on player order");
        lane.clear();lane.begin(-PackRoad.SHOULDER);lane.watch(direction,1,1.46);
        ok(lane.finish()<0,"reloaded into an oncoming player");
        for(int total:new int[]{1,2,4,8,32,64})for(int side:new int[]{-1,1})for(int reverse:new int[]{0,1}){
            var clock=new PackRoad.Clock();
            clock.phase=reverse==0?PackRoad.start():PackRoad.back()+PackRoad.REST;
            for(int i=0;reverse==0?clock.now().guide().x()<711:clock.now().guide().x()>746;i++){
                ok(i<PackRoad.period(),"missing passing place");clock.advance(0);
            }
            var start=clock.now().guide();
            lane.clear();
            int sign=reverse==0?1:-1;
            int wish=0;
            for(int tick=0;tick<500;tick++){
                var step=clock.now();
                var a=step.guide();
                double x=start.x()+sign*17.5,z=start.z();
                if(tick%5==0){
                    scans++;
                    lane.begin(clock.side());
                    for(int n=0;n<total;n++){
                        double lateral=n==0?0:n==1?side*1.65:(n%2==0?1:-1)*(3+n*.03);
                        lane.watch(a,x-a.x(),z-a.z()+sign*lateral);
                        queries++;
                    }
                    wish=lane.finish();
                }
                for(var body:new PackRoad.Mark[]{a,step.mule()}){
                    closest=min(closest,hypot(x-body.x(),z-body.z()));
                    if(total>1)closest=min(closest,hypot(x-body.x(),z-body.z()+sign*side*1.65));
                }
                if(abs(a.x()-x)<.15&&total>1)
                    ok(clock.side()==-side*PackRoad.SHOULDER,"walked into occupied shoulder");
                clock.advance(wish);
            }
            ok(clock.side()==0&&clock.tail()==0,"did not rejoin after passing");
        }
        ok(closest>1.4,"pannier gap "+closest);
        System.out.println("PACK_CROWD players=1,2,4,8,32,64 scans="+scans+" reads="+queries+" gap="+closest);
    }
    public static void main(String[] args){
        crowds();
        var marks=new PackRoad.Mark[PackRoad.LAG+1];
        int samples=0,checks=0,rests=0,changes=0;
        double clearance=8,peak=0;
        for(int sign:new int[]{0,1,-1}){
            var clock=new PackRoad.Clock();clock.phase=0;
            var prev=clock.now();int move=0;
            for(int t=0;t<PackRoad.period();t++){
                var at=clock.now();
                var a=at.guide();var b=at.mule();
                double gap=a.distance(b);
                clearance=min(clearance,gap);samples++;
                ok(gap>2.18&&gap<3.12,"cord length "+gap+" phase="+t);
                peak=max(peak,max(prev.guide().distance(a),prev.mule().distance(b)));
                if(at.stop()==0)rests++;
                if(at.grain()!=prev.grain()){
                    changes++;
                    ok(!at.moving()&&at.stop()==PackRoad.REST/2,"cargo changed on road");
                }
                if(at.moving()){
                    marks[move%marks.length]=a;
                    if(move>=PackRoad.LAG)ok(marks[(move-PackRoad.LAG)%marks.length].distance(b)<.00001,"cut corner "+t);
                    move++;
                }
                if(a.x()>421&&a.x()<692)ok(clock.side()==0&&clock.tail()==0,"shoulder on wetland");
                int wish=sign*PackRoad.SHOULDER;
                if(t%11==0||!at.moving()){
                    var tag=clock.write(t);
                    var restored=PackRoad.Clock.read(tag);
                    ok(restored!=null&&restored.write(t).equals(tag)&&restored.now().equals(at),"trace lost "+t);
                    clock=restored;checks++;
                }
                var step=clock.tryStep(wish);
                clock.advance(wish);ok(step.equals(clock.now()),"proposal differs");
                prev=at;
            }
            ok(clock.phase==0,"clock wrap");
        }
        ok(peak<.16&&changes==6&&rests==6,"step="+peak+" changes="+changes+" stops="+rests);
        for(int start:new int[]{0,122,PackRoad.back()-38,PackRoad.start(),PackRoad.period()-29}){
            var c=new PackRoad.Clock();c.phase=start;
            for(long elapsed:new long[]{101,455,24_000,1_000_000,Integer.MAX_VALUE,Long.MAX_VALUE}){
                c.phase=start;c.dormant(elapsed);
                ok(c.phase==PackRoad.cycle(start+elapsed%PackRoad.period()),"offscreen time");
            }
            var broken=c.write(42);broken.putInt("phase",PackRoad.period());
            ok(PackRoad.Clock.read(broken)==null,"phase accepted");
            broken=c.write(12);broken.putByteArray("trace",new byte[]{60});
            ok(PackRoad.Clock.read(broken)==null,"bad footprints");
        }
        ok(PackRoad.Clock.read(new CompoundTag())==null,"bad clock");
        System.out.println("PACK_OK cycle="+PackRoad.period()+" samples="+samples+" restores="+checks+
                " rests="+rests+" gap="+clearance+" peak="+peak+" changes="+changes);
    }
}
