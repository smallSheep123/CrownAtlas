package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.FerryTrail.*;
import static net.minecraft.world.level.block.Blocks.DARK_OAK_SLAB;

/** Keep vanilla input, buoyancy, impact damage and the native paddle packet.
 * A loan ends as soon as its one passenger steps off. */
final class BridgeSkiff extends Boat {
    private UUID borrower;
    private EastPassage passage;

    BridgeSkiff(EntityType<? extends BridgeSkiff> type,Level level){super(type,level);}

    boolean embark(ServerPlayer player,BlockPos berth,float heading){
        var at=Vec3.atBottomCenterOf(berth);
        moveTo(at.x,at.y,at.z,heading,0);
        var level=player.serverLevel();
        var space=getBoundingBox().inflate(.15,.0,.15).expandTowards(0,1.5,0);
        if(!level.noCollision(this,space)||!level.getEntities(this,space,e->!e.isSpectator()).isEmpty()||
                !player.hasLineOfSight(this))return false;
        borrower=player.getUUID();
        if(!level.addFreshEntity(this))return false;
        float yaw=player.getYRot(),pitch=player.getXRot();
        player.setYRot(getYRot());
        player.setXRot(0);
        if(player.startRiding(this)&&getFirstPassenger()==player&&!isRemoved()){
            passage=EastPassage.from(berth);
            return true;
        }
        player.setYRot(yaw);
        player.setXRot(pitch);
        discard();
        return false;
    }

    @Override protected int getMaxPassengers(){return 1;}
    @Override protected boolean canAddPassenger(Entity passenger){
        return passenger instanceof ServerPlayer&&passenger.getUUID().equals(borrower)&&super.canAddPassenger(passenger);
    }

    // A direct hit drops a boat and a bad fall normally drops sticks and
    // planks. Both call the ItemStack overload on this particular vehicle.
    @Override public ItemEntity spawnAtLocation(ItemStack item,float offset){return null;}
    @Override public ItemStack getPickResult(){return ItemStack.EMPTY;}
    @Override public boolean shouldBeSaved(){return false;}

    @Override public void tick(){
        if(!level().isClientSide&&(!(getFirstPassenger() instanceof ServerPlayer p)||
                !p.isAlive()||p.hasDisconnected()||p.isSpectator()||!p.getUUID().equals(borrower))){
            discard();return;
        }
        super.tick();
    }

    void bearing(ServerPlayer p){
        if(passage!=null&&getFirstPassenger()==p)passage.guide(p,this);
    }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger){
        var step=dryStep(passenger);
        return step!=null?step:super.getDismountLocationForPassenger(passenger);
    }
    Vec3 dryStep(LivingEntity passenger){
        // Offer a dry step only when the hull is touching the actual boards.
        // Out on the river, Shift has the same consequences as on a private boat.
        if(level() instanceof ServerLevel level){
            var lip=HarbourSlip.landing(level,getBlockX(),getBlockZ());
            if(lip==null){
                var dock=getZ()<0?WEST:EAST;
                if(!dock.board(dock.lip(),getBlockZ()))return null;
                lip=new BlockPos(dock.lip(),64,getBlockZ());
            }
            var feet=Vec3.atBottomCenterOf(lip).add(0,.5,0);
            if(position().distanceToSqr(feet)<2.9&&
                    level.getChunkSource().hasChunk(lip.getX()>>4,lip.getZ()>>4)&&
                    level.getBlockState(lip).is(DARK_OAK_SLAB)&&
                    level.noCollision(passenger,passenger.getDimensions(passenger.getPose()).makeBoundingBox(feet)))
                return feet;
        }
        return null;
    }
}
