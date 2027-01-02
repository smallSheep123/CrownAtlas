package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.BendJourney.*;
import static cn.crownatlas.Waystation.msg;

/** One small barter at the far end of the bend. Only a private single-player
 * dispatch can stop here. Goods and the last receipt live in the same player
 * file; there is no paying account, duplicated pack inventory or remote order. */
final class BendPannier {
    static final int ARROWS=4,LOAVES=2;
    private static final String TAG="crownatlas:bendBread",PERSIST=Player.PERSISTED_NBT_TAG;
    private static final String TEXT="bend.pack.";
    private boolean announced;
    private long next;
    private Quote offered;

    static boolean arrived(BendJourney run,long now,Vec3 where){
        if(run.locked()||run.ended()<0||now<run.ended()||now-run.start()>=PERIOD||
                run.alive(false)==0||run.result()!=Result.WIN&&run.result()!=Result.SAFE)return false;
        // Match the last loaded hoof, not merely the fight result. Half slabs
        // and a crowded approach allow a small offset at the stop.
        return BendRoad.atStop(PACK,where);
    }
    private static int guard(ServerPlayer p,RoadMule mule,BendJourney run,long now){
        var l=p.serverLevel();
        if(!RoadCamp.single(l)||!p.isAlive()||p.isSpectator()||p.isCreative()||p.hasDisconnected()||
                !p.getUUID().equals(mule.owner())||mule.level()!=l||!mule.isAlive()||!mule.hasChest()||
                l.getEntity(mule.getUUID())!=mule||run.scene.body(PACK)!=mule||!mule.run().equals(run.batch())||
                !arrived(run,now,mule.position()))return -1;
        for(int i=0;i<PACK;i++){
            if(run.hp(i)>0&&run.scene.body(i) instanceof RoadFighter g&&g.isAlive()&&
                    g.slot()==i&&g.gateSide()==BendScene.GUARD&&mule.owner().equals(g.owner())&&
                    mule.run().equals(g.run())&&l.getEntity(g.getUUID())==g&&
                    g.distanceToSqr(mule)<8*8&&g.hasLineOfSight(mule))return g.getId();
        }
        return -1;
    }

    private static CompoundTag receipt(UUID who,UUID batch,long start){
        var t=new CompoundTag();
        t.putUUID("who",who);t.putUUID("batch",batch);t.putLong("start",start);
        return t;
    }
    static boolean sold(CompoundTag root,UUID who,BendJourney run){
        return run.batch()!=null&&receipt(who,run.batch(),run.start())
                .equals(root.getCompound(PERSIST).get(TAG));
    }
    private static boolean open(CompoundTag root,UUID who,BendJourney run){
        if(root.contains(PERSIST)&&!root.contains(PERSIST,Tag.TAG_COMPOUND))return false;
        var data=root.getCompound(PERSIST);
        if(!data.contains(TAG))return true;
        var t=data.getCompound(TAG);
        if(!t.hasUUID("batch"))return false;
        long at=t.getLong("start");
        UUID batch=t.getUUID("batch");
        return at>=0&&at%PERIOD==0&&at<run.start()&&Freight.carrier(batch)&&!batch.equals(run.batch())&&
                t.equals(receipt(who,batch,at));
    }
    void notice(ServerPlayer p,RoadMule m){
        long now=p.level().getGameTime();
        if(announced||now%10!=0||p.distanceToSqr(m)>18*18||p.isPassenger())return;
        var run=BendJourney.get(p.serverLevel());
        if(guard(p,m,run,now)<0||!open(p.getPersistentData(),p.getUUID(),run)||!p.hasLineOfSight(m))return;
        announced=true;
        p.displayClientMessage(msg(TEXT+"notice"),true);
    }

    // Model only the 36 ordinary slots. All other items, including tagged
    // arrows and named bread, are opaque and must never be rewritten.
    enum Kind { EMPTY,ARROW,BREAD,OTHER }
    record Slot(Kind kind,int count){}
    static final Slot EMPTY=new Slot(Kind.EMPTY,0),OTHER=new Slot(Kind.OTHER,0);
    private static Slot stock(ItemStack item){
        if(item.isEmpty())return EMPTY;
        if(item.hasTag()||item.getCount()>64)return OTHER;
        if(item.is(Items.ARROW))return new Slot(Kind.ARROW,item.getCount());
        if(item.is(Items.BREAD))return new Slot(Kind.BREAD,item.getCount());
        return OTHER;
    }
    private record Quote(UUID who,UUID batch,int guard,long tick,List<Slot> before){}
    enum Answer { CLOSED,DONE,SHORT,FULL,AGAIN,ASK,PAID }
    record Exchange(Answer answer,List<Slot> after){
        Exchange(Answer a){this(a,List.of());}
    }
    Exchange deal(BendJourney run,Vec3 feet,int guard,long now,UUID who,CompoundTag root,
                  boolean confirm,List<Slot> bag,long afterWeight){
        var old=offered;offered=null;
        if(guard<0||!arrived(run,now,feet)||bag.size()!=36||!Freight.carrier(who))
            return new Exchange(Answer.CLOSED);
        if(sold(root,who,run))return new Exchange(Answer.DONE);
        if(!open(root,who,run))return new Exchange(Answer.CLOSED);
        if(confirm&&(old==null||now<old.tick||now-old.tick<8||now-old.tick>200||
                !old.equals(new Quote(who,run.batch(),guard,old.tick,bag))))return new Exchange(Answer.AGAIN);
        var next=new ArrayList<>(bag);
        int need=ARROWS;
        for(int i=0;i<36&&need>0;i++){
            var s=next.get(i);
            if(s.kind!=Kind.ARROW||s.count<=0||s.count>64)continue;
            int take=Math.min(s.count,need);
            need-=take;next.set(i,take==s.count?EMPTY:new Slot(Kind.ARROW,s.count-take));
        }
        if(need!=0)return new Exchange(Answer.SHORT);
        if(afterWeight<0||afterWeight>RoadLoad.LIMIT)return new Exchange(Answer.FULL);
        int left=LOAVES;
        for(int i=0;i<36&&left>0;i++){
            var s=next.get(i);
            if(s.kind!=Kind.BREAD||s.count<=0||s.count>=64)continue;
            int put=Math.min(64-s.count,left);
            left-=put;next.set(i,new Slot(Kind.BREAD,s.count+put));
        }
        if(left>0){
            int slot=next.indexOf(EMPTY);
            if(slot<0)return new Exchange(Answer.FULL);
            next.set(slot,new Slot(Kind.BREAD,left));
        }
        if(!confirm){
            offered=new Quote(who,run.batch(),guard,now,List.copyOf(bag));
            return new Exchange(Answer.ASK);
        }
        var data=root.getCompound(PERSIST);
        data.put(TAG,receipt(who,run.batch(),run.start()));
        root.put(PERSIST,data);
        return new Exchange(Answer.PAID,next);
    }
    void inspect(ServerPlayer p,RoadMule mule){
        var l=p.serverLevel();long now=l.getGameTime();
        if(now<next)return;
        next=now+8;
        var run=BendJourney.get(l);var b=VoyageBook.get(l);
        int id=guard(p,mule,run,now);
        if(id<0||p.distanceToSqr(mule)>4*4||!p.hasLineOfSight(mule)||!mule.hasLineOfSight(p)||
                !GoldArrows.onFoot(p)||ReedGateDesk.occupied(p,b)){
            offered=null;p.sendSystemMessage(msg(TEXT+"closed"));return;
        }
        var pack=p.getInventory();
        var bag=pack.items.stream().map(BendPannier::stock).toList();
        long grams=RoadLoad.read(p,b).grams()+RoadLoadItems.stack(new ItemStack(Items.BREAD,LOAVES))-
                RoadLoadItems.stack(new ItemStack(Items.ARROW,ARROWS));
        var trade=deal(run,mule.position(),id,now,p.getUUID(),p.getPersistentData(),p.isShiftKeyDown(),bag,grams);
        switch(trade.answer){
            case PAID->{
                // All checks have passed. No callbacks, world drops or menu
                // updates between consuming the arrows and packing the bread.
                for(int i=0;i<bag.size();i++){
                    var s=trade.after.get(i);
                    if(s.equals(bag.get(i)))continue;
                    if(s.kind==Kind.ARROW)pack.items.get(i).setCount(s.count);
                    else pack.items.set(i,s.kind==Kind.EMPTY?ItemStack.EMPTY:new ItemStack(Items.BREAD,s.count));
                }
                pack.setChanged();p.inventoryMenu.broadcastChanges();
                p.sendSystemMessage(msg(TEXT+"paid",ARROWS,LOAVES));
            }
            case ASK -> p.sendSystemMessage(msg(TEXT+"ask",ARROWS,LOAVES));
            case SHORT -> p.sendSystemMessage(msg(TEXT+"short",ARROWS));
            case AGAIN -> p.sendSystemMessage(msg("sand.cloth.again"));
            case DONE -> p.sendSystemMessage(msg(TEXT+"done"));
            case FULL -> p.sendSystemMessage(msg(TEXT+"full"));
            case CLOSED -> p.sendSystemMessage(msg(TEXT+"closed"));
        }
    }
}
