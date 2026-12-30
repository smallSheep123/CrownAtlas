package cn.crownatlas;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;

/** Reuse the authenticated voyage channel. No client-provided progress or pay. */
final class CrewPacket {
    private CrewPacket(){}
    private static SimpleChannel channel;
    record Join(int entity,UUID ship,long revision,ShipWatch.Task task,int leg,long since){}
    static void register(SimpleChannel wire){
        channel=wire;
        wire.registerMessage(3,Join.class,(m,b)->{
            b.writeVarInt(m.entity).writeUUID(m.ship).writeVarLong(m.revision).writeEnum(m.task);
            b.writeByte(m.leg);b.writeVarLong(m.since);
        },b->new Join(b.readVarInt(),b.readUUID(),b.readVarLong(),b.readEnum(ShipWatch.Task.class),
                b.readUnsignedByte(),b.readVarLong()),(m,s)->{
            var ctx=s.get();
            var p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->handle(p,m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    private static void handle(ServerPlayer p,Join msg){
        var l=p.serverLevel();
        if(!(l.getChunkSource().getGenerator() instanceof MapGenerator)
                ||!(l.getEntity(msg.entity) instanceof Windship ship)||ship.isRemoved()
                ||!msg.ship.equals(ship.getUUID())||p.distanceToSqr(ship)>17*17)return;
        var book=VoyageBook.get(l);
        var v=book.find(msg.ship);
        if(!book.locked()&&v!=null&&msg.revision==v.revision&&
                v.assist.start(v,ship,p,msg.task,msg.leg,msg.since))
            Voyages.workerUpdate(p,ship,v,book);
    }
    static void request(SailState state){
        var w=state.help();
        channel.sendToServer(new Join(state.entity(),state.ship(),state.revision(),w.task(),w.leg(),w.since()));
    }
}
