package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.BendJourney.*;
import static cn.crownatlas.BendJourney.Result.*;
import static cn.crownatlas.BendPannier.*;
import static cn.crownatlas.BendPannier.Answer.*;

/** The real barter planner and character receipt without bootstrapping a world. */
public final class BendPannierCheck {
    private static final UUID WORLD=new UUID(235,1),WHO=new UUID(235,2);
    private static final Vec3 STOP=BendRoad.point(1853,5.5);
    private static final int ASK_AT=4890;
    private static int checks;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError("pannier "+checks+" "+why);
        checks++;
    }
    private static CompoundTag disk(CompoundTag src)throws IOException{
        var buf=new ByteArrayOutputStream();
        NbtIo.writeCompressed(src,buf);
        return NbtIo.readCompressed(new ByteArrayInputStream(buf.toByteArray()));
    }
    private static BendJourney outcome(int start,Result result){
        var run=new BendJourney(WORLD);run.away(start);
        if(result==SAFE){
            check(run.warn(start+DEPART),"order");
            run.nearby(start+CLEAR,false,true);
        }else{
            run.nearby(start+CONTACT,true,false);
            if(result==HOLD)run.nearby(start+LIMIT,false,false);
            if(result==LOSS||result==WIN){
                int i=result==LOSS?0:3;
                run.hit(i,0,start+CONTACT+20);
                run.hit(i+1,0,start+CONTACT+40);
            }
        }
        check(run.result()==result,"outcome "+result);
        return BendJourney.read(run.save(new CompoundTag()));
    }
    private static Slot arrows(int n){return new Slot(Kind.ARROW,n);}
    private static Slot food(int n){return new Slot(Kind.BREAD,n);}
    private static ArrayList<Slot> bag(){
        var inv=new ArrayList<>(Collections.nCopies(36,EMPTY));
        inv.set(0,arrows(12));return inv;
    }
    private static Exchange use(BendPannier store,BendJourney run,CompoundTag root,List<Slot> inv,
                                long when,boolean confirm){
        return store.deal(run,STOP,12,when,WHO,root,confirm,inv,1200);
    }
    private static void outcomes()throws IOException{
        for(var result:Result.values()){
            var run=outcome(0,result);var store=new BendPannier();
            var b=new CompoundTag();
            var other=new CompoundTag();other.putInt("unrelated",19);b.put(Player.PERSISTED_NBT_TAG,other);
            var before=b.copy();var saved=run.save(new CompoundTag());
            boolean delivered=result==SAFE||result==WIN;
            check(arrived(run,ASK_AT,STOP)==delivered,"physical delivery "+result);
            check(!arrived(run,ASK_AT,BendRoad.point(1844,5.5))&&!arrived(run,ASK_AT,STOP.add(0,3,0))&&
                    !arrived(run,PERIOD,STOP)&&!arrived(run,CONTACT-1,STOP),"distant, stale or early");
            check(use(store,run,b,bag(),ASK_AT,false).answer()==(delivered?ASK:CLOSED)&&before.equals(b),
                    "preview "+result);
            var out=use(store,run,b,bag(),ASK_AT+8,true);
            if(!delivered){
                check(out.answer()==CLOSED&&out.after().isEmpty()&&before.equals(b),"unavailable");
                continue;
            }
            check(out.answer()==PAID&&out.after().get(0).equals(arrows(8))&&out.after().get(1).equals(food(2))&&
                    b.getCompound(Player.PERSISTED_NBT_TAG).getInt("unrelated")==19,"correct exchange");
            check(saved.equals(run.save(new CompoundTag())),"must not mutate combat");
            for(boolean confirm:new boolean[]{true,false}){
                var old=disk(b);var reload=BendJourney.read(disk(saved));
                check(sold(old,WHO,reload)&&use(new BendPannier(),reload,old,bag(),ASK_AT+30,confirm).answer()==DONE&&
                        b.equals(old),"no duplicate after restart");
            }
            var current=outcome(PERIOD,SAFE);
            check(use(store,current,b,bag(),PERIOD+ASK_AT,false).answer()==ASK&&
                    use(store,current,b,bag(),PERIOD+ASK_AT+200,true).answer()==PAID&&sold(b,WHO,current),"new shipment");
            check(use(store,run,b,bag(),ASK_AT,false).answer()==CLOSED,"no stale dispatch");
            var corrupt=b.copy();corrupt.putString(Player.PERSISTED_NBT_TAG,"bad");var copy=corrupt.copy();
            check(use(store,current,corrupt,bag(),PERIOD+ASK_AT,false).answer()==CLOSED&&copy.equals(corrupt),
                    "malformed character, untouched");
        }
    }
    private static void consistency(){
        var run=outcome(0,SAFE);
        for(int i=0;i<8;i++){
            var shop=new BendPannier();var b=new CompoundTag();var a=bag();
            check(use(shop,run,b,a,ASK_AT,false).answer()==ASK,"valid opening");
            if(i==0)a.set(0,OTHER);
            if(i==1)a.set(0,arrows(13));
            if(i==2)shop=new BendPannier(); // same UUID, rematerialised entity
            var e=shop.deal(run,STOP,i==3?13:i==4?-1:12,ASK_AT+(i==5?7:i==6?201:8),
                    WHO,b,true,a,i==7?35001:1200);
            check(e.answer()==(i==4?CLOSED:i==7?FULL:AGAIN)&&b.isEmpty()&&e.after().isEmpty(),"stale "+i);
            check(use(shop,run,b,bag(),ASK_AT+210,true).answer()==AGAIN,"expired quote cannot be replayed");
        }
        var shelf=new BendPannier();var t=new CompoundTag();
        var packed=new ArrayList<>(Collections.nCopies(36,OTHER));packed.set(3,arrows(5));
        check(use(shelf,run,t,packed,ASK_AT,false).answer()==FULL&&t.isEmpty(),"no slot");
        packed.set(3,arrows(4));
        check(use(shelf,run,t,packed,ASK_AT,false).answer()==ASK&&
                use(shelf,run,t,packed,ASK_AT+20,true).after().get(3).equals(food(2)),"reuse freed slot");
        t=new CompoundTag();packed.set(3,arrows(5));packed.set(8,food(63));packed.set(9,food(63));
        check(shelf.deal(run,STOP,12,ASK_AT,WHO,t,false,packed,35000).answer()==ASK,"exact final limit");
        var out=shelf.deal(run,STOP,12,ASK_AT+8,WHO,t,true,packed,35000);
        check(out.answer()==PAID&&out.after().get(8).equals(food(64))&&out.after().get(9).equals(food(64))&&
                out.after().get(3).equals(arrows(1))&&out.after().get(4).equals(OTHER),"two partial stacks");
    }
    private static int count(List<Slot> bag,Kind kind){
        return bag.stream().filter(s->s.kind()==kind).mapToInt(Slot::count).sum();
    }
    private static void conservation(){
        var run=outcome(0,WIN);
        for(int a=0;a<=64;a++)for(int b=0;b<=8;b++)for(int bread:new int[]{1,62,63,64}){
            var store=new BendPannier();var t=new CompoundTag();var slots=bag();
            slots.set(0,a==0?OTHER:arrows(a));slots.set(1,b==0?OTHER:arrows(b));slots.set(2,food(bread));
            slots.set(3,OTHER);
            var before=List.copyOf(slots);
            var reply=use(store,run,t,slots,ASK_AT,false);
            check(t.isEmpty()&&reply.answer()==(a+b>=4?ASK:SHORT),"quote");
            if(a+b<4)continue;
            var sale=use(store,run,t,slots,ASK_AT+12,true);
            check(sale.answer()==PAID&&count(sale.after(),Kind.BREAD)==bread+2&&
                    count(sale.after(),Kind.ARROW)==a+b-4&&sale.after().get(3)==OTHER&&slots.equals(before),
                    "ordinary arrow and bread conservation");
        }
    }
    private static void stationary()throws IOException{
        // Exact stopped position from a saved second-shift journey.
        Vec3 saved=new Vec3(11117.804,106.313,8111.173);
        check(BendRoad.atStop(PACK,saved),"measured hoof");
        for(var result:List.of(SAFE,WIN,LOSS,HOLD)){
            var run=outcome(6000,result);
            long time=10890;
            check(!run.returning(PACK,time),"no imaginary arrival");
            run.record(PACK,saved,null,time);
            run=BendJourney.read(disk(run.save(new CompoundTag())));
            for(int delay:new int[]{41,79,225,850}){
                long now=time+delay;
                boolean stopped=result==SAFE||result==WIN;
                check(!run.recent(PACK,now)&&run.returning(PACK,now)==stopped,"return "+result+" / "+delay);
                if(stopped)check(run.placement(PACK,now).equals(saved),"preserve actual feet");
            }
            check(!run.returning(PACK,12000),"no carryover");
            run.record(PACK,BendRoad.point(1846,5.5),null,time+1);
            check(!run.returning(PACK,time+46),"still on road");
        }
    }
    public static void main(String[] args)throws Exception{
        outcomes();consistency();conservation();stationary();
        System.out.println("BEND_PANNIER_OK cases="+checks+" deliveryRules=true reloaded=true minted=0");
    }
}
