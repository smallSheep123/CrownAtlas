package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** The landward end of the original gangway can close a lost passage.
 * Tickets belong to a live player connection. Neither a ticket nor a
 * confirmation is a saved claim or an order to move a vessel. */
final class QuayRelease {
    private QuayRelease(){}
    private static SimpleChannel wire;
    private static final Map<ServerPlayer,Ticket> offers=new WeakHashMap<>();
    static final UUID NONE=new UUID(0,0);
    record View(UUID token,UUID confirmation,int from,int to,long cash){
        boolean armed(){return !NONE.equals(confirmation);}
    }
    record Choice(UUID token,UUID proof,SailOrder action){}
    record Ticket(UUID owner,UUID hull,long run,long revision,View view){
        static Ticket offer(ShipRecord v,long cash){
            return new Ticket(v.customer,v.id,v.run,v.revision,
                    new View(UUID.randomUUID(),NONE,v.course.from(),v.course.to(),cash));
        }
        boolean matches(ShipRecord v,UUID who,long balance){
            return owner.equals(who)&&view.cash==balance&&v!=null&&hull.equals(v.id)&&v.run==run&&v.revision==revision&&
                    view.from==v.course.from()&&view.to==v.course.to()&&owner.equals(v.customer)&&idle(v);
        }
        Ticket review(Choice c){
            if(c.action!=SailOrder.OPEN||!view.token.equals(c.token)||!NONE.equals(c.proof)||view.armed())return null;
            return new Ticket(owner,hull,run,revision,
                    new View(view.token,UUID.randomUUID(),view.from,view.to,view.cash));
        }
        boolean accepts(Choice c){
            return view.armed()&&c.action==SailOrder.ABANDON&&view.token.equals(c.token)&&view.confirmation.equals(c.proof);
        }
    }

    private record Pier(double x,double z,double landward){
        static Pier at(int port){
            var gate=SailingLane.gangway(port);
            return new Pier(gate.x(),gate.z(),Math.signum(gate.x()-SailingLane.berth(port).x()));
        }
    }
    private static final Pier[] PIERS={Pier.at(4),Pier.at(5),Pier.at(6),Pier.at(7),Pier.at(8)};
    static boolean within(int port,double x,double y,double z){
        if(port<4||port>8||!(y>=66&&y<=67))return false;
        Pier pier=PIERS[port-4];
        double back=(x-pier.x)*pier.landward;
        return back>=2.5&&back<10.5&&Math.abs(z-pier.z)<1.5;
    }
    static boolean standing(Player p,int port){
        return p!=null&&p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&!p.isPassenger()&&!p.getAbilities().flying&&
                p.onGround()&&!p.isInWaterOrBubble()&&within(port,p.getX(),p.getY(),p.getZ());
    }
    static boolean idle(ShipRecord v){
        return v.onDuty()&&v.course.anchor()&&v.course.speed()==0&&v.raidState!=1&&!v.raid.underway()&&
                !v.escort.active()&&!v.line.occupied()&&!v.mooring.visible();
    }
    static boolean clear(VesselCourse c,double x,double z){
        double dx=x-c.x(),dz=z-c.z();
        return dx*dx+dz*dz>104*104;
    }
    private static boolean available(ServerPlayer p,VoyageBook book,ShipRecord v){
        var level=p.serverLevel();
        if(book.locked()||v==null||!idle(v)||!v.owns(p)||!standing(p,v.course.from())||
                level.getEntity(v.id)!=null||!book.canForfeit(p))return false;
        // A cold hull is not enough: somebody may be swimming towards it
        // before its next entity tick. Re-read real positions at confirmation.
        for(var player:level.players())if(!clear(v.course,player.getX(),player.getZ()))return false;
        var foot=BlockPos.containing(p.getX(),p.getY()-.02,p.getZ());
        var chunk=level.getChunkSource().getChunkNow(foot.getX()>>4,foot.getZ()>>4);
        if(chunk==null)return false;
        var wood=chunk.getBlockState(foot);
        return wood.is(Blocks.STRIPPED_SPRUCE_LOG)||wood.is(Blocks.SPRUCE_PLANKS)||wood.is(Blocks.OAK_PLANKS)||
                wood.is(Blocks.SPRUCE_STAIRS);
    }
    private static void send(ServerPlayer p,Ticket t){
        offers.put(p,t);
        wire.send(PacketDistributor.PLAYER.with(()->p),t.view);
    }
    private static void withdraw(ServerPlayer p){
        var old=offers.remove(p);
        if(old!=null)wire.send(PacketDistributor.PLAYER.with(()->p),new View(old.view.token,NONE,0,0,0));
    }
    private static void tick(TickEvent.PlayerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!(event.player instanceof ServerPlayer p))return;
        var old=offers.get(p);
        if(old!=null&&!standing(p,old.view.from)){withdraw(p);return;}
        if(p.tickCount%10!=0||p.getY()<66||p.getY()>67)return;
        for(int port=4;port<=8;port++)if(within(port,p.getX(),p.getY(),p.getZ())){
            if(!(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator)){withdraw(p);return;}
            var book=VoyageBook.get(p.serverLevel());
            var v=book.contract(p.getUUID());
            if(!available(p,book,v)){withdraw(p);return;}
            long money=book.coins(p.getUUID());
            if(old==null||!old.matches(v,p.getUUID(),money))send(p,Ticket.offer(v,money));
            return;
        }
    }
    static void forget(ServerPlayer p){offers.remove(p);}
    private static void answer(ServerPlayer p,Choice choice){
        var ticket=offers.get(p);
        if(ticket==null||!ticket.view.token.equals(choice.token))return;
        if(choice.action==SailOrder.CANCEL){forget(p);return;}
        if(!(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator)){withdraw(p);return;}
        var book=VoyageBook.get(p.serverLevel());
        var who=p.getUUID();
        var v=book.contract(who);
        if(!ticket.matches(v,who,book.coins(who))||!available(p,book,v)){withdraw(p);return;}
        var review=ticket.review(choice);
        if(review!=null){send(p,review);return;}
        withdraw(p);
        if(ticket.accepts(choice)&&book.endLostTrip(p.serverLevel(),who)){
            FreightWire.sync(p);
            p.displayClientMessage(SailText.get("lostContract"),true);
        }
    }
    static void request(View v,SailOrder action){
        wire.sendToServer(new Choice(v.token,v.confirmation,action));
    }
    static void register(SimpleChannel channel){
        wire=channel;
        MinecraftForge.EVENT_BUS.addListener(QuayRelease::tick);
        wire.registerMessage(7,View.class,(m,b)->b.writeUUID(m.token).writeUUID(m.confirmation)
                .writeVarInt(m.from).writeVarInt(m.to).writeVarLong(m.cash),
                b->new View(b.readUUID(),b.readUUID(),b.readVarInt(),b.readVarInt(),b.readVarLong()),(m,s)->{
                    var ctx=s.get();
                    ctx.enqueueWork(()->SailClient.quay(m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        wire.registerMessage(8,Choice.class,(m,b)->b.writeUUID(m.token).writeUUID(m.proof).writeEnum(m.action),
                b->new Choice(b.readUUID(),b.readUUID(),b.readEnum(SailOrder.class)),(m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->answer(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
}
