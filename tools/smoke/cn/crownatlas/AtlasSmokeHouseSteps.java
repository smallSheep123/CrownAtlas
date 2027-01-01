package cn.crownatlas;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;

/** Local earned-house QA only. Client and server ticks are independent.
 * Retain the fourth woodland crossing and a rolling failure window in RAM.
 * Do not write a log in the middle of a successful walk. */
final class AtlasSmokeHouseSteps {
    private static final String TAP="atlas_house_steps";
    private record Foot(long nanos,String edge,int packet,long game,int tick,Vec3 feet,boolean ground,boolean sprint){}
    private final ArrayDeque<Foot> recent=new ArrayDeque<>();
    private List<Foot> crossing,largest;
    private final long start=System.nanoTime();
    private Vec3 confirmed,client,prior,before;
    private int ends,clients,packets,releases,pending;
    private double maxEnd,maxClient,maxPacket,maxOther;
    private volatile boolean active=true;

    AtlasSmokeHouseSteps(ServerPlayer p){
        var server=p.serverLevel().getServer();
        var connection=p.connection.connection;
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&connection.isMemoryConnection()&&
                server.isSingleplayerOwner(p.getGameProfile())&&RoadCamp.single(p.serverLevel()),"not a solo survey");
        confirmed=prior=p.position();
        var pipe=connection.channel().pipeline();
        var where=pipe.context(connection);
        check(where!=null&&pipe.context(TAP)==null,"missing or duplicate house observer");
        // As in AtlasSmokeRye, observe actual server feet in FIFO order on
        // either side of the vanilla handler. Never read requested coordinates.
        pipe.addBefore(where.name(),TAP,new ChannelInboundHandlerAdapter(){
            private int serial;
            @Override public void channelRead(ChannelHandlerContext ctx,Object msg)throws Exception{
                if(active&&msg instanceof ServerboundMovePlayerPacket move&&move.hasPosition()){
                    int seq=++serial;
                    server.execute(()->edge(p,"BEFORE",seq));
                    ctx.fireChannelRead(msg);
                    server.execute(()->edge(p,"AFTER",seq));
                }else ctx.fireChannelRead(msg);
            }
        });
    }

    private void record(Player p,String edge,int packet){
        if(recent.size()==96)recent.removeFirst();
        recent.addLast(new Foot(System.nanoTime()-start,edge,packet,p.level().getGameTime(),p.tickCount,
                p.position(),p.onGround(),p.isSprinting()));
    }
    private synchronized void edge(ServerPlayer p,String edge,int id){
        if(!active)return;
        if(edge.equals("AFTER")){
            packets++;
            maxPacket=Math.max(maxPacket,p.position().distanceTo(before));
            pending=0;
        }else{
            maxOther=Math.max(maxOther,p.position().distanceTo(prior));
            if(edge.equals("BEFORE")){pending=id;before=p.position();}
        }
        prior=p.position();
        record(p,edge,id);
    }
    static boolean coast(Vec3 here,Vec3 last){
        return here.subtract(last).horizontalDistanceSqr()>=1;
    }
    // A slow render frame may deliver several walking ticks before the next server END.
    // Leave room for inertia. Only release the survey's W key for the next client tick.
    synchronized void client(Minecraft mc){
        if(!active)return;
        var p=mc.player;
        if(client!=null)maxClient=Math.max(maxClient,p.position().distanceTo(client));
        clients++;client=p.position();
        var key=mc.options.keyUp;
        boolean release=key.isDown()&&coast(client,confirmed);
        if(release){
            key.setDown(false);
            releases++;
        }
        record(p,release?"RELEASE_W":key.isDown()?"W":"IDLE",0);
    }
    synchronized void end(ServerPlayer p,Vec3 last,boolean fourth){
        if(!active)return;
        ends++;
        edge(p,"END",pending);
        confirmed=p.position();
        double net=confirmed.distanceTo(last);
        if(net>maxEnd){
            maxEnd=net;
            if(net>=1)largest=List.copyOf(recent);
        }
        if(fourth&&crossing==null&&last.x<74.3&&confirmed.x>=74.3)crossing=List.copyOf(recent);
        if(!(confirmed.distanceToSqr(last)<4)){
            dump("FAIL",List.copyOf(recent));
            log("HOUSE_STEP_FAIL "+summary()+" pending="+pending+" from="+last+" to="+confirmed);
        }
    }
    private String summary(){
        return "clients="+clients+" packets="+packets+" ends="+ends+" releaseW="+releases+" mode=pace"+
                " maxClient="+maxClient+" maxAfter="+maxPacket+" maxOther="+maxOther+" maxEnd="+maxEnd;
    }
    private static void dump(String why,List<Foot> rows){
        for(var row:rows)log("HOUSE_FOOT "+why+" "+row);
    }
    synchronized void finish(ServerPlayer p){
        active=false;
        p.connection.connection.channel().pipeline().remove(TAP);
        check(packets>0&&clients>0&&crossing!=null,"missing fourth woodland trace");
        dump("FOURTH",crossing);
        if(largest!=null)dump("LONGEST",largest);
        log("HOUSE_STEPS_OK "+summary());
    }
}
