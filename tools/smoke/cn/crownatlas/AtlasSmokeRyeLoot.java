package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** The normal, paid main-road trip. Nothing is inserted, spawned, charged or
 * defeated here. All purchases use visible buttons. The sale is then
 * submitted once more with the original quote to verify idempotence. */
final class AtlasSmokeRyeLoot {
    private final UUID owner;
    private final boolean bow;
    private final int durability;
    private UUID run;
    private int enemies;
    private long relief,revision;
    private EscortWire.View sale;
    private boolean boundary,replayed,confirmed;
    private volatile boolean sold;
    private volatile int mule=-1;
    private volatile boolean won,paused,near,claimed;
    private boolean skipped,back;
    private int step,age;
    AtlasSmokeRyeLoot(ServerPlayer p,boolean bow){
        owner=p.getUUID();
        this.bow=bow;
        durability=bow?64:32;
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.serverLevel().getDifficulty()==Difficulty.NORMAL&&
                p.getInventory().isEmpty(),"not a fresh traveller");
    }
    private boolean recovered(ItemStack stack){
        if(!stack.is(bow?Items.BOW:Items.STONE_SWORD)||stack.getCount()!=1||
                stack.getMaxDamage()-stack.getDamageValue()!=durability)return false;
        var tag=stack.getTagElement("crownatlas:recovered");
        return tag!=null&&tag.hasUUID("owner")&&tag.hasUUID("run")&&
                owner.equals(tag.getUUID("owner"))&&run.equals(tag.getUUID("run"));
    }
    private static boolean bare(Player p){
        var bag=p.getInventory();
        return bag.countItem(Items.BOW)==0&&bag.countItem(Items.STONE_SWORD)==0&&bag.countItem(Items.ARROW)==0;
    }
    private boolean equipped(Player p){
        var bag=p.getInventory();
        if(bag.countItem(Items.BOW)!=(bow?1:0)||bag.countItem(Items.STONE_SWORD)!=(bow?0:1)||
                bag.countItem(Items.ARROW)!=0)return false;
        for(var stack:bag.items)if(recovered(stack))return true;
        return false;
    }
    void stamp(CompoundTag player){
        var record=player.getCompound(Player.PERSISTED_NBT_TAG).getCompound("crownatlas:road_spoils");
        check(record.getInt("v")==1&&owner.equals(record.getUUID("owner"))&&run.equals(record.getUUID("run"))&&
                record.getLong("attempt")==1,"missing or different salvage receipt");
    }
    void sample(ServerPlayer p,Company c,VoyageBook b){
        if(c==null)return;
        var level=p.serverLevel();
        if(c.stage==Stage.FIGHT){
            if(run==null)run=c.run;
            for(int i=GUARDS;i<MULE;i++)
                if(level.getEntity(RoadFighter.id(level,c.run,i)) instanceof RoadFighter f&&
                        f.isAlive()&&f.raider()&&f.slot()==i&&f.run().equals(run)&&owner.equals(f.owner()))enemies|=1<<(i-GUARDS);
            check(!c.spoils&&bare(p)&&c.recovered.isEmpty(),"salvage during battle");
        }
        if(c.stage!=Stage.CLEAR&&c.stage!=Stage.ARRIVED)return;
        check(enemies==0b111&&run!=null&&run.equals(c.run)&&!c.woods&&c.hp[3]==0&&c.hp[4]==0&&
                c.hp[5]==0&&c.hp[MULE]>0&&b.coins(owner)==1&&RoadCamp.state(level)==0,
                "not the live main-road victory");
        if(level.getEntity(RoadMule.id(level,run)) instanceof RoadMule m&&m.isAlive()){
            check(owner.equals(m.owner())&&run.equals(m.run()),"replacement mule");
            mule=m.getId();
        }
        paused=c.paused;near=b.march.besideMule(p);
        if(!won){
            check(c.spoils&&RoadSpoils.offer(c,p.getPersistentData())!=null,"no choice after victory");
            relief=RoadCamp.get(level).save(new CompoundTag()).getLong("relief");
            check(relief>level.getGameTime()&&relief-level.getGameTime()<=48_000,"invalid repopulation tick");
            log("LOOT_CLEAR run="+run+" enemies="+Integer.bitCount(enemies)+" silver=1 hp="+java.util.Arrays.toString(c.hp));
            won=true;
        }
        if(c.spoils){
            check(!claimed&&bare(p)&&c.recovered.isEmpty(),"premature item or repeated offer");
        }else if(!claimed){
            check(c.paused&&near&&equipped(p)&&c.recovered.getOrDefault(run,0)==(bow?2:1),
                    "not paid in person beside the paused mule");
            stamp(p.getPersistentData());
            log("LOOT_TAKEN run="+run+" slots=1 durability="+durability+" arrows=0 silver=1");
            claimed=true;
        }
    }
    // In addition to TrailResume's exact crew, wounds, run, balance and UUID checks.
    void audit(Company c,ServerPlayer p){
        check(claimed&&run.equals(c.run)&&owner.equals(c.owner)&&c.stage==Stage.CLEAR&&c.paused&&
                c.count()+c.dead==3&&!c.spoils&&c.delivered==0&&c.failed==0&&c.hp[MULE]>0&&
                c.recovered.size()==1&&c.recovered.getOrDefault(run,0)==(bow?2:1),"claim or company changed");
        if(p!=null){
            check(owner.equals(p.getUUID())&&equipped(p)&&RoadSpoils.offer(c,p.getPersistentData())==null,
                    "loot disappeared or could be claimed again");
            cold(p);
            stamp(p.getPersistentData());
        }
    }
    private void cold(ServerPlayer p){
        var l=p.serverLevel();
        check(RoadCamp.state(l)==0&&RoadCamp.get(l).save(new CompoundTag()).getLong("relief")==relief&&
                l.getGameTime()<relief&&l.getEntitiesOfClass(RoadFighter.class,new AABB(48,65,-32,138,107,44),
                f->f.isAlive()&&f.raider()).isEmpty(),"camp changed after a clear");
    }
    void disk(CompoundTag player,CompoundTag saved,long time){
        var slots=player.getList("Inventory",Tag.TAG_COMPOUND);
        int pieces=0;
        for(int i=0;i<slots.size();i++){
            var item=ItemStack.of(slots.getCompound(i));
            if(item.is(Items.BOW)||item.is(Items.STONE_SWORD)){check(recovered(item),"wrong saved loot");pieces++;}
            check(!item.is(Items.ARROW),"unexpected second reward");
        }
        check(pieces==1,"missing or duplicate saved loot");
        stamp(player.getCompound("ForgeData"));
        // A detached copy alone advances past the cooldown. Neither the
        // actual saved camp nor either clock on the live server is changed.
        var copy=RoadCamp.read(saved.copy());
        check(saved.getLong("relief")==relief&&relief>time&&RoadCamp.PEACE==48_000&&copy.count()==0&&
                !copy.returnIfAway(relief-1,true,false)&&!copy.returnIfAway(relief,true,true)&&
                !copy.returnIfAway(relief,false,false)&&copy.count()==0&&copy.returnIfAway(relief,true,false)&&
                copy.count()==3&&copy.arrows()==0&&!copy.returnIfAway(relief,true,false),"camp save or cooldown changed");
        boundary=true;
        log("LOOT_DISK run="+run+" durability="+durability+" owner="+owner);
    }
    private static Button find(EscortClient.Panel ui,String key){
        String label=RoadKit.msg(key).getString();
        for(var w:ui.children())if(w instanceof Button b&&b.visible&&b.getMessage().getString().equals(label))return b;
        return null;
    }
    static void select(EscortClient.Panel ui,String key){
        var b=find(ui,key);
        check(b!=null&&b.active,"missing option "+key);
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&x<ui.width&&y>=0&&y<ui.height&&ui.getChildAt(x,y).orElse(null)==b&&
                ui.mouseClicked(x,y,0),"covered loot control "+key);
        ui.mouseReleased(x,y,0);
    }
    private static void absent(EscortClient.Panel ui){
        check(ui.offer.salvage()==0&&find(ui,"salvage")==null&&ui.button(Act.TAKE_BOW,0)==null&&
                ui.button(Act.TAKE_BLADE,0)==null,"second salvage choice available");
    }
    private void next(){step++;age=0;}
    private void openK(Minecraft mc){
        if(mc.screen==null&&age%15==1)KeyMapping.click(EscortClient.PARTY.getKey());
    }
    boolean saving(){return step==9;}
    boolean finished(){return step==12;}
    void rejoined(Minecraft mc){
        check(saving()&&!back&&boundary&&equipped(mc.player)&&!RoadCampVisual.burning(),"lost gear or renewed camp after rejoin");
        log("PICKET_COLD run="+run+" saved=0 returned=0 boundary=48000 rejoin=true");
        back=true;next();
    }
    void drive(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> photo,BiPredicate<Minecraft,Act> press){
        var ui=mc.screen instanceof EscortClient.Panel menu?menu:null;
        var m=mc.level.getEntity(mule);
        check(++age<520,"loot step="+step+" pos="+mc.player.position()+" mule="+m+" paused="+paused+" close="+near);
        switch(step){
            case 0->{
                if(!won||!(m instanceof RoadMule))break;
                if(mc.player.distanceToSqr(m)>100)walk.go(mc,m.getX(),m.getZ()+1.4,5);
                else next();
            }
            case 1->{
                openK(mc);
                if(ui==null||age<5)break;
                check(ui.offer.place()==Place.FIELD&&ui.offer.team().stage==Stage.CLEAR&&ui.offer.salvage()>0,
                        "no salvage before the halt");
                var offer=find(ui,"salvage");
                check(offer!=null&&offer.active==(ui.offer.salvage()==2),"eligibility not reflected by button");
                if(press.test(mc,Act.STOP))next();
            }
            case 2->{
                if(!paused||!(m instanceof RoadMule))break;
                if(walk.go(mc,m.getX()-4.2,m.getZ()+1.5,.4)&&near)next();
            }
            case 3->{
                if(!(m instanceof RoadMule)||!walk.face(mc,m.getX(),m.getEyeY(),m.getZ())||!near||age<10)break;
                if(photo.test(mc,"rye_loot_mule"))next();
            }
            case 4->{
                openK(mc);
                if(ui==null||age<5)break;
                check(ui.offer.salvage()==2&&ui.offer.team().paused&&ui.offer.cash()==1,"not offered beside mule");
                select(ui,"salvage");next();
            }
            case 5->{
                if(ui==null||age<5)break;
                check(ui.button(Act.TAKE_BOW,0)!=null&&ui.button(Act.TAKE_BLADE,0)!=null,"missing alternative");
                if(photo.test(mc,"rye_loot_choice")){select(ui,"spoilSkip");next();}
            }
            case 6->{
                if(ui==null||age<6)break;
                check(ui.offer.salvage()==2&&!claimed&&bare(mc.player)&&
                        ui.button(Act.TAKE_BOW,0)==null,"back consumed the reward");
                skipped=true;select(ui,"salvage");next();
            }
            case 7->{if(age>5&&press.test(mc,bow?Act.TAKE_BOW:Act.TAKE_BLADE))next();}
            case 8->{
                if(ui==null||!claimed||age<8||ui.offer.salvage()!=0||!equipped(mc.player))break;
                absent(ui);
                check(ui.offer.cash()==1&&ui.offer.team().paused,"choice changed pay or halt");
                if(photo.test(mc,"rye_loot_taken")){ui.onClose();next();}
            }
            case 10->{
                openK(mc);
                if(ui==null||age<7)break;
                absent(ui);
                check(ui.offer.team().paused&&ui.offer.cash()==1&&equipped(mc.player)&&near,"not beside restored mule");
                if(photo.test(mc,"rye_loot_back"))next();
            }
            case 11->{if(press.test(mc,Act.WALK))next();}
        }
    }
    boolean receipt(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(!(mc.screen instanceof EscortClient.Panel ui))return false;
        absent(ui);
        check(ui.offer.place()==Place.FIELD&&ui.offer.cash()==10&&ui.offer.team().last==Result.DELIVERED&&
                !ui.offer.team().active()&&equipped(mc.player),"stale choice after delivery");
        return photo.test(mc,"rye_loot_closed");
    }
    void verify(ServerPlayer p,UUID order){
        check(owner.equals(p.getUUID())&&run.equals(order)&&won&&claimed&&skipped&&back&&finished()&&equipped(p),
                "missing live victory, return or delivery");
        stamp(p.getPersistentData());
        cold(p);
        var counter=RoadResale.find(VoyageBook.get(p.serverLevel()).escorts.live(owner),p.getInventory().items);
        check(counter!=null&&run.equals(counter.run())&&counter.kind()==(bow?2:1),"wrong resale after delivery");
        log("LOOT_OK run="+run+" skipped=true rejoin=true durability="+durability+" arrows=0 deliveries=1 silver=10");
    }
    void saleSample(ServerPlayer p,Company c,VoyageBook b){
        check(!bow&&owner.equals(p.getUUID())&&c!=null&&!c.active()&&!c.spoils&&
                c.last==Result.DELIVERED&&c.delivered==1&&c.failed==0,"sale changed escort result");
        if(!sold&&b.coins(owner)==10){
            check(equipped(p)&&c.recovered.size()==1&&c.recovered.getOrDefault(run,0)==1,
                    "blade vanished without payment");
            return;
        }
        check(b.coins(owner)==11&&bare(p)&&c.recovered.isEmpty()&&
                RoadResale.find(c,p.getInventory().items)==null,"second payment or unsold blade");
        if(!sold){revision=c.revision;sold=true;}
        else check(c.revision==revision,"duplicate request changed the account");
    }
    boolean offer(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(!(mc.screen instanceof EscortClient.Panel ui))return false;
        check(!bow&&equipped(mc.player)&&ui.offer.place()==Place.SHELTER&&ui.offer.cash()==10&&
                ui.offer.resale()==1&&ui.button(Act.SELL_SPOIL,0)!=null,"missing blade price");
        if(!photo.test(mc,"rye_sale_offer"))return false;
        sale=ui.offer;
        return true;
    }
    boolean repeat(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(!sold||!(mc.screen instanceof EscortClient.Panel ui)||!bare(mc.player))return false;
        check(!replayed&&ui.offer.token()!=sale.token()&&ui.offer.session()==sale.session()&&
                ui.offer.npc().equals(sale.npc())&&ui.offer.resale()==0&&ui.offer.cash()==11&&
                ui.offer.load().grams()<sale.load().grams(),"blade still for sale or payment missing");
        if(!photo.test(mc,"rye_sale_done"))return false;
        // Repeat the original menu action verbatim. A fresh conversation
        // below is a round trip behind it on the same local connection.
        EscortWire.choose(sale,Act.SELL_SPOIL,0);
        log("RYE_SALE_REPLAY run="+run+" silver=11 blades=0");
        replayed=true;ui.onClose();
        return true;
    }
    void confirm(EscortClient.Panel ui){
        check(replayed&&ui.offer.place()==Place.SHELTER&&ui.offer.npc().equals(sale.npc())&&
                ui.offer.token()!=sale.token()&&ui.offer.resale()==0&&ui.offer.cash()==11&&
                ui.offer.team().delivered==1&&ui.offer.team().failed==0,"repeated sale changed the fresh quote");
        select(ui,"open");
        var button=ui.button(Act.SELL_SPOIL,0);
        check(button==null||!button.active,"second sale available");
        confirmed=true;
    }
    void verifySale(ServerPlayer p,Company c,VoyageBook b){
        saleSample(p,c,b);
        check(sold&&replayed&&confirmed&&bare(p),"unconfirmed buyback");
        var stored=VoyageBook.read(b.save(new CompoundTag()));
        check(!stored.locked()&&stored.coins(owner)==11&&stored.escorts.live(owner).recovered.isEmpty(),
                "sold equipment is still redeemable after a save");
        stamp(p.getPersistentData());
        cold(p);
        log("RYE_SALE_OK run="+run+" silver=11 blades=0 deliveries=1 replay=true");
    }
}
