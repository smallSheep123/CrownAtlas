package cn.crownatlas;

import java.io.*;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;

public final class WestRelicCheck {
    private static final UUID HERO=new UUID(41,33),STRANGER=new UUID(18,19),WORLD=new UUID(1,43);
    private static final long START=8050,OPEN=START+SandFront.MUSTER,END=OPEN+40;
    private static int checks,disk,damaged;
    private static void check(boolean ok,String msg){
        if(!ok)throw new AssertionError("west relic "+checks+" "+msg);checks++;
    }
    private static CompoundTag arm(){
        var bow=new CompoundTag();bow.putString("id","minecraft:bow");bow.putByte("Count",(byte)1);
        var base=new CompoundTag();base.putInt("Damage",0);bow.put("tag",base);
        return bow;
    }
    private static CompoundTag copy(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(t,out);disk++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static WestCampaign load(WestCampaign c)throws IOException{
        var t=c.save(new CompoundTag());
        var next=WestCampaign.read(copy(t));
        check(!next.locked()&&t.equals(next.save(new CompoundTag())),"round trip");
        return next;
    }
    private static void bad(WestCampaign c,Consumer<CompoundTag> corrupt)throws IOException{
        var t=copy(c.save(new CompoundTag()));corrupt.accept(t.getCompound("clash").getCompound("relic"));
        var rejected=WestCampaign.read(t);
        check(rejected.locked()&&rejected.save(new CompoundTag()).equals(t),"damaged proof "+damaged++);
    }
    private static WestCampaign open(int ally){
        var f=new SandFront();f.step(START,true,0);
        var c=new WestCampaign(WORLD);c.step(START,f);c.step(START+400,f);
        if(ally>0)check(c.fight().join(HERO,ally,START+500),"volunteer");
        c.step(OPEN,f);check(c.phase()==WestCampaign.Phase.WAR,"war");
        return c;
    }
    private static void change(WestClash w,int i,float hp,int n){
        check(w.updated(i,hp,n,null,null),"roster "+i);
    }
    private static void end(WestCampaign c,int winner){
        var w=c.fight();
        for(int i=0;i<24;i++)if(SandFront.side(i)!=winner&&w.hp(i)>0)change(w,i,0,w.spent(i));
        c.step(END,new SandFront());
        check(c.phase()==WestCampaign.Phase.REST&&w.ended()==END&&w.winner()==winner,"settlement");
    }
    private static WestCampaign victory(int side,int arrows)throws IOException{
        int i=side==1?4:2,hit=side==1?5:1;
        var c=open(side);var w=c.fight();
        check(!w.relic.strike(w,HERO,hit,20,20,OPEN)&&!w.relic.strike(w,HERO,hit,20,17,OPEN),
                "blocked or unconfirmed damage");
        change(w,hit,17,0);
        check(!w.relic.strike(w,STRANGER,hit,20,17,OPEN)&&w.relic.strike(w,HERO,hit,20,17,OPEN)&&
                !w.relic.strike(w,HERO,hit,20,17,OPEN+1),"first direct strike");
        var stack=arm();
        for(int x=1;x<=arrows;x++){
            change(w,i,20,x);
            w.relic.fired(w,HERO,i,OPEN+x,stack);
        }
        stack.putString("id","minecraft:stick");
        c=load(c);w=c.fight();check(w.relic.source()<0,"no bow from living man");
        change(w,i,0,arrows);w.relic.fallen(w,HERO,i,OPEN+20);
        c=load(c);w=c.fight();
        check(w.relic.source()==i&&w.relic.remaining(w)==64-arrows&&!w.relic.seal(w,HERO,OPEN+21),
                "bow retained but not awarded");
        end(c,side);
        check(!w.relic.seal(w,HERO,END+1)&&!w.relic.seal(w,STRANGER,END)&&w.relic.seal(w,HERO,END)&&
                !w.relic.seal(w,HERO,END),"survive this victory, once");
        return load(c);
    }
    private static void collect(int side,int arrows)throws IOException{
        int giver=side==1?0:3;
        var c=victory(side,arrows);var r=c.fight().relic;
        var player=new CompoundTag();var stamp=new CompoundTag();stamp.putInt("other",7);
        player.put(Player.PERSISTED_NBT_TAG,stamp);
        var before=copy(player);
        var offer=new WestRelic.Offer(HERO,c.batch(),giver,75,END+10);
        check(r.present(c,HERO,giver,END)&&!r.present(c,HERO,3-giver,END)&&!r.present(c,HERO,giver,END-1)&&
                !r.present(c,HERO,giver,END+WestCampaign.CAMP),"camp window");
        check(!r.take(c,HERO,player,offer,giver,75,END+25,false)&&
                !r.take(c,HERO,player,null,giver,75,END+25,true)&&
                !r.take(c,HERO,player,offer,giver,75,END+17,true)&&
                !r.take(c,HERO,player,offer,giver,75,END+211,true)&&
                !r.take(c,HERO,player,offer,giver+6,75,END+25,true)&&
                !r.take(c,HERO,player,offer,giver,76,END+25,true)&&
                !r.take(c,STRANGER,player,offer,giver,75,END+25,true)&&
                !r.take(c,HERO,player,new WestRelic.Offer(HERO,WORLD,giver,75,END+10),giver,75,END+25,true)&&
                !r.claimed()&&player.equals(before),"stale, forged or full");
        var old=load(c);var badReceipt=copy(before);
        badReceipt.getCompound(Player.PERSISTED_NBT_TAG).putInt(WestRelic.KEY,42);
        check(!r.take(c,HERO,badReceipt,offer,giver,75,END+25,true),"malformed receipt");
        check(r.take(c,HERO,player,offer,giver,75,END+210,true)&&r.claimed()&&
                player.getCompound(Player.PERSISTED_NBT_TAG).getInt("other")==7,"inventory and award");
        c=load(c);r=c.fight().relic;
        check(r.claimed()&&!r.take(c,HERO,copy(player),offer,giver,75,END+210,true)&&
                !r.take(c,HERO,before,offer,giver,75,END+210,true)&&
                !old.fight().relic.take(old,HERO,copy(player),offer,giver,75,END+210,true),"either-file replay");
        bad(c,t->t.putLong("issued",END-1));bad(c,t->t.putLong("issued",END+7));bad(c,t->t.putInt("by",3-giver));
        bad(c,t->t.putInt("from",giver));bad(c,t->t.putInt("hit",giver));
        bad(c,t->t.putFloat("hp",Float.NaN));bad(c,t->t.remove("win"));bad(c,t->t.putLong("lost",OPEN-1));
        bad(c,t->t.getList("shots",Tag.TAG_COMPOUND).getCompound(0).getCompound("bow").putByte("Count",(byte)2));
        bad(c,t->t.getList("shots",Tag.TAG_COMPOUND).getCompound(0).getCompound("bow").putString("id","minecraft:diamond"));
    }
    private static void excluded()throws IOException{
        for(int mode=0;mode<8;mode++){
            var c=open(mode==0?0:1);var w=c.fight();
            change(w,3,14,0);
            if(mode!=1)w.relic.strike(w,HERO,3,20,14,OPEN+1);
            change(w,4,20,1);var bow=arm();
            if(mode==2)bow.getCompound("tag").putString("fake","forged");
            if(mode!=3)w.relic.fired(w,HERO,4,OPEN+2,bow);
            change(w,4,0,1);
            if(mode!=4)w.relic.fallen(w,HERO,4,OPEN+3);
            if(mode==5)check(w.withdraw(HERO),"retired");
            if(mode==6)w.advance(END,false,true);
            else end(c,mode==7?2:1);
            check(!w.relic.seal(w,HERO,END)&&!w.relic.present(c,HERO,0,END),"unearned "+mode);
            if(mode!=6)load(c);
        }
    }
    private static void firstMorning()throws IOException{
        // Two different fights in the same world and the same inventory.
        // Do not manufacture the first receipt from the expected fields.
        var dawn=new SandFront();
        long start=181,open=start+SandFront.MUSTER,finish=open+40;
        dawn.step(start,true,0);
        var c=new WestCampaign(WORLD);
        c.step(start,dawn);c.step(start+400,dawn);
        check(c.early()!=null&&c.fight().join(HERO,1,start+500),"early commission");
        c.step(open,dawn);
        var w=c.fight();
        change(w,5,17,0);check(w.relic.strike(w,HERO,5,20,17,open+1),"early hit");
        change(w,4,20,1);w.relic.fired(w,HERO,4,open+2,arm());
        change(w,4,20,2);w.relic.fired(w,HERO,4,open+3,arm());
        change(w,4,0,2);w.relic.fallen(w,HERO,4,open+20);
        for(int i=0;i<24;i++)if(SandFront.side(i)==2&&w.hp(i)>0)change(w,i,0,w.spent(i));
        c.step(finish,dawn);
        check(w.winner()==1&&w.ended()==finish&&w.relic.seal(w,HERO,finish),"early victory");
        c=load(c);
        var original=load(c);
        var bag=new CompoundTag();
        var ask=new WestRelic.Offer(HERO,c.batch(),0,11,finish+10);
        check(c.fight().relic.take(c,HERO,bag,ask,0,11,finish+20,true),"first morning award");
        bag=copy(bag);
        var token=bag.getCompound(Player.PERSISTED_NBT_TAG).getCompound(WestRelic.KEY);
        check(token.getUUID("ford").equals(dawn.batch())&&token.getUUID("early").equals(dawn.world())&&
                token.getLong("start")==start+400,"origin missing");
        check(!original.fight().relic.take(original,HERO,bag,ask,0,11,finish+20,true),"early replay");
        var later=victory(2,2);
        var next=new WestRelic.Offer(HERO,later.batch(),3,80,END+10);
        for(int i=0;i<5;i++){
            var damaged=copy(bag);
            var tag=damaged.getCompound(Player.PERSISTED_NBT_TAG).getCompound(WestRelic.KEY);
            switch(i){
                case 0->tag.remove("early");
                case 1->tag.putUUID("ford",STRANGER);
                case 2->tag.putUUID("early",STRANGER);
                case 3->{tag.remove("early");tag.remove("ford");}
                default->tag.putInt("early",3);
            }
            var before=damaged.copy();
            check(!later.fight().relic.take(later,HERO,damaged,next,3,80,END+20,true)&&before.equals(damaged),
                    "accepted corrupt early stamp "+i);
        }
        check(later.fight().relic.take(later,HERO,bag,next,3,80,END+20,true),"earlier award blocked next victory");
        var receipt=bag.getCompound(Player.PERSISTED_NBT_TAG).getCompound(WestRelic.KEY);
        check(receipt.size()==4&&receipt.getUUID("batch").equals(later.batch()),"normal receipt grew");
    }
    public static void main(String[] args)throws Exception{
        firstMorning();
        collect(1,1);collect(2,EscortLedger.QUIVER);excluded();
        System.out.println("WEST_RELIC_OK checks="+checks+" compressed="+disk+" rejected="+damaged);
    }
}
