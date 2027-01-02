package cn.crownatlas;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The original chested model shows both panniers. No loot, inventory,
 * independent horse save, taming, passive healing or ride shortcuts. */
public final class RoadMule extends Mule {
    static final float HEALTH=20;
    private final RoadFooting feet;
    private UUID owner,run;
    private WestFreight freight;
    private BendPannier pannier;
    void accompany(){
        pannier=new BendPannier();
        setCustomName(Waystation.msg("bend.pack.name"));
    }
    void freight(WestFreight route){freight=route;}
    private long last=-1;
    RoadMule(EntityType<? extends Mule> type,Level level){
        super(type,level);
        setChest(true);
        setMaxUpStep(.6f);
        setPersistenceRequired();
        setCanPickUpLoot(false);
        xpReward=0;
        moveControl=feet=new RoadFooting(this,true);
    }
    static AttributeSupplier stats(){
        return createBaseChestedHorseAttributes().add(Attributes.MAX_HEALTH,HEALTH)
                .add(Attributes.FOLLOW_RANGE,11).add(Attributes.MOVEMENT_SPEED,.258).build();
    }
    @Override protected void registerGoals(){goalSelector.addGoal(0,new FloatGoal(this));}
    @Override public boolean shouldBeSaved(){return false;}
    @Override public boolean removeWhenFarAway(double d){return false;}
    @Override public boolean shouldDropExperience(){return false;}
    @Override protected boolean shouldDropLoot(){return false;}
    @Override protected void dropEquipment(){}
    @Override public boolean canBeLeashed(Player player){return false;}
    @Override protected boolean canAddPassenger(Entity rider){return false;}
    @Override public boolean isSaddleable(){return false;}
    @Override public boolean canEatGrass(){return false;}
    @Override public boolean isFood(ItemStack stack){return false;}
    @Override public void openCustomInventoryScreen(Player p){}
    @Override public InteractionResult mobInteract(Player p,InteractionHand hand){
        if(hand==InteractionHand.MAIN_HAND&&p.getMainHandItem().isEmpty()){
            if(level().isClientSide&&hasCustomName())return InteractionResult.SUCCESS;
            if(pannier!=null&&p instanceof ServerPlayer s){
                pannier.inspect(s,this);return InteractionResult.CONSUME;
            }
            if(freight!=null&&p instanceof ServerPlayer s){
                freight.inspect(s,this);return InteractionResult.CONSUME;
            }
        }
        return InteractionResult.FAIL;
    }
    @Override public boolean isPushable(){return pannier==null&&freight==null&&super.isPushable();}
    @Override public void push(Entity other){if(pannier==null&&freight==null)super.push(other);}
    @Override public void heal(float amount){}
    @Override public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect){return false;}
    @Override public boolean hurt(DamageSource source,float amount){
        return source.getEntity() instanceof RoadFighter enemy&&RoadCompany.hostile(enemy,this)&&super.hurt(source,amount);
    }

    UUID run(){return run;}
    UUID owner(){return owner;}
    static UUID id(ServerLevel level,UUID run){return RoadCompany.id(level,run,-1);}
    static RoadMule spawn(ServerLevel level,UUID run,UUID owner,Vec3 feet,float yaw,float hp){
        if(run==null)return null;
        var mule=new RoadMule(RoadCompany.MULE.get(),level);
        mule.run=run;mule.owner=owner;
        return RoadCompany.add(level,mule,id(level,run),owner,feet,yaw,hp);
    }
    void order(ServerPlayer player,Vec3 waypoint,boolean yielding){
        if(!(level() instanceof ServerLevel level)||level.getGameTime()<=last)return;
        last=level.getGameTime();
        if(pannier!=null)pannier.notice(player,this);
        if(!RoadCompany.present(this,owner,player))feet.halt();
        // Passing in a tight gap: walk along the probed step even while
        // turning, instead of moving forward along the old heading.
        else feet.walk(waypoint,1,yielding?(float)Math.toDegrees(Math.atan2(
                getX()-waypoint.x,waypoint.z-getZ())):Float.NaN);
    }
}
