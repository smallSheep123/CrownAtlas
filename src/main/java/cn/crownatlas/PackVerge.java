package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import static java.lang.Math.*;

/** The extra survey happens once on an actual wet approach. Never assume
 * that an existing save has the new building or even all four chunks. */
final class PackVerge {
    private PackVerge(){}
    static boolean ready(ServerLevel level,Wayfarer hand,PackMule mule){
        if(!level.isRaining()||!level.isRainingAt(hand.blockPosition().above()))return false;
        for(int x:new int[]{122,134,147})for(int z:new int[]{-7,1}){
            if(!level.isPositionEntityTicking(new BlockPos(x,84,z))||
                    level.getChunkSource().getChunkNow(x>>4,z>>4)==null)return false;
        }
        for(int x:new int[]{130,138}){
            if(!level.getBlockState(new BlockPos(x,85,-3)).is(Blocks.STRIPPED_DARK_OAK_LOG)||
                    !level.getBlockState(new BlockPos(x,90,-6)).is(Blocks.SPRUCE_LOG))return false;
        }
        for(int x=132;x<=136;x++)if(level.canSeeSky(new BlockPos(x,86,-6)))return false;
        for(var p:NearbyPlayers.around(level,PackHalt.X,PackHalt.Z))
            if(!p.isSpectator()&&p.isAlive()&&abs(p.getY()-84)<2.1&&
                    PackHalt.occupied(p.getX(),p.getZ(),p.getBbWidth()*.5))return false;
        var box=new AABB(122,82,-8,147,87,2);
        if(!level.getEntitiesOfClass(Mob.class,box,m->m!=hand&&m!=mule&&m.isAlive()&&
                PackHalt.occupied(m.getX(),m.getZ(),m.getBbWidth()*.5)).isEmpty())return false;
        double height=84.5;
        for(double x=122.5;x<=146.5;x+=.75){
            var feet=StreetLifeGround.laden(level,x,height,PackHalt.lane(x));
            if(feet==null||abs(feet.y-height)>.601||abs(feet.y-84)>1)return false;
            height=feet.y;
        }
        return true;
    }
    // The through messenger keeps going. Local travellers look towards
    // the animal, the herbalist towards the dry bale, without blocking.
    static void passing(ServerLevel level,Wayfarer actor){
        if((actor.tickCount&15)!=0||actor.busy()||abs(actor.getX()-PackHalt.X)>4||
                abs(actor.getZ()-.5)>2||actor.activity()!=Wayfarer.Activity.WALK)return;
        if(actor.role()==Wayfarer.Role.COURIER)return;
        var train=PackTrain.present(level);
        if(train==null||!train.atShelter()||actor.distanceToSqr(train.actor())>90)return;
        if(actor.role()==Wayfarer.Role.HERB)actor.getLookControl().setLookAt(136.5,85.5,-7.5,12,5);
        else actor.getLookControl().setLookAt(train.actor(),12,6);
    }
}
