package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.WestArrows.*;
import static cn.crownatlas.WestCampaign.Phase;

/** Exercise real campaign outcomes and campaign purses. Only the player's
 * 36 ordinary inventory slots are represented here by integer stack sizes. */
public final class WestArrowsCheck {
    private static final UUID FIELD=new UUID(144,1),HERO=new UUID(144,2),GUEST=new UUID(144,3);
    private static int checks,rounds,bad;
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError("west arrows "+label);
        checks++;
    }
    private static final class Pack implements Stock {
        final int[] items=new int[36];
        int taken;
        Pack(){items[1]=5;items[35]=10;}
        public int arrows(int i){return items[i];}
        public void remove(int i,int n){
            if(n<=0||items[i]<n)throw new AssertionError("bad stack removal");
            taken+=n;items[i]-=n;
        }
    }
    private static CompoundTag disk(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);rounds++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var t=b.save(new CompoundTag());var read=VoyageBook.read(disk(t));
        check(!read.locked()&&!read.isDirty()&&read.save(new CompoundTag()).equals(t),"reload purse");
        return read;
    }
    private static void damage(VoyageBook b,Consumer<CompoundTag> change)throws IOException{
        var t=b.save(new CompoundTag());change.accept(t);t=disk(t);
        var read=VoyageBook.read(t);
        check(read.locked()&&!read.account(HERO)&&read.save(new CompoundTag()).equals(t),"quarantine "+bad);
        bad++;
    }
    private static WestCampaign camp(UUID world,long start,int side)throws IOException{
        var c=new WestCampaign(world);var f=new SandFront();
        var cash=new VoyageBook();var quiver=new Pack();
        check(f.step(start,true,0),"muster");
        long war=start+SandFront.MUSTER;
        c.step(war-WestClash.MUSTER,f);
        check(c.phase()==Phase.MARCH&&c.plan()==WestRoute.Plan.BATTLE&&
                quote(cash,c,HERO,1,55,war-1,quiver)==null,"march");
        c.step(war,f);var w=c.fight();
        check(c.phase()==Phase.WAR&&quote(cash,c,HERO,1,55,war,quiver)==null,"war");
        // Both sides have survivors and the winning officer is dead.
        if(side!=0){
            check(w.updated(0,0,0,null,null)&&w.updated(3,0,0,null,null)&&
                    w.updated(side==1?4:2,0,0,null,null),"casualties");
        }
        w.advance(war+WestClash.LIMIT-1,true,false);
        c.step(war+WestClash.LIMIT,f);
        var saved=c.save(new CompoundTag());
        c=WestCampaign.read(disk(saved));
        check(!c.locked()&&c.phase()==Phase.REST&&c.fight().winner()==side&&
                c.fight().alive(1)>0&&c.fight().alive(2)>0,"victory "+side);
        return c;
    }
    private static void eligibility()throws IOException{
        var b=new VoyageBook();var p=new Pack();
        var c=new WestCampaign(FIELD);var f=new SandFront();
        c.step(WestCampaign.FIRST,f);
        long t=WestCampaign.FIRST+WestRoute.duration(c.plan())+80;c.step(t,f);
        check(c.phase()==Phase.REST&&c.fight()==null&&quote(b,c,HERO,1,55,t,p)==null,"passing army");
        c=camp(FIELD,16000,0);t=c.fight().ended();
        check(quote(b,c,HERO,1,55,t,p)==null,"draw");
        var truce=c.save(new CompoundTag());var w=new WestClash(c.batch(),c.started());
        w.advance(w.opened()+50,true,true);truce.put("clash",w.save());
        c=WestCampaign.read(disk(truce));
        check(!c.locked()&&c.fight().pact()&&quote(b,c,HERO,1,55,w.ended(),p)==null,"treaty");
        c=camp(FIELD,16000,1);t=c.fight().ended();
        for(int i:new int[]{-1,0,3,4,5,24})check(quote(b,c,HERO,i,55,t,p)==null,"wrong soldier "+i);
        check(quote(b,c,HERO,1,55,t-1,p)==null&&quote(b,c,HERO,1,55,t+WestCampaign.CAMP,p)==null,"camp dates");
        long late=t+WestCampaign.CAMP-7;
        var offer=quote(b,c,HERO,1,55,late,p);
        check(offer!=null&&!sell(b,c,HERO,1,55,late+8,p,offer),"army has left");
        b.credit(HERO,Long.MAX_VALUE-b.coins(HERO));
        check(quote(b,c,HERO,1,55,t,p)==null&&p.taken==0,"purse full");
    }
    private static void delivery()throws IOException{
        var b=new VoyageBook();b.credit(HERO,-1);
        var initial=b.save(new CompoundTag());
        check(!initial.contains("westArrows")&&!initial.contains("beforeWestArrows")&&
                initial.getInt("version")<24,"legacy purse");
        var c=camp(FIELD,16000,1);long t=c.fight().ended();
        var p=new Pack();p.items[35]=6;p.items[7]=65;
        var empty=quote(b,c,HERO,1,55,t,p);
        check(empty.lots().isEmpty()&&!sell(b,c,HERO,1,55,t+8,p,empty),"short");
        p.items[35]=10;p.items[7]=0;
        var offer=quote(b,c,HERO,1,55,t,p);
        check(offer.lots().size()==2&&!sell(b,c,HERO,1,55,t+8,p,null),"no unsolicited sale");
        check(!sell(b,c,HERO,1,55,t+7,p,offer)&&!sell(b,c,HERO,1,55,t+201,p,offer),"timing");
        check(!sell(b,c,HERO,2,55,t+8,p,offer)&&!sell(b,c,HERO,1,56,t+8,p,offer),"different soldier or respawn");
        check(!sell(b,c,GUEST,1,55,t+8,p,offer),"different player");
        p.items[35]--;
        check(!sell(b,c,HERO,1,55,t+8,p,offer),"changed stack");
        p.items[35]++;p.items[1]=0;p.items[2]=5;
        check(!sell(b,c,HERO,1,55,t+8,p,offer),"moved stack");
        p.items[2]=0;p.items[1]=5;
        b.credit(HERO,1);check(!sell(b,c,HERO,1,55,t+8,p,offer),"wallet changed");
        b.credit(HERO,-1);
        check(p.taken==0&&initial.equals(b.save(new CompoundTag())),"no fees or writes");
        b=reload(b);offer=quote(b,c,HERO,1,55,t,p);
        check(sell(b,c,HERO,1,55,t+8,p,offer)&&b.isDirty()&&b.coins(HERO)==9&&
                p.taken==12&&p.items[1]==0&&p.items[35]==3&&sold(b,c),"split stacks 5 + 7");
        p.items[1]=64;
        check(!sell(b,c,HERO,1,55,t+20,p,offer)&&quote(b,c,GUEST,2,66,t+20,p)==null,"one per batch");
        b=reload(b);c=WestCampaign.read(disk(c.save(new CompoundTag())));
        check(sold(b,c)&&b.coins(HERO)==9&&quote(b,c,HERO,2,66,t+30,p)==null&&p.taken==12,"same battle on return");
        var foreign=camp(GUEST,32000,1);
        check(quote(b,foreign,HERO,1,55,foreign.fight().ended(),p)==null,"wrong world");
        var next=camp(FIELD,32000,2);long at=next.fight().ended();
        check(!sold(b,next)&&!sell(b,next,HERO,5,66,at+8,p,offer),"new battle needs new quote");
        check(sell(b,next,HERO,5,66,at+200,p,quote(b,next,HERO,5,66,at,p))&&
                b.coins(HERO)==13&&p.items[1]==52&&p.taken==24,"second army and one stack");
        b=reload(b);
        check(sold(b,next)&&quote(b,c,HERO,1,55,t+22,p)==null,"no old field rollback");
        damage(b,x->x.remove("westArrows"));
        damage(b,x->x.putInt("beforeWestArrows",24));
        damage(b,x->x.putInt("version",22));
        damage(b,x->x.getCompound("westArrows").putUUID("owner",GUEST));
        damage(b,x->x.getCompound("westArrows").putUUID("field",GUEST));
        damage(b,x->x.getCompound("westArrows").putUUID("batch",FIELD));
        damage(b,x->x.getCompound("westArrows").putLong("paid",at+WestCampaign.CAMP));
        damage(b,x->x.getCompound("westArrows").putInt("side",1));
        damage(b,x->x.getCompound("westArrows").putByte("index",(byte)5));
    }
    private static void nested()throws IOException{
        var b=new VoyageBook();var f=new SandFront();
        long end=100+SandFront.MUSTER+SandFront.BATTLE;
        check(f.step(100,true,0)&&f.step(end,true,1)&&
                b.fleece.pay(b,f,HERO,end,b.fleece.quote(b,f,HERO,end)),"wool");
        b=reload(b);
        check(b.save(new CompoundTag()).getInt("version")==22,"original v22");
        var c=camp(FIELD,16000,1);long t=c.fight().ended();var p=new Pack();
        check(sell(b,c,HERO,2,100,t+8,p,quote(b,c,HERO,2,100,t,p)),"sell to archer");
        b=reload(b);var data=b.save(new CompoundTag());
        check(data.getInt("version")==24&&data.getInt("beforeWestArrows")==22&&
                b.fleece.filled(f)&&sold(b,c)&&b.coins(HERO)==6+FleeceOrder.PRICE+4,"both receipts");
    }
    public static void main(String[] args)throws IOException{
        eligibility();delivery();nested();
        System.out.println("WEST_ARROWS_OK checks="+checks+" reloads="+rounds+" damaged="+bad);
    }
}
