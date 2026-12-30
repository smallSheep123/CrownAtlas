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
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** The normal, paid main-road trip. Nothing is inserted, spawned, charged or
 * defeated here. Every order goes through the displayed K panel. */
final class AtlasSmokeRyeLoot {
    private final UUID owner;
    private UUID run;
    private int enemies;
    private volatile int mule=-1;
    private volatile boolean won,paused,near,claimed;
    private boolean skipped,back;
    private int step,age;
    AtlasSmokeRyeLoot(ServerPlayer p){
        owner=p.getUUID();
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.serverLevel().getDifficulty()==Difficulty.NORMAL&&
                p.getInventory().isEmpty(),"not a fresh traveller");
    }
    private static boolean bow(ItemStack stack){
        return stack.is(Items.BOW)&&stack.getCount()==1&&stack.getMaxDamage()-stack.getDamageValue()==64;
    }
    private static boolean equipped(Player p){
        var bag=p.getInventory();
        if(bag.countItem(Items.BOW)!=1||bag.countItem(Items.STONE_SWORD)!=0||bag.countItem(Items.ARROW)!=0)return false;
        for(var stack:bag.items)if(bow(stack))return true;
        return false;
    }
    private void stamp(CompoundTag player){
        var record=player.getCompound(Player.PERSISTED_NBT_TAG).getCompound("crownatlas:road_spoils");
        check(record.getInt("v")==1&&owner.equals(record.getUUID("owner"))&&run.equals(record.getUUID("run"))&&
                record.getLong("attempt")==1,"missing or different salvage receipt");
    }
    void sample(ServerPlayer p,Company c,VoyageBook b){
        if(c==null)return;
        var level=p.serverLevel();
        if(c.stage==Stage.FIGHT){
            if(run==null)run=c.run;
            for(int i=3;i<=4;i++)
                if(level.getEntity(RoadFighter.id(level,c.run,i)) instanceof RoadFighter f&&
                        f.isAlive()&&f.raider()&&f.run().equals(run)&&owner.equals(f.owner()))enemies|=1<<(i-3);
            check(!c.spoils&&p.getInventory().countItem(Items.BOW)==0,"salvage during battle");
        }
        if(c.stage!=Stage.CLEAR&&c.stage!=Stage.ARRIVED)return;
        check(enemies==3&&run!=null&&run.equals(c.run)&&!c.woods&&c.hp[3]==0&&c.hp[4]==0&&
                c.hp[5]==0&&c.hp[MULE]>0&&b.coins(owner)==1,"not the live main-road victory");
        if(level.getEntity(RoadMule.id(level,run)) instanceof RoadMule m&&m.isAlive()){
            check(owner.equals(m.owner())&&run.equals(m.run()),"replacement mule");
            mule=m.getId();
        }
        paused=c.paused;near=b.march.besideMule(p);
        if(!won){
            check(c.spoils&&RoadSpoils.offer(c,p.getPersistentData())!=null,"no choice after victory");
            log("LOOT_CLEAR run="+run+" enemies=2 silver=1 hp="+java.util.Arrays.toString(c.hp));
            won=true;
        }
        if(c.spoils){
            check(!claimed&&p.getInventory().countItem(Items.BOW)==0,"premature item or repeated offer");
        }else if(!claimed){
            check(c.paused&&near&&equipped(p),"not paid in person beside the paused mule");
            stamp(p.getPersistentData());
            log("LOOT_TAKEN run="+run+" slots=1 durability=64 arrows=0 silver=1");
            claimed=true;
        }
    }
    // In addition to TrailResume's exact crew, wounds, run, balance and UUID checks.
    void audit(Company c,ServerPlayer p){
        check(claimed&&run.equals(c.run)&&owner.equals(c.owner)&&c.stage==Stage.CLEAR&&c.paused&&
                c.count()+c.dead==3&&!c.spoils&&c.delivered==0&&c.failed==0&&c.hp[MULE]>0,"claim or company changed");
        if(p!=null){
            check(owner.equals(p.getUUID())&&equipped(p)&&RoadSpoils.offer(c,p.getPersistentData())==null,
                    "bow disappeared or could be claimed again");
            stamp(p.getPersistentData());
        }
    }
    void disk(CompoundTag player){
        var slots=player.getList("Inventory",Tag.TAG_COMPOUND);
        int bows=0;
        for(int i=0;i<slots.size();i++){
            var item=ItemStack.of(slots.getCompound(i));
            if(item.is(Items.BOW)){check(bow(item),"wrong saved bow");bows++;}
            check(!item.is(Items.ARROW)&&!item.is(Items.STONE_SWORD),"unexpected second reward");
        }
        check(bows==1,"missing or duplicate saved bow");
        stamp(player.getCompound("ForgeData"));
        log("LOOT_DISK run="+run+" durability=64 owner="+owner);
    }
    private static Button find(EscortClient.Panel ui,String key){
        String label=RoadKit.msg(key).getString();
        for(var w:ui.children())if(w instanceof Button b&&b.visible&&b.getMessage().getString().equals(label))return b;
        return null;
    }
    private static void select(EscortClient.Panel ui,String key){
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
        check(saving()&&!back&&equipped(mc.player),"lost gear after rejoin");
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
                check(ui.offer.salvage()==2&&!claimed&&mc.player.getInventory().countItem(Items.BOW)==0&&
                        ui.button(Act.TAKE_BOW,0)==null,"back consumed the reward");
                skipped=true;select(ui,"salvage");next();
            }
            case 7->{if(age>5&&press.test(mc,Act.TAKE_BOW))next();}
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
        log("LOOT_OK run="+run+" skipped=true rejoin=true durability=64 arrows=0 deliveries=1 silver=10");
    }
}
