package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.PackHalt.*;
import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

/** Run both directions at 20 Hz with real pack clock positions, then
 * reopen the saved clock and the weather branch after every footstep. */
public final class PackHaltCheck {
    private static int restores,steps,stops;
    private static double peak,gap=100;
    private static void check(boolean test,String reason){if(!test)throw new AssertionError(reason);}
    private static void clear(PackRoad.Mark p,double half){
        for(int x:new int[]{130,138})for(int z:new int[]{-8,-3}){
            double reach=max(abs(x+.5-p.x()),abs(z+.5-p.z()));
            check(reach>.5+half,"stall post "+p);
        }
        for(int x=131;x<=137;x++)
            check(max(abs(x+.5-p.x()),abs(-7.5-p.z()))>.5+half,"back rail");
        check(max(abs(132.5-p.x()),abs(-2.5-p.z()))>.5+half,"hitching post");
    }
    private static int run(boolean east,int sky){
        var clock=new PackRoad.Clock();
        clock.phase=east?PackRoad.REST:PackRoad.back()+PackRoad.REST;
        do{clock.advance(0);}while((clock.now().guide().x()-X)*(east?1:-1)<-18);
        var weather=new PackHalt();
        int entrances=0,hold=0,knots=0,eaten=0;
        var last=clock.now();
        for(int t=0;t<1120;t++){
            var raw=clock.now();
            if(entry(raw)&&!weather.active()&&sky!=0){weather.enter();entrances++;}
            boolean stay=weather.pause(raw,sky!=1||hold<50,sky==3);
            if(stay){
                hold++;
                if(weather.working())knots++;
                if(weather.eating())eaten++;
            }else clock.advance(0);
            var next=weather.feet(clock.now());
            var g=next.guide();var m=next.mule();
            peak=max(peak,max(last.guide().distance(g),last.mule().distance(m)));
            gap=min(gap,max(abs(g.x()-m.x()),abs(g.z()-m.z())));
            clear(g,.31);clear(m,.72);
            check(gap>1.06&&peak<.153&&g.distance(m)<3.65,"lead or footing error");
            if(weather.working())check(g.distance(m)<1.37&&abs(m.z()-Z)<.01,"distant gesture");
            if(stay)check(last.mule().distance(m)<.001,"moving horse");
            check(next.grain()==east,"unexpected cargo change");
            CompoundTag stamp=clock.write(t);weather.write(stamp);
            var restored=PackRoad.Clock.read(stamp);var other=new PackHalt();
            check(restored!=null&&other.restore(stamp,restored)&&other.feet(restored.now()).equals(next)&&
                    weather.stopped()==other.stopped()&&weather.age()==other.age(),"restart");
            clock=restored;weather=other;restores++;
            steps++;last=next;
            if((m.x()-X)*(east?1:-1)>16)break;
        }
        check(!weather.active()&&entrances==(sky==0?0:1),"route repeated");
        if(sky==0)check(hold==0&&knots==0,"dry bay");
        else{check(knots>70&&eaten>=70,"short rest");stops++;}
        return hold;
    }
    private static void wages(boolean east){
        var x=east?9900:17100;
        var dir=east?1:-1;
        var id=new UUID(11,57);long leg=east?1:2;
        var work=new PackWork();
        check(work.choose(id,work.offer(id,leg,x,true),x,0,()->{}),"job refused");
        long time=0;
        for(int i=1;i<=122;i++){
            int u=x+dir*28*i;
            work.observe(time+=4,leg,true,u,u,28,true,false);
        }
        var r=new CompoundTag();work.write(r);
        for(int i=0;i<=90;i++)
            work.observe(time+=4,leg,true,x+dir*(3200-2*i),x+dir*(3400+i%13*35),145,true,true);
        var v=new CompoundTag();work.write(v);
        check(work.left()==48&&r.getCompound(PackWork.KEY).getInt("walked")==v.getCompound(PackWork.KEY).getInt("walked"),
                "extra credit in shelter");
        work=PackWork.read(v);
        for(int i=123;i<=258;i++){
            int u=x+dir*28*i;
            work.observe(time+=4,leg,true,u,u,40,true,false);
            check(work.owes(id)==(i==258),"premature wage");
        }
    }
    public static void main(String[] args){
        for(boolean east:new boolean[]{true,false}){
            check(run(east,0)==0,"dry");
            int clear=run(east,1),steady=run(east,2),storm=run(east,3);
            check(clear<steady&&steady<storm&&storm<=LAST,"no weather response");
            wages(east);
        }
        check(occupied(134.3,-5.9,.3)&&occupied(135,-4,.3)&&!occupied(133,.5,.3),"blocked bay");
        var tag=new CompoundTag();var clock=new PackRoad.Clock();new PackHalt().write(tag);
        check(new PackHalt().restore(tag,clock),"legacy");
        var active=new PackHalt();active.enter();active.write(tag);
        check(!new PackHalt().restore(tag,clock),"remote branch injected");
        active.forget();check(!active.active(),"not retired");
        System.out.println("PACK_HALT_OK stops="+stops+" steps="+steps+" reloads="+restores+" peak="+peak+
                " gap="+gap+" paid=2 directions=2");
    }
}
