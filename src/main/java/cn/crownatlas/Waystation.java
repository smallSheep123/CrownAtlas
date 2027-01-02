package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import static java.lang.Math.*;

/** Maps and tickets are sold by real residents. The client chooses a button,
 * not the station, destination, quoted purse, fare, position or travel time. */
final class Waystation {
    private Waystation(){}
    record Offer(long token,int actor,UUID npc,int session,int from,int to,long cash,int fare,boolean owned,boolean busy,
                 MarchWire.Offer parcel,int wool,CoachLead.Offer horse){
        Offer(long token,int actor,UUID npc,int session,int from,int to,long cash,int fare,boolean owned,boolean busy){
            this(token,actor,npc,session,from,to,cash,fare,owned,busy,null,0,CoachLead.Offer.NONE);
        }
        boolean gateFare(){
            return gateLine(from,to)&&fare>0&&fare==Waystation.fare(from,to)-1;
        }
        boolean sandFare(){
            return sandLine(from,to)&&fare>0&&fare==Waystation.fare(from,to)-1;
        }
        boolean matchesFare(int current){return to>=0&&fare>0&&fare==current;}
    }
    /** A coachman serves a directed departure. A map seller has no home
     * gate. Sort just the desk's rows, keeping the shared guide identities. */
    record Board(CoachMotion.Service here,List<CoachMotion.Service> rows){
        static Board at(int from,int to){
            var lines=CoachMotion.services(from);
            for(var s:lines)if(s.to()==to){
                if(lines.get(0)==s)return new Board(s,lines);
                var ordered=new ArrayList<>(lines);
                ordered.remove(s);ordered.add(0,s);
                return new Board(s,List.copyOf(ordered));
            }
            return new Board(null,lines);
        }
        CoachMotion.Service transfer(){
            if(here==null||rows.size()!=2)return null;
            return rows.get(1);
        }
        // Quote the connecting leg before a rider with one fare left
        // reaches Sandford. This is information only, never a through ticket.
        Component onward(){
            if(here==null||here.to()!=134)return null;
            var change=at(here.to(),here.from()).transfer();
            if(change==null)return null;
            int total=fare(here.from(),here.to())+fare(change.from(),change.to());
            return msg("coach.via",total,town(here.to()),town(change.to()));
        }
        Component advice(){
            var next=transfer();
            if(next==null)return null;
            if(next.from()==115||next.from()==123||next.from()==134||next.from()==135)
                return msg("coach.relay",msg("roads."+RegionalRoads.direction(next.dir())),
                        coachName(next.to()),fare(next.from(),next.to()));
            if(here.from()==3)return msg("coach.changeReed",town(next.to()));
            return switch(next.dir()){
                case Routes.N->msg("coach.nextNorth");
                case Routes.S->msg("coach.nextSouth");
                case Routes.W->msg("coach.crossWest",town(next.to()));
                case Routes.E->msg("coach.crossEast",town(next.to()));
                default->null;
            };
        }
    }
    private enum Request { MAP,RIDE,NEWS,SELL_WOOL,WITH_HORSE,GOLD_ARROWS }
    private record Choice(long token,Request request){}
    private record Pending(Offer offer,long expires,SandWagon.Pick wool,CoachLead.Quote lead,GoldArrows.Quote arrows){}
    private record Post(int from,int to,double x,double y,double z,float yaw){
        String key(){return id(from,to);}
        boolean local(Wayfarer actor){
            return actor.identity().equals(key())&&actor.distanceToSqr(x,y,z)<25;
        }
    }
    private static final Map<ServerPlayer,Pending> pending=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<String,UUID>> attendance=new WeakHashMap<>();
    private static SimpleChannel wire;
    static Component msg(String key,Object... args){return Component.translatable("journey.crownatlas."+key,args);}
    static Component town(int id){return Component.translatable("chart.crownatlas.site."+id);}
    // The road table names towns. A ticket for Spindle actually ends at
    // the turn to the packet landing, several hundred metres outside it.
    static Component coachName(int id){return id==107?msg("coach.spindleQuay"):town(id);}
    static int fare(int from,int to){
        // Only the two long legs through Sandford share the relay rate.
        // Return services use the same survey and the same tariff.
        int unit=from==134||to==134?800:600;
        return (CoachMotion.metres(from,to)+unit-1)/unit;
    }
    static boolean gateLine(int from,int to){return from==3&&to==158||from==158&&to==3;}
    // Always begin with the public fare. A ticket cannot compound a previous
    // concession, and a stale truce on the last server tick grants nothing.
    static int quote(int from,int to,ReedFront front,UUID who,long now){
        int base=fare(from,to);
        if(!gateLine(from,to)||base<=1||front==null||front.locked()||!Freight.carrier(who)||
                front.phase()!=Phase.TRUCE||front.remaining(now)==0)return base;
        var service=front.service(who,front.owner());
        return service.rank().regular()&&!service.muster().held()&&service.banner()==front.owner()?base-1:base;
    }
    static boolean sandLine(int from,int to){return from==134&&(to==123||to==135);}
    static int sandQuote(int from,int to,SandFront front,long now){
        int base=fare(from,to);
        if(!sandLine(from,to)||base<=1||front==null||front.locked()||
                front.phase()!=Phase.TRUCE||front.remaining(now)<=0)return base;
        return front.agreed()||front.owner()==(to==123?1:2)?base-1:base;
    }
    private static int quote(ServerPlayer p,int from,int to){
        var level=p.serverLevel();
        if((!gateLine(from,to)&&!sandLine(from,to))||level.dimension()!=Level.OVERWORLD||!RoadCamp.single(level)||
                level.players().get(0)!=p)return fare(from,to);
        if(sandLine(from,to))return sandQuote(from,to,SandFront.get(level),level.getGameTime());
        return quote(from,to,ReedFront.get(level),p.getUUID(),level.getGameTime());
    }
    static String id(int from,int to){return to<0?"roads/"+from:"coach/"+from+"/"+to;}
    static boolean is(String id){return id.startsWith("roads/")||id.startsWith("coach/");}
    static Component label(String id){return msg(id.startsWith("coach/")?"coach.driver":"roads.seller");}
    private static Post coach(int from,int to){
        var s=CoachMotion.station(from,to);
        if(s==null)return null;
        double a=toRadians(s.yaw());
        return new Post(from,to,s.x()+cos(a)*2.5,s.y(),s.z()+sin(a)*2.5,s.yaw()+90);
    }
    private static Post maps(Routes.Town t){
        var p=WaystationSites.primary(t);
        return new Post(t.id(),-1,p.x(),p.y(),p.z(),p.yaw());
    }
    private static final class Stops {
        static final List<Post> coaches=CoachMotion.services().stream().map(s->coach(s.from(),s.to()))
                .filter(Objects::nonNull).toList();
        static final Map<String,Post> catalog=directory();
        static Map<String,Post> directory(){
            Map<String,Post> result=new HashMap<>();
            for(var t:Atlas.graph.towns){var p=maps(t);result.put(p.key(),p);}
            for(var p:coaches)result.put(p.key(),p);
            return Map.copyOf(result);
        }
    }
    static void tick(ServerLevel level){
        if(!level.players().isEmpty()&&level.getGameTime()%10!=0)return;
        var old=attendance.remove(level);
        if(old==null)old=new HashMap<>();
        Map<String,UUID> next=new HashMap<>();
        for(var p:level.players()){
            if(p.isSpectator()||!p.isAlive())continue;
            if(!p.getPersistentData().getBoolean("crownatlas:chartNotice")&&p.tickCount>30){
                p.getPersistentData().putBoolean("crownatlas:chartNotice",true);
                tell(p,"roads.hint",Component.keybind("chart.crownatlas.key"),Component.keybind("journey.crownatlas.royal.mapToggle"));
                if(p.distanceToSqr(.5,84,64.5)<65*65)tell(p,"roads.hintTown");
            }
            for(var t:Atlas.tile(p.getBlockX(),p.getBlockZ()).towns){
                if(abs(p.getX()-t.x())>68||abs(p.getZ()-t.z())>103)continue;
                attend(p,Stops.catalog.get(id(t.id(),-1)),old,next);
            }
            for(var stop:Stops.coaches)attend(p,stop,old,next);
        }
        for(var entry:old.entrySet()){
            if(level.getEntity(entry.getValue()) instanceof Wayfarer w&&w.identity().equals(entry.getKey()))w.discard();
        }
        if(!next.isEmpty())attendance.put(level,next);
    }
    private static void attend(ServerPlayer p,Post s,Map<String,UUID> old,Map<String,UUID> next){
        if(p.distanceToSqr(s.x,s.y,s.z)>56*56)return;
        String key=s.key();
        if(next.containsKey(key))return;
        var l=p.serverLevel();
        if(!l.isPositionEntityTicking(BlockPos.containing(s.x,s.y,s.z)))return;
        UUID uuid=old.getOrDefault(key,Wayfarer.stableId(l,key));
        Wayfarer w;
        if(l.getEntity(uuid) instanceof Wayfarer existing&&existing.isAlive()&&existing.identity().equals(key)){
            w=existing;
        }else{
            Vec3 foot=find(l,s);
            if(foot==null)return;
            w=Wayfarer.create(l,Wayfarer.Role.COURIER,key);
            w.moveTo(foot.x,foot.y,foot.z,s.yaw,0);
            w.setYBodyRot(s.yaw);w.setYHeadRot(s.yaw);
            w.setInvulnerable(true);w.setCustomNameVisible(true);
            w.setActivity(Wayfarer.Activity.WORK);
            if(!l.noCollision(w,w.getBoundingBox())||!l.addFreshEntity(w))return;
        }
        old.remove(key);next.put(key,uuid);
        CounterShift.attend(w,p,s.x,s.y,s.z,s.yaw,s.from,s.to);
    }
    private static Vec3 find(ServerLevel l,Post s){
        if(s.to<0)return WaystationSites.find(l,s.from);
        // Short, loaded-column fallbacks only. Do not put a clerk on a roof.
        for(int i=0;i<9;i++){
            double offset=(i%2==1?1:-1)*((i+1)/2);
            double a=toRadians(s.yaw);
            double x=s.x+offset*cos(a),z=s.z+offset*sin(a);
            if(!l.isPositionEntityTicking(BlockPos.containing(x,s.y,z)))continue;
            var spot=StreetLifeGround.footing(l,x,s.y,z);
            if(spot!=null)return spot;
        }
        return null;
    }
    static void register(SimpleChannel channel){
        wire=channel;
        wire.registerMessage(15,Offer.class,(m,b)->{
            b.writeLong(m.token);b.writeVarInt(m.actor);b.writeUUID(m.npc);b.writeVarInt(m.session);
            b.writeVarInt(m.from);b.writeVarInt(m.to);b.writeVarLong(m.cash);b.writeVarInt(m.fare);
            b.writeBoolean(m.owned);b.writeBoolean(m.busy);
            b.writeNullable(m.parcel,MarchWire.Offer::write);
            b.writeVarInt(m.wool);
            b.writeEnum(m.horse);
        },b->new Offer(b.readLong(),b.readVarInt(),b.readUUID(),b.readVarInt(),b.readVarInt(),b.readVarInt(),
                b.readVarLong(),b.readVarInt(),b.readBoolean(),b.readBoolean(),b.readNullable(MarchWire.Offer::read),
                b.readVarInt(),b.readEnum(CoachLead.Offer.class)),(m,source)->{
            var ctx=source.get();ctx.enqueueWork(()->WaystationClient.open(m));ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        wire.registerMessage(16,Choice.class,(m,b)->{b.writeLong(m.token);b.writeEnum(m.request);},
                b->new Choice(b.readLong(),b.readEnum(Request.class)),(m,source)->{
                    var ctx=source.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->accept(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }
    static void choose(Offer offer,boolean ride){wire.sendToServer(new Choice(offer.token,ride?Request.RIDE:Request.MAP));}
    static void withHorse(Offer offer){wire.sendToServer(new Choice(offer.token,Request.WITH_HORSE));}
    static void ask(Offer offer){wire.sendToServer(new Choice(offer.token,Request.NEWS));}
    static void sellWool(Offer offer){wire.sendToServer(new Choice(offer.token,Request.SELL_WOOL));}
    static void buyArrows(Offer offer){wire.sendToServer(new Choice(offer.token,Request.GOLD_ARROWS));}
    static void release(ServerPlayer p){pending.remove(p);MarchWire.release(p);}
    static boolean driver(ServerPlayer p,Wayfarer actor){
        var post=Stops.catalog.get(actor.identity());
        return post!=null&&post.to>=0&&valid(p,actor,post);
    }
    private static boolean valid(ServerPlayer p,Wayfarer actor,Post post){
        var l=p.serverLevel();
        return post!=null&&p.isAlive()&&!p.isSpectator()&&!p.isRemoved()&&actor.isAlive()&&actor.level()==l&&
                l.getChunkSource().getGenerator() instanceof MapGenerator&&l.isPositionEntityTicking(actor.blockPosition())&&
                p.distanceToSqr(actor)<=25&&post.local(actor)&&actor.speakingTo(p)&&actor.hasLineOfSight(p)&&p.hasLineOfSight(actor)&&
                actor.getUUID().equals(Wayfarer.stableId(l,post.key()));
    }
    private static boolean busy(VoyageBook book,ServerPlayer p){
        var id=p.getUUID();
        return book.escorts.active(id)||book.assigned(p)||id.equals(book.packWork.helper());
    }
    static void show(ServerPlayer p,Wayfarer actor){
        var post=Stops.catalog.get(actor.identity());
        if(!valid(p,actor,post)){actor.endConversation();return;}
        var l=p.serverLevel();var book=VoyageBook.get(l);
        if(book.locked()){actor.endConversation();EscortWire.tell(p,"broken");return;}
        var wool=SandWagon.pick(p,book,post.from,post.to);
        var deed=CoachLead.serves(post.from,post.to)&&RoadCamp.single(l)?book.mounts.owned(p.getUUID()):null;
        var lead=CoachLead.quote(p,post.from,post.to,deed);
        var offer=new Offer(ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE),actor.getId(),actor.getUUID(),
                actor.conversation(),post.from,post.to,book.coins(p.getUUID()),quote(p,post.from,post.to),
                book.charts(p.getUUID()).bought(post.from),busy(book,p),MarchWire.view(p,actor),wool==null?0:wool.price(),
                CoachLead.option(post.from,post.to,deed,lead));
        pending.put(p,new Pending(offer,l.getGameTime()+880,wool,lead,GoldArrows.offer(p,book,offer)));
        wire.send(PacketDistributor.PLAYER.with(()->p),offer);
    }
    private static void tell(ServerPlayer p,String key,Object... args){p.displayClientMessage(msg(key,args),false);}
    private static void accept(ServerPlayer p,Choice choice){
        var q=pending.get(p);
        if(q==null||q.offer.token!=choice.token)return;
        release(p);
        var a=q.offer;var l=p.serverLevel();
        if(!(l.getEntity(a.actor) instanceof Wayfarer w)||!w.getUUID().equals(a.npc)||
                w.conversation()!=a.session||!w.speakingTo(p)){tell(p,"coach.invalid");return;}
        try{
            var who=p.getUUID();var book=VoyageBook.get(l);
            if(book.locked()||q.expires<l.getGameTime()||book.coins(who)!=a.cash||
                    !valid(p,w,Stops.catalog.get(id(a.from,a.to)))){tell(p,"coach.invalid");return;}
            if(choice.request==Request.NEWS){
                if(!SandDispatch.serves(a.from,a.to)){tell(p,"coach.invalid");return;}
                SandDispatch.answer(p);
                if((a.from==134||a.from==123)&&RoadCamp.single(l))WestCampaign.notice(p);
                if(a.from==134&&RoadCamp.single(l))SandWagon.notice(p,SandFront.get(l),l.getGameTime());
                WestRelay.desk(p,a.from,a.to);
                return;
            }
            if(choice.request==Request.SELL_WOOL){
                if(!SandWagon.deliver(p,book,a.from,a.to,q.wool))tell(p,"sand.wagon.stale");
                return;
            }
            if(choice.request==Request.GOLD_ARROWS){
                GoldArrows.sell(p,book,a,q.arrows);
                return;
            }
            if(choice.request==Request.MAP){
                if(a.owned||book.charts(who).bought(a.from)){tell(p,"roads.owned");return;}
                if(!SurveyMap.available(p)||SurveyMap.get(p).locked()){EscortWire.tell(p,"broken");return;}
                if(!book.buyChart(who,a.from,a.cash)){tell(p,"roads.broke");return;}
                SurveyWalk.updateSheets(p);FreightWire.sync(p);
                tell(p,"roads.stamp",Component.keybind("chart.crownatlas.key"));return;
            }
            if(a.to<0||a.fare<1){tell(p,"coach.next");return;}
            if(!a.matchesFare(quote(p,a.from,a.to))){tell(p,"coach.invalid");return;}
            if(a.busy||busy(book,p)){tell(p,"coach.busy");return;}
            boolean withHorse=choice.request==Request.WITH_HORSE;
            int charge=CoachLead.total(a.fare,withHorse);
            if(a.cash<charge){tell(p,"coach.funds");return;}
            if(!p.onGround()||p.isPassenger()||p.isShiftKeyDown()){tell(p,"coach.onFoot");return;}
            var lead=withHorse?CoachLead.prepare(p,book,a.from,a.to,q.lead):null;
            if(withHorse&&(a.horse!=CoachLead.Offer.READY||lead==null)){tell(p,"coach.horseLost");return;}
            // From here on the captured ticket is the entire charge and
            // refund, even if another banner takes the gate on the road.
            var vehicle=CoachTravel.board(p,a.from,a.to,(r,end)->{
                switch(end){
                    case ARRIVED->{
                        var parcel=a.to==158?book.parcels.quote(book,r.getUUID(),MarchDelivery.Kind.CANVAS.stall,true,l.getDayTime()):null;
                        if(parcel!=null&&parcel.action()==MarchDelivery.Action.TAKE)tell(r,"march.canvasHint");
                        else tell(r,"coach.arrived",coachName(a.to));
                        if(withHorse)tell(r,"coach.horseHere");
                        if(a.to==107)tell(r,"coach.spindleWalk");
                        if(a.from==107&&a.to==115)tell(r,"rally.west");
                        if(a.from==123&&a.to==134)tell(r,"rally.ford");
                        var advice=Board.at(a.to,a.from).advice();
                        if(advice!=null)r.displayClientMessage(advice,false);
                    }
                    case LEFT->tell(r,withHorse?"coach.horseHalt":"coach.leave");
                    case BLOCKED->{
                        if(!book.locked()&&book.coins(who)<=Long.MAX_VALUE-charge){
                            book.credit(who,charge);FreightWire.sync(r);tell(r,"coach.refund",charge);
                        }else tell(r,"coach.halt");
                    }
                    case INTERRUPTED->{}
                }
            });
            if(vehicle==null){tell(p,"coach.later");return;}
            if(withHorse)vehicle.hitch(lead);
            book.credit(who,-charge);FreightWire.sync(p);
            tell(p,"coach.receipt",charge,book.coins(who));
        }finally{w.endConversation();}
    }
}
