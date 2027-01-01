package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.Level;

/** A short-range view of the existing bonded goods, not an ItemStack
 * container. UI choices identify one bale; no balance or item crosses in. */
final class SaddleFreight {
    private SaddleFreight(){}
    enum Result { MOVED,FULL,STALE,AWAY,LOCKED }
    record View(UUID owner,UUID horse,int actor,long revision,int handSlots,
                List<Freight.Bale> hand,List<Freight.Bale> cargo,int feed,int iron){
        View {
            hand=List.copyOf(hand);cargo=List.copyOf(cargo);
            if(feed<0||feed>1||iron<0||iron>2||feed+iron>2)
                throw new IllegalArgumentException("invalid horse load");
        }
        View(UUID owner,UUID horse,int actor,long revision,int handSlots,List<Freight.Bale> hand,List<Freight.Bale> cargo){
            this(owner,horse,actor,revision,handSlots,hand,cargo,0,0);
        }
        int used(){return cargo.size()+feed+iron;}
    }
    static int handSlots(VoyageBook book,UUID who){
        return book.rations.ticket(who)==null&&!book.parcels.carrying(who)?2:1;
    }
    static boolean near(double square){return square>=0&&square<=25;}
    private static boolean local(ServerPlayer p,Horse h){
        var level=p.serverLevel();
        if(h==null||h.level()!=level||level.dimension()!=Level.OVERWORLD||
                !(level.getChunkSource().getGenerator() instanceof MapGenerator)||
                !level.getServer().isSameThread()||!RoadCamp.single(level)||
                !p.isAlive()||p.isRemoved()||p.isSpectator()||p.isCreative()||p.hasDisconnected()||
                p.isPassenger()||p.isSleeping()||p.isVehicle()||!h.isAlive()||h.isRemoved()||
                h.isPassenger()||h.isVehicle()||!near(p.distanceToSqr(h))||
                level.getEntity(p.getUUID())!=p||level.getEntity(h.getUUID())!=h||
                !level.isPositionEntityTicking(h.blockPosition()))return false;
        return loaded(level,p,h)&&p.hasLineOfSight(h)&&h.hasLineOfSight(p)&&SaddleYard.owned(p.getUUID(),h);
    }
    // At a four-chunk corner the sight ray can touch a third chunk.
    private static boolean loaded(ServerLevel level,ServerPlayer p,Horse h){
        int x1=p.getBlockX()>>4,x2=h.getBlockX()>>4,z1=p.getBlockZ()>>4,z2=h.getBlockZ()>>4;
        for(int x=Math.min(x1,x2);x<=Math.max(x1,x2);x++)
            for(int z=Math.min(z1,z2);z<=Math.max(z1,z2);z++)
                if(!level.getChunkSource().hasChunk(x,z))return false;
        return true;
    }
    static View inspect(ServerPlayer p,Horse h){
        if(p==null||!local(p,h))return null;
        var book=VoyageBook.get(p.serverLevel());
        if(book.locked()||book.assigned(p))return null;
        var owner=p.getUUID();var horse=h.getUUID();var f=book.market();
        int feed=book.land.carryingFeed(horse)?1:0,land=book.land.count(horse);
        if(land<feed||land+f.pack(horse).size()>2)return null;
        return new View(owner,horse,h.getId(),f.revision,handSlots(book,owner),f.pack(owner),f.pack(horse),
                feed,land-feed);
    }
    static Result move(ServerPlayer p,UUID horse,long revision,long serial,boolean load){
        if(p==null||horse==null||!p.serverLevel().getServer().isSameThread()||
                !(p.serverLevel().getEntity(horse) instanceof Horse h)||!local(p,h))return Result.AWAY;
        var book=VoyageBook.get(p.serverLevel());
        var result=book.moveMountCargo(p.getUUID(),horse,revision,serial,load);
        if(result==Result.MOVED)FreightWire.sync(p);
        return result;
    }
}
