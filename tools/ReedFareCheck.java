package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** Price the actual surveyed roads against the same enlistment, victory,
 * promotion and retirement transitions that the gate desk commits. */
public final class ReedFareCheck {
    private static final UUID ME=new UUID(56,1),OTHER=new UUID(56,2);
    private static final long WAR=100+ReedFront.MUSTER,END=WAR+ReedFront.BATTLE,NEXT=END+ReedFront.REST;
    private static int checks;

    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static Waystation.Offer ticket(ReedFront f,int from,int to,long now){
        int price=Waystation.quote(from,to,f,ME,now);
        return new Waystation.Offer(1,1,OTHER,1,from,to,1,price,false,false);
    }
    private static void crossing(ReedFront f,long now,int price){
        for(int from:new int[]{3,158}){
            var offer=ticket(f,from,from==3?158:3,now);
            check(offer.fare()==price&&offer.gateFare()==(price==1)&&offer.matchesFare(price),"wrong crossing "+offer);
            check(!offer.matchesFare(3-price)&&!offer.matchesFare(0),"changed or unavailable fare");
        }
    }
    private static void service(int side){
        var f=new ReedFront();
        int enemy=side==1?3:0;
        check(f.step(100,true,0)&&f.enlist(ME,side)&&f.join(ME,side),"enlist and volunteer");
        check(f.step(WAR,true,0)&&f.witness(ME,f.batch(),enemy,20,19)&&f.wound(f.batch(),enemy,19),"real contact");
        check(f.step(END,true,side)&&f.phase()==Phase.TRUCE&&f.owner()==side,"won the gate");
        crossing(f,END,2); // Earning a promotion is not accepting it.
        var full=ticket(f,3,158,END);
        check(f.promote(ME,side),"confirmed promotion");
        f=ReedFront.read(f.save(new CompoundTag()));
        check(!f.locked(),"promotion persisted");
        crossing(f,END+1,1);
        var paid=ticket(f,3,158,END+1);
        check(!full.matchesFare(paid.fare())&&paid.cash()>=paid.fare(),"new price needs a fresh offer");
        check(Waystation.quote(3,158,f,OTHER,END+1)==2,"other traveller");
        for(var route:CoachMotion.services()){
            int a=route.from(),b=route.to();
            boolean gate=a==3&&b==158||a==158&&b==3;
            int expected=gate?1:Waystation.fare(a,b);
            var ticket=ticket(f,a,b,END+1);
            check(ticket.fare()==expected&&ticket.gateFare()==gate,"unexpected transfer or discount "+route);
        }
        var maps=ticket(f,3,-1,END+1);
        check(!maps.matchesFare(0)&&!maps.gateFare()&&maps.fare()==0&&
                Waystation.quote(0,158,f,ME,END+1)==0,"no ticket at cartographer or invented route");
        check(!f.isDirty(),"quoting must not mutate service");
        var retired=ReedFront.read(f.save(new CompoundTag()));
        check(retired.retire(ME,side)&&!paid.matchesFare(Waystation.quote(3,158,retired,ME,END+2)),"retired at desk");
        crossing(retired,END+2,2);
        crossing(f,NEXT-1,1);
        crossing(f,NEXT,2); // The truce expired just before the level's END update.
        check(f.step(NEXT,true,0)&&f.phase()==Phase.STANDOFF,"next muster");
        crossing(f,NEXT,2);
        check(f.step(NEXT+ReedFront.MUSTER,true,0)&&f.phase()==Phase.WAR,"next battle");
        crossing(f,NEXT+ReedFront.MUSTER,2);
        long change=NEXT+ReedFront.MUSTER+ReedFront.BATTLE;
        check(f.step(change,true,3-side)&&f.phase()==Phase.TRUCE&&f.owner()!=side,"new owner");
        crossing(f,change,2);
        check(paid.fare()==1&&full.fare()==2&&!paid.matchesFare(ticket(f,3,158,change).fare()),
                "old quotes must not change with control");
    }
    public static void main(String[] args){
        check(Waystation.fare(3,158)==2&&Waystation.fare(158,3)==2&&Waystation.fare(0,3)==1,"public prices");
        crossing(null,0,2);
        crossing(new ReedFront(),0,2);
        crossing(ReedFront.read(new CompoundTag()),0,2);
        service(1);service(2);
        System.out.printf("REED_FARE_OK checks=%d%n",checks);
    }
}
