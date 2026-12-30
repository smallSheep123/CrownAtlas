package cn.crownatlas;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** The client only displays a sample. No packet can buy a rank, restore
 * stamina, nominate a target or award damage. */
final class RoadPulse {
    private RoadPulse(){}
    record Sample(int id,UUID owner,int points,int rank,boolean tired){}
    private static SimpleChannel channel;
    private static Sample visible;
    static Component msg(String key,Object...args){
        return Component.translatable("journey.crownatlas.grit."+key,args);
    }
    static void register(SimpleChannel wire){
        channel=wire;
        wire.registerMessage(14,Sample.class,(m,b)->b.writeVarInt(m.id).writeUUID(m.owner)
                .writeByte(m.points).writeByte(m.rank).writeBoolean(m.tired),
                b->new Sample(b.readVarInt(),b.readUUID(),b.readByte(),b.readUnsignedByte(),b.readBoolean()),
                (m,s)->{
                    var ctx=s.get();ctx.enqueueWork(()->EscortClient.pulse(m));ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void send(ServerPlayer p,int stamina,int rank,boolean exhausted){
        channel.send(PacketDistributor.PLAYER.with(()->p),new Sample(p.getId(),p.getUUID(),stamina,rank,exhausted));
    }
    static void gain(ServerPlayer p,int rank){
        p.displayClientMessage(msg("raise",rank),false);
    }
    // The render thread is the only writer, including on integrated servers.
    static void show(Sample sample){visible=sample==null||sample.points<0?null:sample;}
    static int meter(){return visible==null?-1:visible.points;}
    static boolean low(){return visible!=null&&visible.tired;}
}
