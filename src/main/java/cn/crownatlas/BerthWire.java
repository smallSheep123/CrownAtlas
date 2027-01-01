package cn.crownatlas;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** A receipt for the server's single, validated move. The client can only
 * acknowledge that its own feet are standing on the same deck again. */
final class BerthWire {
    private BerthWire(){}
    private static SimpleChannel channel;
    record Dawn(UUID owner,UUID ship,long run,double x,double y,double z,PassengerPlan.Stop stop,int ticks,
                int entity,double hullX,double hullZ,float yaw,int side){}
    private record Seen(UUID ship,long run){}
    static void register(SimpleChannel wire){
        channel=wire;
        wire.registerMessage(11,Dawn.class,(m,b)->{
            b.writeUUID(m.owner).writeUUID(m.ship).writeVarLong(m.run);
            b.writeDouble(m.x).writeDouble(m.y).writeDouble(m.z);
            b.writeEnum(m.stop);b.writeVarInt(m.ticks);
            b.writeVarInt(m.entity).writeDouble(m.hullX).writeDouble(m.hullZ).writeFloat(m.yaw).writeByte(m.side);
        },b->new Dawn(b.readUUID(),b.readUUID(),b.readVarLong(),b.readDouble(),b.readDouble(),b.readDouble(),
                b.readEnum(PassengerPlan.Stop.class),b.readVarInt(),b.readVarInt(),b.readDouble(),b.readDouble(),
                b.readFloat(),b.readByte()),(m,s)->{
                    var ctx=s.get();
                    ctx.enqueueWork(()->DeckReturn.beginTravel(m));ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        wire.registerMessage(12,Seen.class,(m,b)->b.writeUUID(m.ship).writeVarLong(m.run),
                b->new Seen(b.readUUID(),b.readVarLong()),(m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->{
                        var level=p.serverLevel();
                        if(p.isAlive()&&BerthPassage.privateTrip(p)&&
                                level.getChunkSource().getGenerator() instanceof MapGenerator)
                            VoyageBook.get(level).rest.seen(p,m.ship,m.run);
                    });
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void wake(ServerPlayer p,Windship hull,ShipRecord ship,PassengerPlan.Stop stop,int ticks){
        channel.send(PacketDistributor.PLAYER.with(()->p),new Dawn(p.getUUID(),ship.id,ship.run,
                p.getX(),p.getY(),p.getZ(),stop,ticks,hull.getId(),ship.course.x(),ship.course.z(),ship.course.yaw(),hull.openSide()));
    }
    static void seen(Dawn m){channel.sendToServer(new Seen(m.ship,m.run));}
    // Voyage runs are non-negative. A river crossing never acknowledges
    // somebody else's paid ocean passage or creates an ocean contract.
    static final long RIVER=-77,SPAN=-87;
    static void river(ServerPlayer p,Windship hull,boolean approach,int ticks){
        channel.send(PacketDistributor.PLAYER.with(()->p),new Dawn(p.getUUID(),hull.getUUID(),hull.span()?SPAN:RIVER,
                p.getX(),p.getY(),p.getZ(),approach?PassengerPlan.Stop.PORT:PassengerPlan.Stop.SIGHT,
                ticks,hull.getId(),hull.getX(),hull.getZ(),hull.getYRot(),0));
    }
}
