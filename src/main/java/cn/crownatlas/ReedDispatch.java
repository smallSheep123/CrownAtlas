package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** A private integrated game only. Sending a notice isn't proof it appeared.
 * Do no route or pack work outside a major muster or away from the spur. */
final class ReedDispatch {
    private ReedDispatch(){}
    record Letter(long token,int side,int ticks){}
    private record Receipt(long token){}
    private static SimpleChannel wire;
    private static final Map<ServerPlayer,Proof> sent=new WeakHashMap<>();

    private static final class Proof {
        final UUID batch;
        final int side;
        long token,dispatched,ack=-1,moved;
        Vec3 feet;
        boolean declined;
        Proof(UUID batch,int side){this.batch=batch;this.side=side;}
        void send(ServerPlayer p,long now,int ticks){
            token=ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE);
            dispatched=now;
            wire.send(PacketDistributor.PLAYER.with(()->p),new Letter(token,side,ticks));
        }
        boolean engaged(ServerPlayer p,long now){
            if(!declined){
                declined=true;
                moved=ack=now;
                feet=p.position();
                send(p,now,0);
            }
            // The soldier has just confirmed, and may still be reading
            // how to undo it. Losing input for good voids the refusal.
            if(now-ack>80||now-moved>300)return false;
            if(now-dispatched>=40)send(p,now,0);
            if(feet.distanceToSqr(p.position())>.5){
                moved=now;feet=p.position();
            }
            return true;
        }
    }
    static void register(SimpleChannel channel){
        wire=channel;
        wire.registerMessage(2,Letter.class,(m,b)->{b.writeLong(m.token).writeByte(m.side);b.writeVarInt(m.ticks);},
                b->new Letter(b.readLong(),b.readByte(),b.readVarInt()),(m,s)->{
                    var ctx=s.get();
                    ctx.enqueueWork(()->ReedGateClient.announce(m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        wire.registerMessage(3,Receipt.class,(m,b)->b.writeLong(m.token),b->new Receipt(b.readLong()),
                (m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->receive(p,m.token));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void seen(Letter letter){wire.sendToServer(new Receipt(letter.token));}
    private static void receive(ServerPlayer p,long token){
        var proof=sent.get(p);
        if(proof==null||proof.token!=token||token<=0)return;
        proof.token=0;
        var l=p.serverLevel();
        long now=l.getGameTime();
        if(now<proof.dispatched||now-proof.dispatched>35||!RoadCamp.single(l)||
                !(l.getChunkSource().getGenerator() instanceof MapGenerator))return;
        var f=ReedFront.get(l);
        if(!proof.batch.equals(f.batch())||f.phase()!=Phase.STANDOFF||!able(p,proof.side,true))return;
        if(proof.declined||f.summon(p.getUUID(),proof.batch,proof.side,now))proof.ack=now;
    }

    static void tick(ReedFront f,ServerPlayer p,long now){
        if(p==null)return;
        if(f.phase()!=Phase.STANDOFF){sent.remove(p);return;}
        var who=p.getUUID();var m=f.muster(who);
        var proof=sent.get(p);
        if(m.active()){
            // End the obligation rather than restarting an uncertain clock.
            boolean good=proof!=null&&proof.batch.equals(f.batch())&&proof.ack>=0&&
                    able(p,proof.side,now%20==0||f.remaining(now)<=1)&&
                    (m.stage()!=ReedMuster.Stage.REFUSED||proof.engaged(p,now)&&
                            (f.remaining(now)>0||now-proof.ack<=50&&now-proof.moved<=100));
            f.observeDuty(who,now,good);
            if(!f.muster(who).active()){
                sent.remove(p);
                p.displayClientMessage(ReedGateDesk.msg("call.excused"),false);
            }
            return;
        }
        if(m.stage()!=ReedMuster.Stage.MAJOR||f.remaining(now)<ReedMuster.MIN_NOTICE){
            if(proof!=null)sent.remove(p);
            return;
        }
        if(now%20!=0||f.allegiance(who)!=0)return;
        int side=f.service(who,1).banner();
        if(!able(p,side,true))return;
        if(proof==null||!proof.batch.equals(f.batch())){
            proof=new Proof(f.batch(),side);
            sent.put(p,proof);
        }else if(now-proof.dispatched<100)return;
        proof.send(p,now,(int)f.remaining(now));
    }
    private static boolean able(ServerPlayer p,int side,boolean route){
        var l=p.serverLevel();
        if(!p.isAlive()||p.hasDisconnected()||p.isRemoved()||p.isCreative()||p.isSpectator()||
                p.isPassenger()||p.isSleeping()||p.getAbilities().flying||p.isInWaterOrBubble()||
                p.getHealth()<p.getMaxHealth()||p.hurtTime>0||p.isOnFire()||p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)||
                Math.abs(p.getX()-1109.5)>4||p.getZ()<39||p.getZ()>82||!ReedGate.active(l))return false;
        var b=VoyageBook.get(l);
        if(ReedGateDesk.occupied(p,b)||b.whiteSail.carried(p.getUUID())!=null)return false;
        if(!route)return true;
        if(!ReedGate.intact(l)||RoadLoad.read(p,b).slowPercent()>0)return false;
        // Only the short, checked, central street is certified. A cliff,
        // liquid, loaded barrier, or unseen chunk means no liability.
        var feet=p.position();
        if(!p.onGround())return false;
        int x=p.getBlockX(),z=p.getBlockZ();
        while(true){
            var at=new BlockPos(x,ReedGate.center().getY(),z);
            if(!l.isPositionEntityTicking(at))return false;
            var next=StreetLifeGround.footing(l,x+.5,feet.y,z+.5);
            if(next==null||Math.abs(next.y-feet.y)>.61)return false;
            feet=next;
            if(x!=1109){x+=Integer.signum(1109-x);continue;}
            if(z==76)break;
            z+=Integer.signum(76-z);
        }
        return Math.abs(feet.y-ReedGate.center().getY())<=.61&&
                ReedGateDesk.clear(p,feet.add(0,1.62,0),ReedGate.post(side));
    }
}
