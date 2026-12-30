package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** The counter and E inventory are real screens. Observe one hostile hit
 * before and after vanilla armour; never supply gear or modify an event. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRyeMail {
    private static final Item[] SLOT={Items.IRON_BOOTS,Items.IRON_LEGGINGS,Items.IRON_CHESTPLATE,Items.IRON_HELMET};
    private static volatile AtlasSmokeRyeMail active;
    private final UUID owner;
    private volatile UUID delivery;
    private UUID ambush;
    private volatile boolean bought,hit;
    private int page,ticks;
    private DamageSource source;
    private long tick;
    private float raw,before,taken;
    private int enemy;
    AtlasSmokeRyeMail(ServerPlayer p){
        owner=p.getUUID();
        check(p.serverLevel().getDifficulty()==Difficulty.NORMAL&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.getArmorValue()==0,"expected unarmoured survival");
        for(var item:SLOT)check(p.getInventory().countItem(item)==0,"unexpected spare iron");
        active=this;
    }
    static boolean piece(int i,ItemStack s){return s.is(SLOT[i])&&s.getCount()==1;}
    static boolean wearing(Player player,boolean newSet){
        var inv=player.getInventory();
        for(int i=0;i<4;i++){
            var stack=inv.armor.get(i);
            if(!piece(i,stack)||inv.countItem(SLOT[i])!=1||newSet&&stack.getDamageValue()!=0)return false;
        }
        return player.getArmorValue()==15;
    }
    private static int wear(Player p){
        int n=0;
        for(var stack:p.getInventory().armor)n+=stack.getDamageValue();
        return n;
    }
    void begin(UUID first){
        check(delivery==null&&first!=null,"missing first delivery");
        delivery=first;
        log("RYE_MAIL_RECEIPT run="+first+" silver=12 crew=0");
    }
    private static Button find(Minecraft mc,Component key){
        if(mc.screen!=null)for(var w:mc.screen.children())if(w instanceof Button b&&b.active&&b.visible&&
                b.getMessage().getString().equals(key.getString()))return b;
        return null;
    }
    private static void click(Minecraft mc,Button b){
        var screen=mc.screen;
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&x<screen.width&&y>=0&&y<screen.height&&screen.getChildAt(x,y).orElse(null)==b&&
                screen.mouseClicked(x,y,0),"covered iron order "+b.getMessage());
        screen.mouseReleased(x,y,0);
        log("RYE_MAIL_CLICK "+b.getMessage().getString());
    }
    boolean shop(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(++ticks<7||!(mc.screen instanceof EscortClient.Panel ui))return false;
        check(ui.offer.place()==Place.SHELTER&&ui.offer.team().delivered==1,"not at receipt counter");
        if(page==0){
            var open=find(mc,Component.translatable("journey.crownatlas.kit.open"));
            if(open!=null){
                check(ui.offer.cash()==12&&mc.player.getArmorValue()==0,"unexpected opening stock");
                click(mc,open);page++;ticks=0;
            }
        }else if(page==1){
            var mail=find(mc,Component.translatable("journey.crownatlas.kit.mail",9));
            if(mail!=null&&photo.test(mc,"rye_armoury")){click(mc,mail);page++;ticks=0;}
        }else if(bought&&ui.offer.cash()==3&&wearing(mc.player,true)&&
                find(mc,Component.translatable("journey.crownatlas.kit.open"))!=null){
            ui.onClose();ticks=0;return true;
        }
        return false;
    }
    boolean inventory(Minecraft mc,BiPredicate<Minecraft,String> photo,String label){
        if(mc.screen==null){
            if(++ticks%15==1)KeyMapping.click(mc.options.keyInventory.getKey());
            return false;
        }
        if(!(mc.screen instanceof InventoryScreen)||!wearing(mc.player,true)||++ticks<8)return false;
        if(!photo.test(mc,label))return false;
        mc.screen.onClose();ticks=0;return true;
    }
    void sample(ServerPlayer p,Company c,long silver){
        if(delivery==null)return;
        check(c!=null&&c.delivered==1&&c.count()==0&&c.food==0&&p.serverLevel().getDifficulty()==Difficulty.NORMAL&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL,"wrong company or game mode");
        if(!bought&&silver==12)return;
        check(silver==3,"changed iron balance "+silver);
        if(!bought){
            if(!wearing(p,true))return; // equipment attributes update on a living tick
            bought=true;
            log("RYE_MAIL_BUY silver=3 slots=4 armour=15");
        }
        check(wearing(p,false),"iron missing on march");
        if(c.active()){
            if(ambush==null)ambush=c.run;
            check(!delivery.equals(ambush)&&ambush.equals(c.run),"reused delivery run");
        }
        if(!hit&&taken>0&&p.getHealth()<before){
            check(raw>taken&&Math.abs(CombatRules.getDamageAfterAbsorb(raw,15,0)-taken)<.01&&wear(p)>=4,
                    "wrong iron reduction "+raw+" / "+taken+" wear="+wear(p));
            log("RYE_MAIL_DAMAGE run="+ambush+" enemy="+enemy+" raw="+raw+" applied="+taken+" hp="+
                    before+"->"+p.getHealth()+" wear="+wear(p));
            hit=true;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hurt(LivingHurtEvent e){
        var a=active;
        if(a==null||a.ambush==null||a.taken>0||e.isCanceled()||!(e.getAmount()>0)||
                !(e.getEntity() instanceof ServerPlayer p)||!a.owner.equals(p.getUUID())||
                !(e.getSource().getEntity() instanceof RoadFighter f)||!f.raider()||
                !a.owner.equals(f.owner())||!a.ambush.equals(f.run())||!wearing(p,false))return;
        a.source=e.getSource();a.tick=p.level().getGameTime();a.raw=e.getAmount();a.before=p.getHealth();a.enemy=f.slot();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var a=active;
        if(a==null||a.source!=e.getSource()||a.taken>0||e.isCanceled()||!(e.getAmount()>0)||
                !(e.getEntity() instanceof ServerPlayer p)||!a.owner.equals(p.getUUID())||p.level().getGameTime()!=a.tick)return;
        a.taken=e.getAmount();a.source=null;
    }
    boolean hit(){return hit;}
    void verify(ServerPlayer p,UUID run){
        check(hit&&bought&&run.equals(ambush)&&wearing(p,false)&&wear(p)>=4&&p.isAlive(),"no measured iron protection");
        log("RYE_MAIL_OK first="+delivery+" second="+ambush+" silver=3 delivered=1 fled=1");
        active=null;
    }
}
