package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** The only client request is an optional mark in an already observed cell.
 * No screen lifecycle, camera or movement packets belong to this channel. */
final class SurveyChannel {
    private SurveyChannel(){}
    private static final SimpleChannel WIRE=NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("crownatlas:travel"),()->"6","6"::equals,"6"::equals);
    record Lore(UUID token,TrailLore book){}
    record Note(UUID token,SandIntel report){}
    record Sheets(UUID token,int[] ids){}
    record Frame(UUID token,UUID owner,ResourceLocation world,boolean start,int range,
                 BlockPos pin,int[] changes,int page,int[] swatches,int[] wake,List<SurveySites.Site> places){}
    record Mark(UUID token,BlockPos point){}

    static void register(){
        WIRE.registerMessage(4,Lore.class,(m,b)->b.writeUUID(m.token).writeNbt(m.book==null?null:m.book.write()),
                b->new Lore(b.readUUID(),TrailLore.read(b.readNbt())),(m,s)->{
                    var ctx=s.get();ctx.enqueueWork(()->ChartClient.accept(m));ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(3,Note.class,(m,b)->b.writeUUID(m.token).writeNbt(m.report.save()),
                b->new Note(b.readUUID(),SandIntel.read(b.readNbt())),(m,s)->{
                    var ctx=s.get();ctx.enqueueWork(()->ChartClient.accept(m));ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(2,Sheets.class,(m,b)->{b.writeUUID(m.token);ints(b,m.ids);},
                b->new Sheets(b.readUUID(),ints(b,RoadCharts.LIMIT)),(m,s)->{
                    var ctx=s.get();ctx.enqueueWork(()->ChartClient.accept(m));ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(0,Frame.class,SurveyChannel::write,SurveyChannel::read,(f,s)->{
            var ctx=s.get();
            ctx.enqueueWork(()->ChartClient.accept(f));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        WIRE.registerMessage(1,Mark.class,(m,b)->{
            b.writeUUID(m.token);b.writeNullable(m.point,FriendlyByteBuf::writeBlockPos);
        },b->new Mark(b.readUUID(),b.readNullable(FriendlyByteBuf::readBlockPos)),(m,s)->{
            var ctx=s.get();
            ServerPlayer p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->SurveyWalk.edit(p,m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    private static void ints(FriendlyByteBuf b,int[] v){
        b.writeVarInt(v.length);
        for(int n:v)b.writeInt(n);
    }
    private static int[] ints(FriendlyByteBuf b,int max){
        int n=b.readVarInt();
        if(n<0||n>max)throw new IllegalArgumentException("Invalid chart span");
        var a=new int[n];
        for(int i=0;i<n;i++)a[i]=b.readInt();
        return a;
    }
    private static void write(Frame m,FriendlyByteBuf b){
        b.writeUUID(m.token).writeUUID(m.owner).writeResourceLocation(m.world);
        b.writeBoolean(m.start);b.writeVarInt(m.range);
        b.writeNullable(m.pin,FriendlyByteBuf::writeBlockPos);
        ints(b,m.changes);
        b.writeInt(m.page);ints(b,m.swatches);ints(b,m.wake);
        b.writeVarInt(m.places.size());
        for(var s:m.places){
            b.writeVarInt(s.town());b.writeInt(s.x());b.writeInt(s.z());b.writeVarInt(s.type());
        }
    }
    private static Frame read(FriendlyByteBuf b){
        var id=b.readUUID();var owner=b.readUUID();var level=b.readResourceLocation();
        boolean first=b.readBoolean(); int range=b.readVarInt();
        BlockPos pin=b.readNullable(FriendlyByteBuf::readBlockPos);
        int[] delta=ints(b,SurveyWalk.BUDGET*2);
        int page=b.readInt();int[] values=ints(b,SurveySheet.COUNT);
        int[] wake=ints(b,SurveyWake.CAP);
        int n=b.readVarInt();
        if((delta.length&1)!=0||n<0||n>512||values.length!=0&&values.length!=SurveySheet.COUNT||range<0||range>160)
            throw new IllegalArgumentException("Invalid survey frame");
        var sites=new ArrayList<SurveySites.Site>(n);
        for(int i=0;i<n;i++)sites.add(new SurveySites.Site(b.readVarInt(),b.readInt(),b.readInt(),b.readVarInt()));
        return new Frame(id,owner,level,first,range,pin,delta,page,values,wake,List.copyOf(sites));
    }
    static void send(ServerPlayer p,Frame f){WIRE.send(PacketDistributor.PLAYER.with(()->p),f);}
    static void lore(ServerPlayer p,UUID token,TrailLore book){
        if(book==null||!book.bearings().isEmpty())WIRE.send(PacketDistributor.PLAYER.with(()->p),new Lore(token,book));
    }
    static void note(ServerPlayer p,UUID token,SandIntel report){
        if(report!=null&&report.heard()<=p.serverLevel().getGameTime())
            WIRE.send(PacketDistributor.PLAYER.with(()->p),new Note(token,report));
    }
    static void sheets(ServerPlayer p,UUID token,RoadCharts charts){
        WIRE.send(PacketDistributor.PLAYER.with(()->p),new Sheets(token,charts.ids()));
    }
    static void mark(UUID token,BlockPos point){WIRE.sendToServer(new Mark(token,point));}
}
