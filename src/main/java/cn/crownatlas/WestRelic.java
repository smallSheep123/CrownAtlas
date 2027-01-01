package cn.crownatlas;

import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static cn.crownatlas.WestCampaign.msg;
import static cn.crownatlas.SandFront.side;

/** A used enemy bow, witnessed in the local fight. Off-screen casualties,
 * old battles and unused quivers cannot create a specimen. All evidence
 * except the single latest inventory receipt retires with the column. */
final class WestRelic {
    static final String KEY="crownatlas:west_relic";
    private record Shot(int index,long at,CompoundTag bow){}
    // At most one enemy archer per file. At the first witnessed death
    // keep only the item released by that particular archer.
    private final Shot[] shots=new Shot[WestCampaign.COUNT/6];
    private int target=-1,source=-1,giver=-1;
    private long struck,lost,issued;
    private float left;
    private boolean survived;
    record Offer(UUID owner,UUID batch,int soldier,int body,long at){}

    int source(){return source;}
    boolean claimed(){return issued>0;}
    int remaining(WestClash w){return RoadSpoils.remaining(EscortLedger.Act.TAKE_BOW)-w.spent(source);}

    private static boolean enemy(WestClash w,UUID who,int i){
        return i>=0&&i<WestCampaign.COUNT&&w.arrived(i)&&w.ally(who)==3-side(i);
    }
    // Called after the normal attack and the corresponding ledger update.
    static void hit(ServerPlayer p,RoadFighter body,float before){
        var c=WestCampaign.get(p.serverLevel());
        var w=c.fight();
        if(w!=null&&c.scene.attended(c.batch())&&c.scene.belongs(body)&&WestMelee.inside(p.position())&&
                w.relic.strike(w,p.getUUID(),body.sandIndex(),before,body.getHealth(),p.level().getGameTime()))
            c.setDirty();
    }
    boolean strike(WestClash w,UUID who,int i,float before,float after,long now){
        if(target>=0||!enemy(w,who,i)||!w.permits(who,now)||
                !(before<=20&&before>after&&after==w.hp(i)))return false;
        target=i;struck=now;left=after;return true;
    }
    void observe(WestClash w,ServerPlayer p,RoadFighter f){
        int i=f.sandIndex();long now=p.level().getGameTime();
        if(source>=0||!enemy(w,p.getUUID(),i)||!w.permits(p.getUUID(),now)||
                !f.getUUID().equals(RoadFighter.id(p.serverLevel(),f.run(),i%6))||!WestMelee.inside(f.position()))return;
        if(w.hp(i)==0)fallen(w,p.getUUID(),i,now);
        else if(shots[i/6]==null&&f.getMainHandItem().is(Items.BOW))
            fired(w,p.getUUID(),i,now,f.getMainHandItem().save(new CompoundTag()));
    }
    // Only the ordinary unmodified bow in RoadArcher is eligible. Keep
    // its actual stack at release even if the archer later draws a sword.
    private static boolean plain(CompoundTag item){
        if(item==null||!item.getString("id").equals("minecraft:bow")||
                !item.contains("Count",Tag.TAG_BYTE)||item.getByte("Count")!=1)return false;
        if(item.size()==2)return true;
        var data=item.getCompound("tag");
        return item.size()==3&&item.contains("tag",Tag.TAG_COMPOUND)&&
                (data.isEmpty()||data.size()==1&&data.contains("Damage",Tag.TAG_INT)&&data.getInt("Damage")==0);
    }
    void fired(WestClash w,UUID who,int i,long now,CompoundTag item){
        if(source>=0||!enemy(w,who,i)||!SandFront.bow(i)||w.hp(i)<=0||w.spent(i)==0||
                !w.permits(who,now)||shots[i/6]!=null||!plain(item))return;
        shots[i/6]=new Shot(i,now,item.copy());
    }
    void fallen(WestClash w,UUID who,int i,long now){
        if(source>=0||!enemy(w,who,i)||w.hp(i)!=0||!w.permits(who,now))return;
        var shot=shots[i/6];
        if(shot==null||shot.index!=i||shot.at>now)return;
        source=i;lost=now;Arrays.fill(shots,null);shots[i/6]=shot;
    }
    boolean finish(ServerPlayer p,WestCampaign c,long now){
        if(!p.isAlive()||p.isDeadOrDying()||p.isSpectator()||p.isCreative()||
                p.distanceToSqr(WestRoute.CENTER)>70*70||!seal(c.fight(),p.getUUID(),now))return false;
        c.setDirty();return true;
    }
    boolean seal(WestClash w,UUID who,long now){
        if(survived||source<0||target<0||w.ended()!=now||now<=0||!won(w,who))return false;
        survived=true;return true;
    }
    private static boolean won(WestClash w,UUID who){
        return !w.pact()&&w.winner()!=0&&w.ally(who)==w.winner();
    }
    boolean present(WestCampaign c,UUID who,int soldier,long now){
        var w=c.fight();
        return survived&&!c.locked()&&c.phase()==WestCampaign.Phase.REST&&w!=null&&w.relic==this&&
                won(w,who)&&w.hp(soldier)>0&&side(soldier)==w.winner()&&
                now>=w.ended()&&now-w.ended()<WestCampaign.CAMP;
    }
    // The stamp travels with the inventory. Restoring either the field
    // file or the inventory alone cannot repeat an old handover.
    private boolean fresh(CompoundTag player,WestCampaign c,UUID who){
        if(player.contains(Player.PERSISTED_NBT_TAG)&&!player.contains(Player.PERSISTED_NBT_TAG,Tag.TAG_COMPOUND))
            return false;
        var data=player.getCompound(Player.PERSISTED_NBT_TAG);
        if(!data.contains(KEY))return true;
        var receipt=data.getCompound(KEY);
        if(!receipt.hasUUID("owner")||!receipt.getUUID("owner").equals(who)||
                !receipt.hasUUID("world")||!receipt.getUUID("world").equals(c.world())||
                !receipt.contains("start",Tag.TAG_LONG)||!receipt.hasUUID("batch"))return false;
        long start=receipt.getLong("start");
        if(start<0||start>=c.started()||
                !receipt.getUUID("batch").equals(WestCampaign.battleId(c.world(),start)))return false;
        // An initial signal can precede the first scheduled patrol. Require
        // the same evidence of its source as the field and the arrow trader.
        if(start>=WestCampaign.FIRST)return receipt.size()==4;
        if(receipt.size()!=6||!receipt.hasUUID("early")||!receipt.hasUUID("ford"))return false;
        return WestCampaign.Early.validFor(WestCampaign.Early.read(receipt,start),start);
    }
    private static CompoundTag stamp(WestCampaign c,UUID who){
        var record=new CompoundTag();
        record.putUUID("owner",who);record.putUUID("world",c.world());
        if(c.early()!=null)c.early().write(record);
        record.putLong("start",c.started());record.putUUID("batch",c.batch());return record;
    }
    boolean take(WestCampaign c,UUID who,CompoundTag player,Offer old,int soldier,int body,long now,boolean room){
        if(!room||old==null||who==null||player==null||old.batch==null||!who.equals(old.owner)||
                !old.batch.equals(c.batch())||old.soldier!=soldier||
                old.body!=body||now<old.at||now-old.at<8||now-old.at>200||issued!=0||
                !present(c,who,soldier,now)||old.at<c.fight().ended()||!fresh(player,c,who))return false;
        var data=player.getCompound(Player.PERSISTED_NBT_TAG);
        data.put(KEY,stamp(c,who));player.put(Player.PERSISTED_NBT_TAG,data);
        issued=now;giver=soldier;c.setDirty();return true;
    }
    private ItemStack bow(WestCampaign c,UUID owner){
        var arm=ItemStack.of(shots[source/6].bow.copy());
        if(!arm.is(Items.BOW)||arm.getCount()!=1)return ItemStack.EMPTY;
        var w=c.fight();
        arm.setDamageValue(arm.getMaxDamage()-remaining(w));
        var origin=SandColors.name(side(source));
        arm.setHoverName(msg("relic.name",origin));
        var lore=new ListTag();
        lore.add(StringTag.valueOf(Component.Serializer.toJson(msg("relic.record",origin,source/6+1,w.spent(source)))));
        arm.getOrCreateTagElement("display").put("Lore",lore);
        var tag=stamp(c,owner);
        tag.putInt("slot",source);tag.putInt("shots",w.spent(source));
        arm.addTagElement(KEY,tag);
        return arm;
    }
    // WestColumn has also validated owner, hand, distance and sight.
    Offer inspect(ServerPlayer p,WestCampaign c,int i,long now,Offer old){
        var who=p.getUUID();var l=p.serverLevel();var man=c.scene.fighter(i);
        if(!present(c,who,i,now)||man==null||l.getEntity(man.getUUID())!=man||
                !WestMelee.inside(man.position())||!p.isAlive()||p.isDeadOrDying()||p.isRemoved()||
                p.isSleeping()||!p.onGround()||p.containerMenu!=p.inventoryMenu||!RoadCamp.single(l)||
                ReedGateDesk.occupied(p,VoyageBook.get(l))){
            p.sendSystemMessage(msg("relic.again"));return null;
        }
        var player=p.getPersistentData();
        if(claimed()){p.sendSystemMessage(msg("relic.done"));return null;}
        if(!fresh(player,c,who)){p.sendSystemMessage(msg("relic.again"));return null;}
        var bag=p.getInventory();int slot=bag.getFreeSlot();
        if(slot<0){p.sendSystemMessage(msg("relic.full"));return null;}
        if(p.isShiftKeyDown()){
            p.sendSystemMessage(msg("relic.offer",SandColors.name(side(source)),c.fight().spent(source),remaining(c.fight())));
            return new Offer(who,c.batch(),i,man.getId(),now);
        }
        var arm=bow(c,who);
        if(arm.isEmpty()||!take(c,who,player,old,i,man.getId(),now,bag.items.get(slot).isEmpty())){
            p.sendSystemMessage(msg("relic.again"));return null;
        }
        bag.setItem(slot,arm);bag.setChanged();p.inventoryMenu.broadcastChanges();
        p.sendSystemMessage(msg("relic.given"));return null;
    }

    void save(CompoundTag root){
        var t=new CompoundTag();
        if(target>=0){t.putInt("hit",target);t.putLong("at",struck);t.putFloat("hp",left);}
        var list=new ListTag();
        for(var shot:shots)if(shot!=null){
            var row=new CompoundTag();row.putInt("slot",shot.index);row.putLong("at",shot.at);
            row.put("bow",shot.bow.copy());list.add(row);
        }
        if(!list.isEmpty())t.put("shots",list);
        if(source>=0){t.putInt("from",source);t.putLong("lost",lost);}
        if(survived)t.putBoolean("win",true);
        if(issued!=0){t.putLong("issued",issued);t.putInt("by",giver);}
        if(!t.isEmpty())root.put("relic",t);
    }
    private static void require(boolean ok){if(!ok)throw new IllegalArgumentException("west bow");}
    void restore(CompoundTag t,WestClash w,UUID who,long pledged){
        long start=Math.max(pledged,w.opened());
        long end=w.ended()>0?w.ended():w.opened()+Math.min(WestClash.LIMIT-1,(w.rounds()+1)*WestClash.INTERVAL);
        require(w.ally(who)!=0&&w.startedFighting());
        if(t.contains("hit")){
            target=t.getInt("hit");struck=t.getLong("at");left=t.getFloat("hp");
            require(enemy(w,who,target)&&struck>=start&&struck<=end&&left<20&&left>=w.hp(target));
        }
        var list=t.getList("shots",Tag.TAG_COMPOUND);require(list.size()<=shots.length);
        for(Tag value:list){
            var row=(CompoundTag)value;int i=row.getInt("slot");long at=row.getLong("at");
            var arm=row.getCompound("bow");
            require(enemy(w,who,i)&&SandFront.bow(i)&&w.spent(i)>0&&shots[i/6]==null&&plain(arm)&&at>=start&&at<=end);
            shots[i/6]=new Shot(i,at,arm.copy());
        }
        if(t.contains("from")){
            source=t.getInt("from");lost=t.getLong("lost");
            require(list.size()==1&&enemy(w,who,source)&&w.hp(source)==0&&shots[source/6]!=null&&
                    shots[source/6].index==source&&lost>=shots[source/6].at&&lost<=end);
        }
        survived=t.getBoolean("win");
        if(survived)require(source>=0&&target>=0&&won(w,who));
        if(t.contains("issued")){
            issued=t.getLong("issued");giver=t.getInt("by");
            require(survived&&issued-w.ended()>=8&&issued-w.ended()<WestCampaign.CAMP&&
                    w.hp(giver)>0&&side(giver)==w.winner());
        }
        // The parent re-encodes the entire clash and checks exact NBT equality.
    }
}
