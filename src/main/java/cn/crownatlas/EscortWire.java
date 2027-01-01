package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.EscortLedger.*;

/** One-use choices, scoped to a connection and a live conversation.
 * Clients do not select an account, item price, actor, outcome or position. */
final class EscortWire {
    private EscortWire(){}
    private record Inspect(){}
    private record Choose(long token,Act act,int index){}
    record View(long token,int actor,UUID npc,int session,Place place,long cash,int cost,int tomorrow,
                long day,Company team,Component message,CarrierDesk.Page cargo,int skill,int camp,
                int salvage,int resale,RoadLoad.View load,boolean following,boolean mayCall,int gathered,boolean tracks){}
    private record Quote(long token,int actor,UUID npc,int session,Place place,long revision,
                         long cash,int cost,long day,long until,RoadSpoils claim,boolean wild,RoadResale buyback,
                         boolean following,boolean mayCall,BridgeWarning.Offer warning){}
    record Hint(Stage stage,boolean waiting,boolean paused,int distance,int hp,int count,int morale){}
    private static final Map<ServerPlayer,Quote> prompts=new WeakHashMap<>();
    private static final Map<ServerPlayer,Long> asked=new WeakHashMap<>();
    private static SimpleChannel wire;
    static Component msg(String name,Object...args){return Component.translatable("journey.crownatlas.roadJob."+name,args);}
    static Component key(){return Component.keybind("journey.crownatlas.roadJob.key");}
    static void tell(ServerPlayer p,String id,Object...args){p.displayClientMessage(msg(id,args),false);}
    static void register(SimpleChannel shared){
        wire=shared;
        wire.registerMessage(10,Inspect.class,(m,b)->{},b->new Inspect(),(m,s)->{
            var ctx=s.get();var p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->{
                if(!present(p))return;
                long t=p.serverLevel().getGameTime();
                if(t<asked.getOrDefault(p,0L))return;
                asked.put(p,t+3);
                show(p,null,null);
            });
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        wire.registerMessage(11,Choose.class,(m,b)->{b.writeLong(m.token);b.writeEnum(m.act).writeByte(m.index);},
                b->new Choose(b.readLong(),b.readEnum(Act.class),b.readUnsignedByte()),(m,s)->{
                    var ctx=s.get();var p=ctx.getSender();
                    if(p!=null)ctx.enqueueWork(()->accept(p,m));
                    ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        wire.registerMessage(12,View.class,EscortWire::write,EscortWire::read,(m,s)->{
            var ctx=s.get();ctx.enqueueWork(()->EscortClient.open(m));ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        wire.registerMessage(13,Hint.class,(m,b)->{
                    b.writeEnum(m.stage).writeBoolean(m.waiting).writeBoolean(m.paused);
                    b.writeVarInt(m.distance).writeByte(m.hp).writeByte(m.count).writeByte(m.morale);
                },
                b->new Hint(b.readEnum(Stage.class),b.readBoolean(),b.readBoolean(),b.readVarInt(),
                        b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte()),(m,s)->{
                    var ctx=s.get();ctx.enqueueWork(()->EscortClient.hint(m));ctx.setPacketHandled(true);
                },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    static void inspect(){wire.sendToServer(new Inspect());}
    static void choose(View offer,Act act,int i){wire.sendToServer(new Choose(offer.token,act,i));}
    private static void write(View m,FriendlyByteBuf b){
        b.writeLong(m.token);b.writeVarInt(m.actor);b.writeUUID(m.npc);b.writeVarInt(m.session);
        b.writeEnum(m.place);b.writeVarLong(m.cash);b.writeByte(m.cost);b.writeByte(m.tomorrow);b.writeVarLong(m.day);
        var c=m.team;
        b.writeEnum(c.stage);b.writeEnum(c.last);b.writeVarInt(c.delivered);b.writeVarInt(c.failed);b.writeVarInt(c.dead);
        b.writeByte(c.food);b.writeByte(c.morale);b.writeByte(c.armoured);b.writeByte(c.falling);
        b.writeBoolean(c.woods);b.writeBoolean(c.paused);b.writeBoolean(c.guard);
        b.writeFloat(c.hp[MULE]);
        for(int i=0;i<GUARDS;i++){b.writeFloat(c.hp[i]);b.writeVarInt(c.issue[i]);b.writeVarInt(c.trips[i]);}
        b.writeNullable(m.message,(buf,cpt)->buf.writeComponent(cpt));
        m.cargo.write(b);b.writeByte(m.skill);b.writeByte(m.camp);
        b.writeByte(m.salvage);b.writeByte(m.resale);m.load.write(b);
        b.writeBoolean(m.following);b.writeBoolean(m.mayCall);b.writeByte(m.gathered);
        // Ordinary and legacy conversations retain their exact packet shape.
        if(m.tracks)b.writeBoolean(true);
    }
    private static View read(FriendlyByteBuf b){
        long token=b.readLong();int actor=b.readVarInt();var npc=b.readUUID();int session=b.readVarInt();
        Place place=b.readEnum(Place.class);long silver=b.readVarLong();
        int cost=b.readUnsignedByte(),next=b.readUnsignedByte();long day=b.readVarLong();
        var c=new Company(new UUID(0,0));
        c.stage=b.readEnum(Stage.class);c.last=b.readEnum(Result.class);
        c.delivered=b.readVarInt();c.failed=b.readVarInt();c.dead=b.readVarInt();
        c.food=b.readUnsignedByte();c.morale=b.readUnsignedByte();c.armoured=b.readUnsignedByte();c.falling=b.readUnsignedByte();
        c.woods=b.readBoolean();c.paused=b.readBoolean();c.guard=b.readBoolean();c.hp[MULE]=b.readFloat();
        for(int i=0;i<GUARDS;i++){c.hp[i]=b.readFloat();c.issue[i]=b.readVarInt();c.trips[i]=b.readVarInt();}
        return new View(token,actor,npc,session,place,silver,cost,next,day,c,b.readNullable(FriendlyByteBuf::readComponent),
                CarrierDesk.Page.read(b),b.readUnsignedByte(),b.readByte(),b.readUnsignedByte(),b.readUnsignedByte(),
                RoadLoad.View.read(b),b.readBoolean(),b.readBoolean(),b.readUnsignedByte(),b.isReadable()&&b.readBoolean());
    }
    static void status(ServerPlayer p,Company c,boolean waiting){
        int left=(int)Math.ceil(EscortTrail.route(c.woods).length()-c.metres);
        wire.send(PacketDistributor.PLAYER.with(()->p),new Hint(c.stage,waiting,c.paused,left,
                (int)Math.ceil(c.hp[MULE]),c.count(),c.morale));
    }
    static void stop(ServerPlayer p){
        wire.send(PacketDistributor.PLAYER.with(()->p),new Hint(Stage.HOME,false,false,0,0,0,0));
    }
    private static boolean present(ServerPlayer p){
        return p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&
                p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator;
    }
    private static boolean atPost(ServerPlayer p,Wayfarer actor){
        var l=p.serverLevel();
        var site=EscortMarch.FARM.equals(actor.identity())?EscortTrail.HIRER:EscortTrail.RECEIVER;
        return EscortMarch.named(actor.identity())&&actor.level()==l&&actor.isAlive()&&!actor.isRemoved()&&
                actor.speakingTo(p)&&p.distanceToSqr(actor)<=25&&actor.distanceToSqr(site.x(),site.y(),site.z())<9&&
                p.hasLineOfSight(actor)&&actor.hasLineOfSight(p)&&l.isPositionEntityTicking(actor.blockPosition())&&
                Wayfarer.stableId(l,actor.identity()).equals(actor.getUUID());
    }
    static boolean travelNotes(Place place,Company team,int salvage,Component message){
        return message==null&&place==Place.FIELD&&!team.active()&&salvage==0;
    }
    static Component notes(Component cargo,Component traveller){
        if(cargo==null)return traveller;
        return traveller==null?cargo:cargo.copy().append("\n").append(traveller);
    }
    private static boolean reporting(ServerPlayer p,VoyageBook book){
        return !book.locked()&&RoadCamp.single(p.serverLevel())&&RoadResale.trading(p)&&
                !p.isPassenger()&&!p.isSleeping()&&p.onGround()&&!book.escorts.active(p.getUUID())&&
                FieldSigns.learned(p.getPersistentData(),p.getUUID());
    }
    private static Component decision(BridgeJourney run,BridgeWarning.Target target,long now,boolean first){
        if(target.departure()==0)return msg("signNext");
        var route=msg(run.trip().plan().woods()?"signWoods":"signMain");
        return msg(first?"signReady":"signWait",route,(int)((target.departure()-now+19)/20));
    }
    static void show(ServerPlayer p,Wayfarer w,Component message){
        var l=p.serverLevel();var book=VoyageBook.get(l);
        if(!present(p)||book.locked()||w!=null&&!atPost(p,w)){
            if(w!=null)w.endConversation();
            if(book.locked())tell(p,"broken");
            return;
        }
        var ledger=book.escorts;
        var team=ledger.view(p.getUUID());
        var place=w==null?Place.FIELD:EscortMarch.place(w);
        var claim=place==Place.FIELD&&RoadResale.trading(p)?RoadSpoils.offer(team,p.getPersistentData()):null;
        int salvage=claim==null?0:book.march.besideMule(p)?2:1;
        if(place==Place.FIELD&&!team.active()&&p.distanceToSqr(96.5,85,12.5)<=32*32&&
                RoadResale.trading(p)&&RoadCamp.single(l)){
            claim=RoadSpoils.wild(RoadCamp.get(l),team,p.getPersistentData());
            if(claim!=null)salvage=byFire(p)?4:3;
        }
        if(travelNotes(place,team,salvage,message)){
            var free=book.march.free;
            if(free.awayFromFarm(p,team))message=SaddleWire.msg("regroup");
            else if(free.separated(p))message=Waystation.msg("party.fallback");
        }
        var buyback=place!=Place.FIELD&&RoadResale.trading(p)?RoadResale.find(team,p.getInventory().items):null;
        // Reuse the existing snapshot line. Contract directions, post-combat
        // rewards and action feedback have priority over a travel update.
        if(travelNotes(place,team,salvage,message)){
            var cargo=LandTradeWire.guide(p,book);
            // The rider is still travelling on the road, not boarding a
            // coach. Keep the traveller's last footprint on a separate line.
            var companion=cargo!=null&&p.isPassenger()?
                    CompanionBearing.note(p.position(),Companion.get(l).lastFootprint(p.getUUID()),false):
                    CompanionBearing.read(p);
            message=notes(cargo,companion);
        }
        long token=ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE),clock=l.getDayTime();
        BridgeWarning.Offer warning=null;
        if(place==Place.FARM&&reporting(p,book)){
            var desk=BridgeWarning.get(l);
            long now=l.getGameTime();
            var wait=desk.waiting(book.bridge.journey,now,clock);
            if(message==null&&wait!=null)message=decision(book.bridge.journey,wait,now,false);
            warning=desk.offer(book.bridge.journey,p.getUUID(),book.march.signs.last(p.getUUID()),now,clock);
        }
        if(message==null&&place!=Place.FIELD&&!team.active()&&RoadCamp.single(l))
            message=BridgePatrol.dispatch(book.bridge.journey,RoadCamp.get(l),book.bridge.notice(l.getGameTime()));
        var q=new Quote(token,w==null?-1:w.getId(),w==null?new UUID(0,0):w.getUUID(),
                w==null?0:w.conversation(),place,team.revision,book.coins(p.getUUID()),
                book.grainPrice(clock),ledger.day(clock),l.getGameTime()+880,salvage==2||salvage==4?claim:null,salvage==4,buyback,
                book.march.free.travelling(p.getUUID()),place==Place.FIELD&&book.march.free.available(p,book),warning);
        prompts.put(p,q);
        wire.send(PacketDistributor.PLAYER.with(()->p),new View(token,q.actor,q.npc,q.session,place,
                q.cash,q.cost,book.tomorrowGrain(clock),q.day,team,message,
                CarrierDesk.Page.of(book,p.getUUID(),book.travelTime(l.getGameTime()),CarrierDesk.Reply.NONE),RoadVigor.rank(p),
                team.stage==Stage.FORK?book.march.scout(p,team.run):-1,salvage,buyback==null?0:buyback.kind(),
                RoadLoad.read(p,book),q.following,q.mayCall,q.following?book.march.free.gathered(p):0,warning!=null));
    }
    private static boolean byFire(ServerPlayer p){
        return !p.isPassenger()&&p.distanceToSqr(96.5,85,12.5)<=36&&
                p.serverLevel().isPositionEntityTicking(new net.minecraft.core.BlockPos(96,85,12));
    }
    private static void accept(ServerPlayer p,Choose m){
        var q=prompts.get(p);
        if(q==null||q.token!=m.token||!present(p))return;
        prompts.remove(p);
        var level=p.serverLevel();
        var book=VoyageBook.get(level);
        Wayfarer w=null;
        if(q.place!=Place.FIELD){
            if(!(level.getEntity(q.actor) instanceof Wayfarer a)||!a.getUUID().equals(q.npc)||
                    a.conversation()!=q.session||!atPost(p,a)||EscortMarch.place(a)!=q.place){
                tell(p,"stale");return;
            }
            w=a;
        }
        if(level.getGameTime()>q.until||q.day!=book.escorts.day(level.getDayTime())){
            show(p,w,msg("stale"));return;
        }
        if(m.act==Act.REPORT_TRACKS){
            var who=p.getUUID();long now=level.getGameTime();
            if(q.place!=Place.FARM||w==null||q.warning==null||m.index!=0||!reporting(p,book)||
                    !BridgeWarning.get(level).accept(q.warning,book.bridge.journey,who,book.march.signs.last(who),
                            now,level.getDayTime())){
                show(p,w,msg("signStale"));return;
            }
            if(q.warning.target().departure()>0)book.setDirty();
            var wait=BridgeWarning.get(level).waiting(book.bridge.journey,now,level.getDayTime());
            show(p,w,wait==null?msg("signStale"):decision(book.bridge.journey,wait,now,true));
            return;
        }
        if(m.act==Act.FOLLOW||m.act==Act.STAND_DOWN){
            boolean out=m.act==Act.FOLLOW;
            var free=book.march.free;
            var owner=p.getUUID();
            var team=book.escorts.live(owner);
            if(q.place!=Place.FIELD||w!=null||m.index!=0||book.locked()||!RoadResale.trading(p)||
                    team==null||team.active()||team.revision!=q.revision||q.cash!=book.coins(owner)||
                    q.following!=free.travelling(owner)||out==q.following||out&&!q.mayCall){
                show(p,w,msg("stale"));return;
            }
            boolean ok=out?free.follow(p,book,q.revision):free.dismiss(p,q.revision);
            if(ok&&!out&&free.awayFromFarm(p,team)){show(p,null,SaddleWire.msg("regroup"));return;}
            show(p,null,ok?(out?Waystation.msg("party.step",team.count()):Waystation.msg("party.return")):
                    Waystation.msg(out?"party.wait":free.fighting(p)?"party.busy":"party.fallback"));
            return;
        }
        if(m.act==Act.SELL_SPOIL){
            var sale=q.buyback;
            if(w==null||sale==null||!RoadResale.trading(p)||
                    !sale.sell(book,p.getUUID(),q.place,p.getInventory().items,m.index,q.revision,q.cash)){
                show(p,w,msg("stale"));return;
            }
            p.getInventory().setChanged();p.inventoryMenu.broadcastChanges();
            FreightWire.sync(p);
            var item=RoadKit.pieces(sale.kind()==1?Act.TAKE_BLADE:Act.TAKE_BOW)[0];
            show(p,w,RoadKit.msg("sold",item.getHoverName(),RoadResale.SILVER,book.coins(p.getUUID())));
            return;
        }
        if(m.act.salvage()){
            if(!RoadResale.trading(p))return;
            var plan=RoadKit.assemble(p,m.act);
            var reply=q.wild?RoadSpoils.collect(book,p.getUUID(),p.getPersistentData(),q.claim,
                    RoadCamp.single(level)?RoadCamp.get(level):null,q.place,m.act,m.index,q.revision,q.cash,
                    byFire(p),plan!=null):RoadSpoils.take(book,p.getUUID(),p.getPersistentData(),q.claim,q.place,m.act,m.index,
                    q.revision,q.cash,book.march.besideMule(p),plan!=null);
            if(reply==Answer.OK){
                RoadResale.mark(plan.pieces().get(0).stack(),q.claim);
                plan.handOver(p);
                show(p,null,RoadKit.msg("spoilTaken",plan.pieces().get(0).stack().getHoverName()));
            }else show(p,w,switch(reply){
                case PACK_FULL->RoadKit.msg("full");
                case DISTANT->msg("tooFar");
                case LOCKED->msg("broken");
                default->msg("stale");
            });
            return;
        }
        // The grain wagon waits for a leader on foot. Recheck at acceptance
        // even when the offer was originally issued before mounting.
        if(m.act==Act.START&&p.isPassenger()){
            p.displayClientMessage(SaddleWire.msg("dismount"),true);
            return;
        }
        boolean roster=m.act==Act.HIRE||m.act==Act.KIT||m.act==Act.HEAL;
        if((roster||m.act==Act.START)&&!book.march.free.atCounter(p)){
            if(book.march.free.awayFromFarm(p,book.escorts.live(p.getUUID()))){
                show(p,w,SaddleWire.msg("regroup"));return;
            }
            show(p,w,Waystation.msg(book.march.free.fighting(p)?"party.busy":"party.fallback"));return;
        }
        var kit=m.act.personal()?RoadKit.assemble(p,m.act):null;
        if(m.act.personal()&&kit==null){show(p,w,RoadKit.msg("full"));return;}
        var owner=p.getUUID();var before=book.escorts.view(owner);
        var priorOrder=book.orders.view(owner);
        int reward=before.pay();boolean moved=before.stage!=Stage.ROAD;
        UUID run=before.run;boolean woods=before.woods;
        var answer=book.escorts.act(book,owner,q.place,m.act,m.index,q.revision,q.cash,level.getDayTime(),
                q.cost,book.march.inReach(p,m.act==Act.GIVE));
        if(answer!=Answer.OK){
            show(p,w,msg(switch(answer){
                case NEED_COIN->"funds";case BUSY->"other";case LOCKED->"broken";case DISTANT->"tooFar";default->"stale";
            }));
            return;
        }
        var c=book.escorts.live(owner);
        if(roster)book.march.free.equip(p);
        if(m.act==Act.START)book.march.free.close();
        if(book.coins(owner)!=q.cash)FreightWire.sync(p);
        switch(m.act){
            case GIVE,ABORT->{
                book.march.retire(owner);stop(p);
                if(m.act==Act.GIVE){
                    RoadVigor.delivered(p,run,woods);
                    tell(p,"paid",reward,book.coins(owner));
                    tell(p,"nextCheap");
                    GrainDesk.receipt(p,book,priorOrder);
                    show(p,w,msg("received"));
                    return;
                }
                tell(p,"aborted");
                if(moved)tell(p,"nextHigh");
            }
            case WEAPON,SHIELD,BOW,ARROWS,MAIL->{
                kit.handOver(p);
                show(p,w,m.act==Act.WEAPON?msg("drawn"):RoadKit.msg("received"));return;
            }
            case HIRE,HEAL,KIT,FOOD->{
                var name=msg("name"+c.name(m.index));
                show(p,w,switch(m.act){
                    case HIRE->msg("hired",name);case HEAL->msg("mended",name);
                    case KIT->msg("repaired",name);default->msg("supplied");
                });
                return;
            }
            case START->tell(p,"leave",key());
            default->{}
        }
        if(w!=null)w.endConversation();
        if(c.active())status(p,c,false);
    }
}
