package cn.crownatlas;

import java.util.UUID;
import static cn.crownatlas.WingBowman.*;
import static java.lang.Math.*;

/** Real wing frames and deck-foot packing. No simulated damage or arrows. */
public final class WingBowmanCheck {
    private static int checks,frames;
    private static void require(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static void bad(Runnable action){
        try{action.run();throw new AssertionError("invalid station accepted");}
        catch(IllegalArgumentException ok){checks++;}
    }
    private static void timing(){
        var idle=arms(action(0),40);
        require(idle.raised()==0&&idle.pulled()==0&&idle.release()==0,"idle");
        var previous=idle;
        for(int i=0;i<=36*4;i++){
            float t=i*.25f;
            var a=arms(action(1),t);
            require(a.raised()>=previous.raised()&&a.pulled()>=previous.pulled()&&a.release()==0,"false loose");
            require(t>=LIFT||a.pulled()==0,"pulled below the shoulder");
            require(t<28||a.raised()==1&&a.pulled()==1,"not holding");
            require(arms(action(3),t).release()==0&&arms(action(3),t).pulled()==0,"interrupted release");
            previous=a;
        }
        require(arms(action(2),0).equals(previous),"discontinuous bow");
        for(int i=1;i<=40;i++){
            var pose=arms(action(2),i*.25f);
            require(pose.raised()<=previous.raised()&&pose.pulled()<=previous.pulled(),"second draw");
            require(i>8?pose.release()<=previous.release():pose.release()>=previous.release(),"extra snap");
            previous=pose;
        }
        require(previous.equals(idle),"did not lower bow");
        bad(()->action(-1));bad(()->action(4));
    }
    private static void route(int lane){
        int side=DeckArrow.side(lane);
        var other=DeckArrow.local(lane);
        var foot=new DeckFoot();
        int actor=100+lane,steps=0;
        for(int t=CapeConvoy.FORM;t<CapeConvoy.BREAK;t++){
            var main=CapeConvoy.at(t).frame();
            var f=CapeConvoy.wing(t,lane).frame();
            var tip=point(f,LakeCourse.DECK_Y,side);
            double delta=tip.y-LakeCourse.DECK_Y;
            require(delta>=1.4&&delta<=1.65&&delta>1.065,"low bow");
            require(abs(f.u(tip.x,tip.z)-side*3.72)<1.e-8&&abs(f.v(tip.x,tip.z)-3.1)<1.e-8,"wrong muzzle");
            require(abs(main.v(tip.x,tip.z)-3.1)<1.e-6&&abs(main.u(tip.x,tip.z)+side*16.28)<1.e-6,
                    "not abreast of cargo");
            boolean retiring=t>=CapeConvoy.BREAK-48;
            int next=step(steps,retiring,true);
            require(step(steps,retiring,false)==steps,"anchor moved a foot");
            double a=u(side,next),b=v(next);
            require(hypot(a-u(side,steps),b-v(steps))<.1,"step warp");
            require(f.covers(f.wx(a,b),f.wz(a,b),-.35)&&abs(a)+.35<4.1&&abs(a)>.75,
                    "on hull edge, stays or mast");
            require(b-.35>other.maxZ&&V-.25>other.maxZ,"crossed target");
            long sample=DeckFoot.pack(actor,a,b);
            foot.follow(sample);
            require(DeckFoot.vessel(sample)==actor&&abs(foot.u()-a)<=1./4096&&
                    abs(foot.v()-b)<=1./4096,"foot lag");
            steps=next;
            frames++;
        }
        require(steps==STEPS&&abs(u(side,steps))<=1.71,"did not retire");
        for(int i=0;i<STEPS;i++)steps=step(steps,false,true);
        require(steps==0&&step(steps,false,true)==0,"failed to return");
    }
    public static void main(String... args){
        var holder=new WingBowman();
        holder.clear();holder.clear();
        require(holder.muzzle()==null,"ghost bow");
        var hull=new UUID(42,68);
        require(is(id(hull,1))&&!id(hull,2).equals(id(hull,1))&&id(hull,1).length()<=96,"unstable stations");
        require(!is("deck/raid/1")&&!is("deck/escort/2")&&!is("deck/guest/6/7"),"old crew");
        bad(()->id(hull,0));bad(()->id(null,1));bad(()->id(hull,3));
        timing();route(1);route(2);
        System.out.println("WING_BOWMAN_OK frames="+frames+" checks="+checks+" draw=36 loose=10 retreat="+STEPS);
    }
}
