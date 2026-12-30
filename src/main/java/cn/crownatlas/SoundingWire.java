package cn.crownatlas;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** The client can ask to cast or retrieve. It never selects a position,
 * depth, advice, elapsed time, fee or an identity other than its hull. */
final class SoundingWire {
    private SoundingWire(){}
    private static SimpleChannel channel;
    enum Step { SINK, READY, RESULT, ABORT }
    private record Ask(int entity,UUID ship,long revision,long stamp){}
    record Reply(int entity,UUID ship,long stamp,Step step,int side,double x,double z,
                 int depth,Sounding.Advice advice,int ahead,boolean paid){}
    static void register(SimpleChannel wire){
        channel=wire;
        wire.registerMessage(9,Ask.class,(m,b)->b.writeVarInt(m.entity).writeUUID(m.ship)
                .writeVarLong(m.revision).writeVarLong(m.stamp),
                b->new Ask(b.readVarInt(),b.readUUID(),b.readVarLong(),b.readVarLong()),(m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->receive(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        wire.registerMessage(10,Reply.class,(m,b)->{
            b.writeVarInt(m.entity).writeUUID(m.ship).writeVarLong(m.stamp).writeEnum(m.step);
            b.writeByte(m.side).writeDouble(m.x).writeDouble(m.z).writeByte(m.depth);
            b.writeEnum(m.advice);
            b.writeByte(m.ahead).writeBoolean(m.paid);
        },b->new Reply(b.readVarInt(),b.readUUID(),b.readVarLong(),b.readEnum(Step.class),b.readByte(),
                b.readDouble(),b.readDouble(),b.readUnsignedByte(),b.readEnum(Sounding.Advice.class),
                b.readUnsignedByte(),b.readBoolean()),(m,s)->{
                    var ctx=s.get();ctx.enqueueWork(()->SoundingClient.accept(m));ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    private static void receive(ServerPlayer p,Ask m){
        var level=p.serverLevel();
        if(m.stamp<0||!(level.getChunkSource().getGenerator() instanceof MapGenerator)||
                !(level.getEntity(m.entity) instanceof Windship ship)||ship.isRemoved()||
                !m.ship.equals(ship.getUUID())||p.distanceToSqr(ship)>16*16)return;
        var book=VoyageBook.get(level);
        var v=book.find(m.ship);
        if(!book.locked()&&v!=null&&v.revision==m.revision&&v.owns(p))
            v.sounding.use(p,ship,v,book,m.stamp);
    }
    static void request(SailState state,long stamp){
        channel.sendToServer(new Ask(state.entity(),state.ship(),state.revision(),stamp));
    }
    static void update(ServerPlayer p,Windship ship,long stamp,Step step,Sounding.Lead line,Sounding.Reading reading,boolean paid){
        channel.send(PacketDistributor.PLAYER.with(()->p),new Reply(ship.getId(),ship.getUUID(),stamp,step,
                line==null?0:line.side(),line==null?0:line.x(),line==null?0:line.z(),
                reading==null?0:reading.depth(),reading==null?Sounding.Advice.DEEP:reading.advice(),
                reading==null?0:reading.ahead(),paid));
    }
}
