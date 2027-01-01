package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Bivouac.*;

/** The real camp layout, complete night boundary and interrupted offers. */
public final class BivouacCheck {
    private static int checks;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    public static void main(String... args){
        var camp=Atlas.graph.places.stream().filter(p->p.x()==-116&&p.z()==279).findFirst().orElseThrow();
        var sign=SpurSurvey.of(camp);
        check(camp.turn()==3&&WaysidePlan.kind(camp)==WaysidePlan.Kind.CAMP&&camp.y()+1==Y&&
                Atlas.at(-116,279).y()+1==Y&&Tradition.at(-116,279)==Tradition.RED,"camp changed");
        check(sign.x()==-85&&sign.z()==290&&sign.mark()==SpurSurvey.Mark.CAMP&&camp.footX()==-78&&
                camp.footZ()==285&&Atlas.at(-78,285).road(),"lost route");
        int seed=camp.variant()*147391+17599+58651*12;
        seed=(seed^(seed>>>13))*0x45d9f3b;
        check(((seed^(seed>>>16))&1)==1,"tents reversed");
        int parts=0;
        for(int x=-129;x<=-102;x++)for(int z=261;z<=296;z++)for(int y=Y-1;y<=Y+2;y++){
            var pos=new BlockPos(x,y,z);
            var r=roll(pos);
            boolean expected=y==Y&&(x>=-115&&x<=-112&&(z==268||z==272)||
                    x>=-125&&x<=-122&&(z==286||z==290));
            check(expected==(r!=null),"unexpected mattress "+pos);
            if(r==null)continue;
            parts++;
            var feet=new Vec3(r.x-.5,Y,r.aisle()+.5);
            var first=new Visit(r,pos,feet,135,13000,15,false);
            var held=new Visit(r,pos,feet,156,13021,15,true);
            check(!first.accepts(r,139,13004,feet,15)&&first.accepts(r,140,13005,feet,15),"same tap");
            check(!first.accepts(r,136+EXPIRES,13001+EXPIRES,feet,15),"late tap");
            check(!first.accepts(r,156,13021,feet.add(0,1,0),15),"roof");
            for(var side:Roll.values())check(first.accepts(side,156,13021,feet,15)==(side==r),"wrong roll");
            check(!held.accepts(r,170,13035,feet,15),"double confirmation");
            for(int age=0;age<=WAIT;age++){
                long raw=156+age,clock=13021+age;
                check(held.current(raw,clock,feet,15),"early drop");
                check(!held.current(raw,clock,feet,14),"injury");
                check(!held.current(raw,clock,feet.add(.23,0,0),15),"walked off");
                check(!held.current(raw,clock+1,feet,15),"jumped time");
                check(!held.current(raw,clock-1,feet,15),"paused clock");
            }
            check(!held.current(157+WAIT,13022+WAIT,feet,15),"replayed wait");
        }
        check(parts==16,"expected four bedrolls");
        for(int clock=0;clock<48000;clock++){
            int day=clock%24000;
            int n=skip(375,clock,809);
            check(n==(day>=12500&&day<23000?24000-day:0),"wrong dawn "+clock);
            if(n>0){
                check(skip(375,clock+n,809+n)==0&&HouseholdPlan.daytime(clock+n),"double advance");
                check(TravelTime.effective(375,809+n)==1184+n,"commercial time");
            }
        }
        check(skip(-1,15000,0)==0&&skip(20,15000,-1)==0&&skip(100,-10000,0)==0,"negative clock");
        check(skip(Long.MAX_VALUE-9000,15000,1)==0&&skip(10,15000,Freight.LIMIT-8999)==0,"clock overflow");
        check(skip(0,15000,Freight.LIMIT-9000)==9000,"limit");
        check(mobilised(1,Phase.STANDOFF)&&mobilised(2,Phase.WAR)&&!mobilised(0,Phase.WAR)&&
                !mobilised(1,Phase.TRUCE)&&!mobilised(0,Phase.PEACE),"combat or truce");
        System.out.println("BivouacCheck "+checks+" checks, 4 rolls, 2 days, interrupt + no replay");
    }
}
