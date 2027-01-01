package cn.crownatlas;

import java.io.*;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.WestTransfer.*;
import static cn.crownatlas.SandFront.*;

public final class WestTransferCheck {
    private static final UUID WORLD=new UUID(18,6),HERO=new UUID(2,41),OTHER=new UUID(7,11);
    private static final int START=8050,WAR=START+MUSTER;
    private static int assertions,roundTrips;
    private static void check(boolean ok,String why){
        assertions++;if(!ok)throw new AssertionError("transfer "+assertions+" "+why);
    }
    private static CompoundTag disk(CompoundTag t)throws IOException{
        var bytes=new ByteArrayOutputStream();NbtIo.writeCompressed(t,bytes);
        roundTrips++;return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static SandFront reload(SandFront f)throws IOException{
        var t=f.save(new CompoundTag());var copy=SandFront.read(disk(t));
        check(!copy.locked()&&copy.save(new CompoundTag()).equals(t),"ford read");return copy;
    }
    private static WestCampaign reload(WestCampaign c)throws IOException{
        var t=c.save(new CompoundTag());var copy=WestCampaign.read(disk(t));
        check(!copy.locked()&&copy.save(new CompoundTag()).equals(t),"column read");return copy;
    }
    private static WestCampaign march(SandFront f){
        var c=new WestCampaign(WORLD);
        long at=f.opened();
        c.step(at,f);
        check(c.fight()==null,"premature western action");
        c.step(at+MUSTER-WestClash.MUSTER,f);
        check(paired(f,c),"linked call");return c;
    }
    private static void clocks(){
        // One uninterrupted game, early westbound sightseeing followed by
        // a return to the south flag. No forced battle or edited clock.
        var c=new WestCampaign(WORLD);var f=new SandFront();
        for(int now=0;now<=WAR+10;now++){
            f.campaign(now,now>=START&&now<START+500,false,0);
            c.step(now,f);
            if(now==2400)check(c.plan()==WestRoute.Plan.PASS&&f.batch()==null,"peace crossing");
            if(now==START+350)check(f.join(HERO,2)&&!paired(f,c),"signed before call");
            if(now==START+400)check(paired(f,c)&&c.fight().opened()==WAR,"distinct clocks");
        }
        check(f.sideOf(HERO)==2&&!c.fight().permits(HERO,WAR+10)&&
                request(f,c,HERO,11,61,WAR+10)!=null,"voluntary; real-time arrival");
        var unlinked=new SandFront();unlinked.step(START+1,true,0);unlinked.join(HERO,1);
        check(!paired(unlinked,c)&&request(unlinked,c,HERO,1,61,WAR+10)==null,"foreign call");
    }
    private static void consent(int side)throws IOException{
        var f=new SandFront();f.step(START,true,0);var c=march(f);
        int i=side==1?7:11;var t=START+700;int id=107;
        check(request(f,c,HERO,i,id,t)==null&&f.join(HERO,side),"not for bystanders");
        check(request(f,c,HERO,side==1?5:1,id,t)==null&&request(f,c,HERO,side==1?2:4,id,t)==null&&
                request(f,c,HERO,-1,id,t)==null&&request(f,c,HERO,24,id,t)==null,"opponent, archer or invalid");
        var a=request(f,c,HERO,i,id,t);
        check(a!=null&&f.sideOf(HERO)==side&&c.fight().ally(HERO)==0,"question grants nothing");
        check(!confirm(null,f,c,HERO,i,id,t+10)&&!confirm(a,f,c,HERO,i,id,t+7)&&
                !confirm(a,f,c,HERO,i,id,t+201)&&!confirm(a,f,c,HERO,i,id+1,t+9)&&
                !confirm(a,f,c,HERO,i+6,id,t+9)&&!confirm(a,f,c,OTHER,i,id,t+9),"explicit same man and time");
        check(f.withdraw(HERO)&&!confirm(a,f,c,HERO,i,id,t+9)&&f.pledgedSide(HERO)==side&&
                request(f,c,HERO,i,id,t+9)==null&&!f.join(HERO,3-side),"resigned cannot transfer");
        check(f.join(HERO,side),"original banner can be resumed");
        a=request(f,c,HERO,i,id,t+10);
        check(confirm(a,f,c,HERO,i,id,t+210)&&!confirm(a,f,c,HERO,i,id,t+210),"inclusive expiry and one use");
        f=reload(f);c=reload(c);
        check(f.sideOf(HERO)==0&&f.allegiance(HERO)==-side&&c.fight().ally(HERO)==side&&
                !c.fight().permits(HERO,WAR-1)&&pledge(f,c,HERO)==side,"no double authorisation");
        check(c.fight().withdraw(HERO)&&!c.fight().join(HERO,3-side,WAR-1),"no side switching");
        c=reload(c);
        check(pledge(f,c,HERO)==side&&c.fight().ally(HERO)==0&&pledge(f,c,OTHER)==0,"retired not active");
        f.step(WAR+BATTLE,true,side);f=reload(f);
        check(f.pledgedSide(HERO)==side&&f.allegiance(HERO)==0&&request(f,c,HERO,i,id,WAR+5)==null,"history only");
        f.step(WAR+BATTLE+REST,true,0);
        check(f.pledgedSide(HERO)==0&&pledge(f,c,HERO)==0&&f.join(HERO,3-side),"new war new choice");
    }
    private static void losses(){
        var f=new SandFront();f.step(START,true,0);f.join(HERO,1);var c=march(f);
        f.step(WAR,true,0);c.step(WAR,f);
        var offer=request(f,c,HERO,1,42,WAR);
        check(offer!=null&&c.fight().updated(1,0,0,null,null)&&!confirm(offer,f,c,HERO,1,42,WAR+8)&&
                f.sideOf(HERO)==1&&c.fight().ally(HERO)==0,"casualty voids offer");
        check(request(f,c,HERO,7,50,WAR+9)!=null,"replacement needs new offer");
        c.step(WAR+WestClash.LIMIT,f);
        check(request(f,c,HERO,7,50,WAR+10)==null,"no retroactive transfers");
    }
    private static void wage()throws IOException{
        var f=new SandFront();f.step(START,true,0);f.join(HERO,1);var c=march(f);var b=new VoyageBook();
        long purse=b.coins(HERO);
        f.step(WAR,true,0);c.step(WAR,f);
        check(f.wound(f.batch(),3,14)&&b.wages.witness(b,f,HERO,f.batch(),3,20,14,WAR),"genuine prior strike");
        check(f.wound(f.batch(),1,11)&&f.bandage(f.batch(),HERO,1,WAR+1,11,true),"prior treatment");
        var a=request(f,c,HERO,7,99,WAR+2);
        check(confirm(a,f,c,HERO,7,99,WAR+10),"active transfer");
        var damaged=f.save(new CompoundTag());damaged.putUUID("inWest",OTHER);
        check(SandFront.read(damaged).locked(),"unknown author");
        f=reload(f);c=reload(c);
        check(c.fight().permits(HERO,WAR+11)&&!f.opposing(f.batch(),3,HERO)&&f.sideOf(HERO)==0&&
                f.dressing()!=null&&!f.talkable(HERO,WAR+12)&&f.alive(1)==12&&c.fight().alive(1)==12,
                "one active position; no new soldiers");
        check(b.coins(HERO)==purse&&b.wages.earned(HERO,f.batch(),1)&&!b.wages.earned(HERO,c.batch(),1),
                "no minting or second receipt");
        f.step(WAR+BATTLE,true,1);f=reload(f);
        var quote=b.wages.quote(b,f,HERO,1,f.tick());
        check(quote!=null&&b.wages.collect(b,f,HERO,1,f.tick(),quote)&&
                !b.wages.collect(b,f,HERO,1,f.tick(),quote)&&b.coins(HERO)==purse+SandWages.WIN,"one wage");

        long next=f.tick()+REST,contact=next+MUSTER;
        f.step(next,true,0);c=march(f);
        check(f.join(HERO,1)&&f.reserve.propose(b,HERO,f.batch(),1,next+450,true),"existing veteran order");
        f.step(contact,true,0);c.step(contact,f);
        a=request(f,c,HERO,7,99,contact);
        check(confirm(a,f,c,HERO,7,99,contact+8),"move after the order");
        f=reload(f);
        check(f.reserve.holding(1,contact+9)&&!f.reserve.release(HERO,f.batch(),1,contact+9)&&
                !f.reserve.flank(HERO,f.batch(),1,contact+9)&&!f.reserve.holding(1,contact+SandReserve.AUTO),
                "reserve holds and releases automatically; no remote orders");
    }
    public static void main(String[] args)throws Exception{
        clocks();consent(1);consent(2);losses();wage();
        System.out.println("WestTransferCheck: "+assertions+" rules, "+roundTrips+" compressed reloads");
    }
}
