package cn.crownatlas;

import java.io.*;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.*;

/**
 * Optional QA source, never in the mod. Call client(mc) and server(player) at
 * tick END, beforeSave(player) while stationary before quitting, and finish()
 * after the last rejoin in the same JVM. station(player,id) is optional.
 * In a local atlas.smoke test the raw observations go to logs/watch-route-*.tsv.
 * The sequence and nano clock are shared; client and server tick numbers are not.
 * Run main with --replay <file> to recount movement from an unedited trace.
 * Counts above a threshold stay visible even when a group explains them.
 */
public final class WatchRouteCheck {
    private WatchRouteCheck(){}
    private static final String TAP="atlas_watch_route";
    private static final double STEP=.72,VERTICAL=1.15,END=.65;
    private static void log(String s){System.out.println("WATCH_"+s);}
    private static boolean same(Vec3 a,Vec3 b){
        return a!=null&&b!=null&&a.distanceToSqr(b)<=1e-12;
    }
    private record Delta(double horizontal,double vertical){
        Delta(Vec3 a,Vec3 b){this(hypot(b.x-a.x,b.z-a.z),abs(b.y-a.y));}
        boolean over(double limit){return !(horizontal<limit&&vertical<VERTICAL);}
        boolean moved(){return horizontal>0||vertical>0;}
    }

    // Keep individual actual server positions as well as each tick's net
    // displacement. Movement outside a packet prevents a "batched" verdict.
    private static final class Measures {
        Vec3 client,last,end,before;
        int clients,packets,ends,clientOver,packetOver,otherOver,endOver,batched;
        int moved,interleaved,unpaired;
        boolean extra,crossed;
        double peakClient,peakPacket,peakEnd;
        final Consumer<String> note;
        Measures(Consumer<String> note){this.note=note;}
        void join(Vec3 p){
            if(before!=null)unpaired++;
            before=client=null;last=end=p;moved=0;extra=crossed=false;
        }
        void client(Vec3 p,long seq){
            if(client!=null){
                var d=new Delta(client,p);
                peakClient=max(peakClient,d.horizontal);
                if(d.over(STEP)){
                    clientOver++;
                    note.accept("CLIENT_OVER seq="+seq+" delta="+d);
                }
            }
            clients++;client=p;
        }
        void outside(Vec3 p,long seq){
            var d=new Delta(last,p);
            if(d.moved())extra=true;
            if(d.over(STEP)){
                otherOver++;extra=true;
                note.accept("OTHER_OVER seq="+seq+" delta="+d);
            }
            last=p;
        }
        void server(Vec3 p,boolean after,long seq){
            if(!after){
                if(before!=null){unpaired++;extra=true;}
                outside(p,seq);
                before=p;crossed=false;
                return;
            }
            if(before==null){unpaired++;extra=true;outside(p,seq);return;}
            // A tick END can run between the two enqueued callbacks. Preserve
            // the whole pair even then. Neither partial tick proves batching.
            var d=new Delta(before,p);
            if(crossed)outside(p,seq);
            else if(d.moved())moved++;
            packets++;
            peakPacket=max(peakPacket,d.horizontal);
            if(d.over(STEP)){
                packetOver++;extra=true;
                note.accept("PACKET_OVER seq="+seq+" delta="+d);
            }
            last=p;before=null;crossed=false;
        }
        void end(Vec3 p,long seq){
            if(before!=null&&!crossed){interleaved++;crossed=true;}
            outside(p,seq);
            var d=new Delta(end,p);
            peakEnd=max(peakEnd,d.horizontal);
            if(d.over(END)){
                endOver++;
                boolean group=moved>=2&&!extra;
                if(group)batched++;
                note.accept("END_OVER seq="+seq+" delta="+d+" movedPackets="+moved+" batched="+group);
            }
            ends++;end=p;moved=0;extra=false;
        }
        String summary(){
            return "client="+clients+" packets="+packets+" serverEnd="+ends+
                    " peakClient="+peakClient+" peakPacket="+peakPacket+" peakEnd="+peakEnd+
                    " clientOver="+clientOver+" packetOver="+packetOver+" otherOver="+otherOver+
                    " endOver="+endOver+" batched="+batched+" unclassified="+(endOver-batched)+
                    " interleaved="+interleaved+" unpaired="+(unpaired+(before==null?0:1));
        }
    }

    // These are independent observations of a stationary map test. A drift
    // does not tell us whether the map, an input or an attacker caused it.
    private static final class Boundaries {
        Vec3 openClient,openServer,saved,expected;
        int cycles,drifts,saves,serverReloads,clientReloads,failed,incomplete;
        boolean open,drift;
        void map(boolean shown,Vec3 prev,Vec3 current,Vec3 server){
            if(shown&&!open){
                open=true;openClient=prev;openServer=server;drift=false;
            }
            if(!open)return;
            drift|=!same(openClient,current)||!same(openServer,server);
            if(!shown){
                if(openClient==null||openServer==null)incomplete++;
                else if(drift)drifts++;
                else cycles++;
                open=false;
            }
        }
        void save(Vec3 p){
            if(saved!=null)incomplete++;
            saved=p;saves++;
        }
        void rejoin(Vec3 p){
            if(open){open=false;incomplete++;}
            if(expected!=null){expected=null;incomplete++;}
            if(saved==null){incomplete++;return;}
            if(same(saved,p))serverReloads++;else failed++;
            expected=saved;saved=null;
        }
        void firstClient(Vec3 p){
            if(same(expected,p))clientReloads++;else failed++;
            expected=null;
        }
        int pending(){return incomplete+(open?1:0)+(saved!=null?1:0)+(expected!=null?1:0);}
        String summary(){
            return "stillMaps="+cycles+" mapDrifts="+drifts+" saves="+saves+
                    " serverReloads="+serverReloads+" clientReloads="+clientReloads+
                    " mismatches="+failed+" pending="+pending();
        }
    }

    // Station order refers to fixed survey gates, not to any future coach
    // fare, passenger status or stop location. Retain reverse visits.
    private record Gate(String name,Routes.Point point){}
    private static List<Gate> gates(){
        var towns=Atlas.graph.towns;
        return List.of(new Gate("GREEN_N",towns.get(0).gate(Routes.N)),
                new Gate("BIRCH_S",towns.get(1).gate(Routes.S)),
                new Gate("BIRCH_N",towns.get(1).gate(Routes.N)),
                new Gate("RED_APPROACH",towns.get(2).gate(Routes.S)),
                new Gate("RED_GATE",towns.get(2).entrance(Routes.S)));
    }
    private static final class Sequence {
        final List<Gate> gates=gates();
        int next;
        Gate at;
        String visit(Vec3 p){
            for(var gate:gates){
                var pt=gate.point;
                if(hypot(p.x-pt.x()-.5,p.z-pt.z()-.5)>4)continue;
                if(at==gate)return null;
                at=gate;
                if(next<gates.size()&&gates.get(next)==gate)next++;
                return gate.name;
            }
            at=null;
            return null;
        }
    }

    private static final class Recording {
        final UUID id;
        final Path world;
        final Measures steps=new Measures(WatchRouteCheck::log);
        final Boundaries checks=new Boundaries();
        final Sequence route=new Sequence();
        final long origin=System.nanoTime();
        BufferedWriter writer;
        // A save screen can outlive the entire integrated server. The logger
        // must not keep its level, chunks or player alive between sessions.
        WeakReference<ServerPlayer> player=new WeakReference<>(null);
        WeakReference<MinecraftServer> host=new WeakReference<>(null);
        WeakReference<ChannelInboundHandlerAdapter> tap=new WeakReference<>(null);
        long seq;
        int epoch;
        boolean raw;
        Recording(ServerPlayer p){
            id=p.getUUID();
            world=p.serverLevel().getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            try{
                Path dir=Files.createDirectories(Path.of("logs"));
                Path path=Files.createTempFile(dir,"watch-route-",".tsv");
                writer=Files.newBufferedWriter(path,StandardCharsets.UTF_8);
                writer.write("seq\telapsed_ns\tepoch\tpoint\tactor_tick\tgame_time\tx\ty\tz\tchart\triding\tnote\n");
                raw=true;
                log("FILE "+path.getFileName());
            }catch(IOException ex){failed(ex);}
        }
        void failed(IOException ex){
            raw=false;log("FILE_ERROR "+ex.getClass().getSimpleName());
        }
        void row(String type,Player p,String note){
            seq++;
            if(!raw)return;
            try{
                var v=p.position();
                writer.write(seq+"\t"+(System.nanoTime()-origin)+"\t"+epoch+"\t"+type+"\t"+
                        p.tickCount+"\t"+p.level().getGameTime()+"\t"+v.x+"\t"+v.y+"\t"+v.z+"\t"+
                        checks.open+"\t"+p.isPassenger()+"\t"+note+"\n");
                if(seq%512==0||type.equals("SAVE")||type.equals("JOIN"))writer.flush();
            }catch(IOException ex){failed(ex);}
        }
        void connect(ServerPlayer p){
            detach();
            var handler=p.connection;
            var conn=handler.connection;
            var server=p.serverLevel().getServer();
            if(epoch>0)checks.rejoin(p.position());
            epoch++;player=new WeakReference<>(p);host=new WeakReference<>(server);
            steps.join(p.position());
            row("JOIN",p,"");
            log("JOIN epoch="+epoch+" feet="+p.position()+" "+checks.summary());
            var pipe=conn.channel().pipeline();
            var where=pipe.context(conn);
            if(where==null||pipe.context(TAP)!=null){
                checks.incomplete++;log("NO_TAP epoch="+epoch);return;
            }
            // Same FIFO boundaries as AtlasSmokeRye. Look only at actual
            // positions on the local server thread, not movement requests.
            var observer=new ChannelInboundHandlerAdapter(){
                @Override public void channelRead(ChannelHandlerContext ctx,Object msg)throws Exception{
                    if(msg instanceof ServerboundMovePlayerPacket move&&move.hasPosition()){
                        server.execute(()->edge(Recording.this,p,false));
                        ctx.fireChannelRead(msg);
                        server.execute(()->edge(Recording.this,p,true));
                    }else ctx.fireChannelRead(msg);
                }
            };
            pipe.addBefore(where.name(),TAP,observer);
            tap=new WeakReference<>(observer);
        }
        void detach(){
            var observed=player.get();
            var listener=tap.get();
            tap.clear();
            if(observed==null||listener==null||observed.connection==null)return;
            var channel=observed.connection.connection.channel();
            if(channel!=null&&channel.pipeline().context(listener)!=null)channel.pipeline().remove(listener);
        }
        void close(){
            detach();
            try{
                if(writer!=null)writer.close();
            }catch(IOException ex){failed(ex);}
            log("DONE rows="+seq+" raw="+raw+" epochs="+epoch+" "+steps.summary()+" "+
                    checks.summary()+" forward="+route.next+"/"+route.gates.size());
        }
        void boundary(ServerPlayer p,String type){
            if(checks.open&&!same(checks.openServer,p.position()))checks.drift=true;
            row(type,p,"");
            if(type.equals("END")){
                steps.end(p.position(),seq);
                var gate=route.visit(p.position());
                if(gate!=null)mark(p,gate);
            }else steps.server(p.position(),type.equals("AFTER"),seq);
        }
        void mark(ServerPlayer p,String id){
            row("STATION",p,id);
            log("STATION epoch="+epoch+" seq="+seq+" id="+id+" feet="+p.position());
        }
    }
    private static Recording active;
    private static synchronized void edge(Recording r,ServerPlayer p,boolean after){
        if(active==r&&r.player.get()==p&&p.connection.player==p)r.boundary(p,after?"AFTER":"BEFORE");
    }
    private static boolean local(ServerPlayer p){
        if(!Boolean.getBoolean("atlas.smoke")||p==null||p.connection==null||
                !p.connection.connection.isMemoryConnection())return false;
        var level=p.serverLevel();
        var server=level.getServer();
        return server.isSameThread()&&server.isSingleplayerOwner(p.getGameProfile())&&
                level.dimension()==Level.OVERWORLD&&level.getChunkSource().getGenerator() instanceof MapGenerator;
    }

    public static synchronized void server(ServerPlayer p){
        if(!local(p))return;
        if(active==null)active=new Recording(p);
        if(active.player.get()!=p){
            if(!active.id.equals(p.getUUID())||
                    !active.world.equals(p.serverLevel().getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize())){
                log("NEW_WORLD prior run closed");
                active.close();active=new Recording(p);
            }
            active.connect(p);
        }
        active.boundary(p,"END");
    }
    public static synchronized void client(Minecraft mc){
        var r=active;
        if(r==null||!mc.isSameThread()||!mc.isLocalServer()||mc.player==null||
                mc.getSingleplayerServer()==null||mc.getSingleplayerServer()!=r.host.get()||
                !r.id.equals(mc.player.getUUID())||mc.player.level().dimension()!=Level.OVERWORLD)return;
        var c=r.checks;
        var pos=mc.player.position();
        if(c.expected!=null){
            c.firstClient(pos);
            r.row("CLIENT_JOIN",mc.player,"");
            log("CLIENT_JOIN epoch="+r.epoch+" feet="+pos+" "+c.summary());
        }
        boolean was=c.open;
        c.map(mc.screen instanceof ChartScreen,r.steps.client,pos,r.steps.last);
        if(was!=c.open){
            String tag=c.open?"MAP_OPEN":"MAP_CLOSE";
            r.row(tag,mc.player,"");
            log(tag+" epoch="+r.epoch+" feet="+pos+" "+c.summary());
        }
        r.row("CLIENT",mc.player,"");
        r.steps.client(pos,r.seq);
    }
    public static synchronized void beforeSave(ServerPlayer p){
        if(!local(p)||active==null||active.player.get()!=p)return;
        active.checks.save(p.position());
        active.row("SAVE",p,"");
        log("SAVE epoch="+active.epoch+" feet="+p.position());
    }
    public static synchronized void station(ServerPlayer p,String id){
        if(!local(p)||active==null||active.player.get()!=p)return;
        active.mark(p,"QA:"+id.replaceAll("[\\r\\n\\t]"," "));
    }
    public static synchronized void finish(){
        var r=active;active=null;
        if(r==null){log("MISSING no local session");return;}
        r.close();
    }

    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static void replay(Path file)throws IOException{
        var m=new Measures(WatchRouteCheck::log);
        int epoch=0;
        long n=0;
        try(var in=Files.newBufferedReader(file,StandardCharsets.UTF_8)){
            check(("seq\telapsed_ns\tepoch\tpoint\tactor_tick\tgame_time\tx\ty\tz\tchart\triding\tnote")
                    .equals(in.readLine()),"unknown trace header");
            for(String line;(line=in.readLine())!=null;){
                var cols=line.split("\t",-1);
                check(cols.length==12&&Long.parseLong(cols[0])==++n,"trace sequence "+n);
                var p=new Vec3(Double.parseDouble(cols[6]),Double.parseDouble(cols[7]),Double.parseDouble(cols[8]));
                check(Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z),"non-finite position "+n);
                var type=cols[3];
                if(type.equals("JOIN"))epoch++;
                check(epoch>0&&Integer.parseInt(cols[2])==epoch,"trace session "+n);
                switch(type){
                    case "JOIN" -> m.join(p);
                    case "CLIENT" -> m.client(p,n);
                    case "BEFORE","AFTER" -> m.server(p,type.equals("AFTER"),n);
                    case "END" -> m.end(p,n);
                    case "MAP_OPEN","MAP_CLOSE","SAVE","STATION","CLIENT_JOIN" -> {}
                    default -> throw new IOException("unknown observation at "+n);
                }
            }
        }
        log("REPLAY rows="+n+" epochs="+epoch+" "+m.summary());
        check(m.clients>0&&m.ends>0&&m.unpaired==0&&m.before==null,"incomplete movement recording");
    }
    public static void main(String[] args)throws IOException{
        if(args.length!=0){
            check(args.length==2&&args[0].equals("--replay"),"use --replay <file>");
            replay(Path.of(args[1]));
            return;
        }
        var o=Vec3.ZERO;
        var notes=new ArrayList<String>();
        var m=new Measures(notes::add);
        for(double limit:new double[]{STEP,END}){
            check(!new Delta(nextDown(limit),0).over(limit),"below horizontal");
            check(new Delta(limit,0).over(limit),"horizontal equality");
            check(new Delta(nextUp(limit),0).over(limit),"above horizontal");
        }
        check(!new Delta(0,nextDown(VERTICAL)).over(STEP),"below vertical");
        check(new Delta(o,new Vec3(0,-VERTICAL,0)).over(STEP),"negative equality");
        check(new Delta(0,nextUp(VERTICAL)).over(STEP),"above vertical");
        check(new Delta(Double.NaN,0).over(STEP),"non-finite");
        m.join(o);
        for(int i=0;i<4;i++){
            m.server(new Vec3(i*.25,0,0),false,2L*i);
            m.server(new Vec3((i+1)*.25,0,0),true,2L*i+1);
        }
        m.end(new Vec3(1,0,0),8);
        check(m.endOver==1&&m.batched==1&&m.packetOver==0&&m.peakPacket==.25,"four moves");
        m.server(new Vec3(1,0,0),false,9);
        m.server(new Vec3(2,0,0),true,10);
        m.end(new Vec3(2,0,0),11);
        m.end(new Vec3(3,0,0),12);
        check(m.batched==1&&m.endOver==3&&m.packetOver==1&&m.otherOver==1,"real discontinuity");
        m.client(o,12);m.client(new Vec3(.72,0,0),13);
        m.join(new Vec3(12,0,0));m.client(new Vec3(12,0,0),14);
        check(m.clientOver==1,"client continuity");
        var cross=new Measures(notes::add);
        cross.join(o);
        cross.server(o,false,1);
        cross.end(new Vec3(.4,0,0),2);
        cross.server(new Vec3(.8,0,0),true,3);
        cross.end(new Vec3(.8,0,0),4);
        check(cross.packetOver==1&&cross.peakPacket==.8&&cross.endOver==0&&cross.interleaved==1
                &&cross.unpaired==0,"END must not split a packet below the threshold");
        cross.server(o,true,5);
        cross.server(o,false,6);
        cross.join(o);
        check(cross.unpaired==2&&cross.before==null,"missing edges across sessions");
        var b=new Boundaries();
        b.map(true,o,o,o);b.map(true,o,o,o);b.map(false,o,o,o);
        check(b.cycles==1&&b.pending()==0,"held chart");
        var moved=new Vec3(.01,0,0);
        b.map(true,o,moved,o);b.map(false,moved,o,o);
        b.map(true,o,o,moved);b.map(false,o,o,o);
        check(b.drifts==2,"map moved then returned");
        b.save(o);b.rejoin(o);b.firstClient(o);
        check(b.serverReloads==1&&b.clientReloads==1&&b.pending()==0,"rejoin");
        b.save(o);b.rejoin(moved);b.firstClient(moved);
        check(b.failed==2&&b.pending()==0,"drift on reload");
        b.rejoin(o);b.save(o);b.save(o);
        check(b.pending()==3,"no save, repeated save and missing reload");
        var route=new Sequence();
        check(route.visit(new Vec3(-87.5,0,-869.5)).equals("BIRCH_N")&&route.next==0,"skipped stop");
        for(var gate:route.gates){
            var p=new Vec3(gate.point.x()+.5,100,gate.point.z()+.5);
            check(gate.name.equals(route.visit(p))&&route.visit(p)==null,"stop "+gate.name);
        }
        check(route.next==5,"forward order");
        log("SELFTEST_OK synthetic=true clientAndServer=false");
    }
}
