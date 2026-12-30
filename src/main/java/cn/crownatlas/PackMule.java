package cn.crownatlas;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Non-ownable, no inventory or vanilla lead. The live pair is never saved
 * as two independent animals in separate chunks. */
public final class PackMule extends Mule {
    private static final EntityDataAccessor<Integer> HAND=SynchedEntityData.defineId(PackMule.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> GRAIN=SynchedEntityData.defineId(PackMule.class,EntityDataSerializers.BOOLEAN);
    PackMule(EntityType<? extends Mule> type,Level level){
        super(type,level);
        setNoAi(true);setInvulnerable(true);setPersistenceRequired();
        setMaxUpStep(.6f);
        setCanPickUpLoot(false);
        xpReward=0;
    }
    @Override protected void defineSynchedData(){
        super.defineSynchedData();
        entityData.define(HAND,-1);
        entityData.define(GRAIN,false);
    }
    void handler(Wayfarer actor){entityData.set(HAND,actor.getId());}
    int handler(){return entityData.get(HAND);}
    void grain(boolean value){if(grain()!=value)entityData.set(GRAIN,value);}
    boolean grain(){return entityData.get(GRAIN);}
    @Override protected void registerGoals(){}
    @Override public boolean isPushable(){return false;}
    @Override public void push(Entity other){}
    @Override public boolean canBeLeashed(Player player){return false;}
    @Override protected boolean canAddPassenger(Entity rider){return false;}
    @Override public boolean isSaddleable(){return false;}
    @Override public boolean canEatGrass(){return false;}
    @Override public boolean isFood(ItemStack stack){return false;}
    @Override public void openCustomInventoryScreen(Player player){}
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean removeWhenFarAway(double d){return false;}
    @Override protected boolean shouldDropLoot(){return false;}
    @Override public boolean shouldDropExperience(){return false;}
    @Override public InteractionResult mobInteract(Player player,InteractionHand hand){
        // On a narrow bridge the helper trails the mule. Call back to the
        // actual handler instead of walking through the bags to reach him.
        if(hand==InteractionHand.MAIN_HAND&&player.getMainHandItem().isEmpty()&&
                player instanceof net.minecraft.server.level.ServerPlayer p&&p.distanceToSqr(this)<9&&
                p.hasLineOfSight(this)&&level().getEntity(handler()) instanceof Wayfarer actor&&
                PackRoad.GUIDE.equals(actor.identity())&&VoyageBook.get(p.serverLevel()).packWork.mayCall(p.getUUID()))
            return actor.mobInteract(player,hand);
        return InteractionResult.FAIL;
    }
}
