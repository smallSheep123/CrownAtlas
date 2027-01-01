package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Server-only handoff at White Sail, the inland fish market. Called at
 * stops and interactions, never polled or used to keep a chunk ticking. */
final class WhiteSailRelay {
    private WhiteSailRelay(){}
    static final BlockPos POST=new BlockPos(2350,66,68);
    enum Action { TAKE, RETURN }
    enum Result { ACCEPTED, RETURNED, PAID, TAKEN, UNAVAILABLE }
    record Offer(Action action,QuayRelay.Kind kind,long serial){}
    record Marker(long serial,QuayRelay.Kind kind,BlockPos destination){}

    private static boolean here(ServerLevel level){
        return level.dimension()==Level.OVERWORLD&&level.getChunkSource().getGenerator() instanceof MapGenerator;
    }
    private static boolean eligible(ServerPlayer player){
        return player!=null&&player.isAlive()&&!player.isRemoved()&&!player.isSpectator()&&here(player.serverLevel());
    }
    private static int source(Wayfarer actor){
        String id=actor.identity();
        boolean herbs=actor.role()==Wayfarer.Role.HERB;
        String prefix=herbs?"herbs/":"dispatch/";
        if((!herbs&&actor.role()!=Wayfarer.Role.COURIER)||id.length()!=prefix.length()+1
                ||!id.startsWith(prefix))return -1;
        int number=id.charAt(prefix.length())-'0';
        if(number<0||number>=PilgrimWay.COUNT/2)return -1;
        return number*2+(herbs?1:0);
    }
    private static boolean isPorter(Wayfarer mob){
        return mob.role()==Wayfarer.Role.PORTER&&mob.identity().equals(StreetLifeRoutes.QUAY.id());
    }
    private static boolean actual(ServerLevel level,Wayfarer actor){
        return actor!=null&&actor.isAlive()&&actor.level()==level&&here(level)
                &&actor.getUUID().equals(Wayfarer.stableId(level,actor.identity()))
                &&level.getEntity(actor.getUUID())==actor;
    }
    private static boolean atDesk(Wayfarer actor){
        return actor.distanceToSqr(2308.5,67,58.5)<4;
    }

    // Called once when a road traveller reaches the eastern endpoint.
    static void arrive(ServerLevel level,Wayfarer actor){
        if(!actual(level,actor)||!atDesk(actor))return;
        int sender=source(actor);
        if(sender<0)return;
        var book=VoyageBook.get(level);
        if(!book.locked()&&book.whiteSail.arrive(sender))book.setDirty();
    }
    // Stop 0 on departure, never on arrival. A player may volunteer during
    // the porter's normal pause. Stop 8 on arrival at the cargo crane.
    static void porter(ServerLevel level,Wayfarer actor,int node){
        var route=StreetLifeRoutes.QUAY;
        if((node!=0&&node!=route.outward())||!actual(level,actor)||!isPorter(actor))return;
        var at=route.stops()[node];
        if(actor.distanceToSqr(at.x()+.5,at.y(),at.z()+.5)>1)return;
        var book=VoyageBook.get(level);
        if(!book.locked()&&(node==0?book.whiteSail.depart():book.whiteSail.unload()))book.setDirty();
    }

    static Offer view(ServerPlayer player,Wayfarer actor){
        if(!eligible(player)||!actual(player.serverLevel(),actor)||!actor.speakingTo(player)
                ||player.distanceToSqr(actor)>25||!player.hasLineOfSight(actor))return null;
        boolean porter=isPorter(actor);
        int sender=porter?-1:source(actor);
        if(porter?actor.distanceToSqr(2309.5,67,59.5)>6:sender<0||!atDesk(actor))return null;
        var book=VoyageBook.get(player.serverLevel());
        var counter=book.whiteSail;
        if(book.locked()||counter.locked()||book.parcels.carrying(player.getUUID()))return null;
        var own=counter.carried(player.getUUID());
        if(own!=null)return new Offer(Action.RETURN,own.kind(),own.serial());
        var bag=counter.waiting();
        if(bag==null||!porter&&bag.source()!=sender)return null;
        return new Offer(Action.TAKE,bag.kind(),bag.serial());
    }
    static Result reply(ServerPlayer player,Wayfarer actor,int session,long serial,Action action){
        if(actor==null||actor.conversation()!=session||serial<=0||action==null)return Result.UNAVAILABLE;
        var offer=view(player,actor);
        if(offer==null||offer.action()!=action||offer.serial()!=serial)return Result.TAKEN;
        var book=VoyageBook.get(player.serverLevel());
        boolean take=action==Action.TAKE;
        boolean success=take?book.whiteSail.take(player.getUUID(),serial):book.whiteSail.giveBack(player.getUUID(),serial);
        if(!success)return Result.TAKEN;
        book.setDirty();
        actor.endConversation();
        return take?Result.ACCEPTED:Result.RETURNED;
    }
    // Synchronise after a change of custody, login, respawn or dimension.
    // Off-world returns null without touching the overworld or its chunks.
    static Marker marker(ServerPlayer player){
        if(!eligible(player))return null;
        var book=VoyageBook.get(player.serverLevel());
        var bag=book.whiteSail.carried(player.getUUID());
        return book.locked()||bag==null?null:new Marker(bag.serial(),bag.kind(),POST);
    }
    static Result deposit(ServerPlayer player,long serial){
        if(!eligible(player)||serial<=0||player.distanceToSqr(POST.getCenter())>25)return Result.UNAVAILABLE;
        var level=player.serverLevel();
        if(level.getChunkSource().getChunk(POST.getX()>>4,POST.getZ()>>4,ChunkStatus.FULL,false)==null
                ||!level.getBlockState(POST).is(Blocks.STRIPPED_DARK_OAK_LOG)
                ||!(player.pick(5,1,false) instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK
                ||!POST.equals(hit.getBlockPos()))return Result.UNAVAILABLE;
        return pay(VoyageBook.get(level),player.getUUID(),serial);
    }
    static Result pay(VoyageBook book,UUID who,long serial){
        if(who==null||book.locked()||book.whiteSail.locked()||book.coins(who)>Long.MAX_VALUE-QuayRelay.PAYMENT)
            return Result.UNAVAILABLE;
        return book.whiteSail.complete(who,serial,()->book.credit(who,QuayRelay.PAYMENT))?Result.PAID:Result.TAKEN;
    }
}
