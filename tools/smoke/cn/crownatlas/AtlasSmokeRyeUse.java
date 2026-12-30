package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Only active after the normal salvage receipt. Server observations never
 * grant equipment, fire a projectile, move the player or modify a stack. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRyeUse {
    private static volatile AtlasSmokeRyeUse active;
    private final UUID owner;
    private UUID run,arrow;
    private ItemStack original;
    private int slot=-1,shots,draw,flight;
    private boolean sky;
    volatile boolean bought;
    private volatile boolean settled;
    private int action,ticks;

    AtlasSmokeRyeUse(UUID owner){this.owner=owner;}
    private static int left(ItemStack bow){
        return bow.is(Items.BOW)&&bow.getMaxDamage()==384?384-bow.getDamageValue():-1;
    }
    void begin(ServerPlayer p,UUID order){
        for(int i=0;i<9;i++)if(left(p.getInventory().getItem(i))==64)slot=i;
        check(active==null&&slot>=0,"no single worn bow in the restored hotbar");
        original=p.getInventory().getItem(slot);
        run=order;active=this;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void spawned(EntityJoinLevelEvent e){
        var t=active;
        if(t==null||e.isCanceled()||e.loadedFromDisk()||e.getLevel().isClientSide()||
                !(e.getEntity() instanceof Arrow a)||!(a.getOwner() instanceof ServerPlayer p)||
                !t.owner.equals(p.getUUID()))return;
        t.shots++;t.arrow=a.getUUID();
        t.sky=t.bought&&p.getMainHandItem()==t.original&&a.isCritArrow()&&
                a.getDeltaMovement().length()>2.7&&a.getDeltaMovement().y>2.25;
        log("RYE_USE_RELEASE run="+t.run+" owner="+t.owner+" arrow="+t.arrow+" draw="+t.draw+" sky="+t.sky);
    }
    void sample(ServerPlayer p,VoyageBook b,Company c){
        var inv=p.getInventory();
        long silver=b.coins(owner);
        int arrows=inv.countItem(Items.ARROW);
        check(c!=null&&owner.equals(c.owner)&&!c.active()&&!c.spoils&&c.delivered==1&&c.failed==0&&
                c.last==Result.DELIVERED&&inv.getItem(slot)==original&&inv.countItem(Items.BOW)==1&&
                inv.countItem(Items.STONE_SWORD)==0&&left(original)==64-shots&&
                c.recovered.size()==1&&c.recovered.getOrDefault(run,0)==2&&RoadCamp.state(p.serverLevel())==0,
                "changed contract, duplicate or replaced salvage");
        if(!bought&&silver==10){
            check(shots==0&&arrows==0,"free arrows before purchase");
            return;
        }
        check(silver==9&&shots<=1&&arrows==12-shots,"duplicate purchase or release");
        if(!bought){
            check(shots==0,"release before purchase");
            log("RYE_USE_BOUGHT run="+run+" silver=9 arrows=12 durability=64");
            bought=true;
        }
        if(p.isUsingItem()&&p.getUseItem()==original)draw=Math.max(draw,p.getTicksUsingItem());
        if(shots==1){
            check(sky&&draw>=20,"incomplete draw or unsafe shot");
            if(flight==0)check(p.serverLevel().getEntity(arrow) instanceof Arrow shot&&shot.getOwner()==p,
                    "projectile never joined the live world");
            if(++flight>=12)settled=true;
        }
    }

    // Face south and up, away from the shelter at negative Z. Check the
    // launch corridor again before releasing, including moving passers-by.
    private static boolean clear(Minecraft mc){
        var p=mc.player;var eye=p.getEyePosition();var end=eye.add(p.getLookAngle().scale(22));
        if(mc.level.clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS)
            return false;
        for(var e:mc.level.getEntitiesOfClass(LivingEntity.class,new AABB(eye,end).inflate(1)))
            if(e!=p&&e.isAlive()&&e.getBoundingBox().inflate(.65).clip(eye,end).isPresent())return false;
        return true;
    }
    boolean fire(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        switch(action){
            case 0->{
                if(mc.screen!=null||left(p.getInventory().getItem(slot))!=64)break;
                KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());action++;
            }
            case 1->{
                if(left(p.getMainHandItem())!=64||!walk.face(mc,p.getX(),p.getEyeY()+10,p.getZ()+4)||!clear(mc))break;
                mc.options.keyUse.setDown(true);
                KeyMapping.click(mc.options.keyUse.getKey());action++;
            }
            case 2->{
                if(!p.isUsingItem()||p.getTicksUsingItem()<26||!photo.test(mc,"rye_use_draw"))break;
                check(clear(mc),"launch corridor occupied");
                mc.options.keyUse.setDown(false);action++;
            }
            case 3->{
                if(!settled||p.isUsingItem()||left(p.getMainHandItem())!=63||p.getInventory().countItem(Items.ARROW)!=11)break;
                if(mc.screen==null){
                    if(++ticks%15==1)KeyMapping.click(mc.options.keyInventory.getKey());
                }else if(mc.screen instanceof InventoryScreen&&++ticks>7&&photo.test(mc,"rye_use_spent")){
                    mc.screen.onClose();action++;return true;
                }
            }
        }
        return false;
    }
    void verify(ServerPlayer p,VoyageBook b,Company c,AtlasSmokeRyeLoot loot){
        sample(p,b,c);
        check(active==this&&action==4&&settled&&bought&&shots==1&&left(original)==63&&
                RoadSpoils.offer(c,p.getPersistentData())==null,"old bow never used or receipt reopened");
        loot.stamp(p.getPersistentData());
        active=null;
        log("RYE_USE_OK run="+run+" arrow="+arrow+" silver=9 arrows=11 durability=63 shots=1");
    }
}
