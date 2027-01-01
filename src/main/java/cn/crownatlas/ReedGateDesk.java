package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Two physical gateposts, one battle. No active banner merely for entering
 * the area, and no money, food amount or faction id comes from the client. */
final class ReedGateDesk {
    private ReedGateDesk(){}
    private static final String VERSION="9";
    private static final Map<ServerPlayer,Pending> open=new WeakHashMap<>();
    private static final Map<ServerPlayer,Sight> seen=new WeakHashMap<>();
    private static SimpleChannel wire;
    private static long serial;
    private record Sight(UUID batch,Phase phase,boolean atFork,boolean atYard){}
    private record Pending(Page page,BlockPos post,long foodRevision,long until,ReedPay.Offer pay,ReedPost.Letter letter){}
    private record Choice(long token,Action action){}
    enum Action {BACK,REFRESH,JOIN,LEAVE,SUPPLY,ENLIST,RETIRE,PROMOTE,BOWS,SIGN,REPORT,DECLINE,REVIEW,CAPTAIN,WEST,PAY,POST,PATROL,RECALL,PATROL_BOW}
    enum Notice {NONE,STALE,BUSY,NOFOOD,RESTORED,GRANTED,BLOCKED,PAID,NO_ROOM}
    record Page(long token,long previous,UUID batch,Phase phase,int side,int owner,int attacker,
                int red,int bay,int allegiance,int supplied,int food,int ticks,boolean active,Notice notice,
                ReedFront.Service service,boolean bows,int redArrows,int bayArrows,ReedPay.View pay,
                ReedPost.View post,boolean postHeld,ReedPatrol.View patrol){
        Page(long token,long previous,UUID batch,Phase phase,int side,int owner,int attacker,
             int red,int bay,int allegiance,int supplied,int food,int ticks,boolean active,Notice notice,
             ReedFront.Service service,boolean bows,int redArrows,int bayArrows,ReedPay.View pay,
             ReedPost.View post,boolean postHeld){
            this(token,previous,batch,phase,side,owner,attacker,red,bay,allegiance,supplied,food,ticks,active,
                    notice,service,bows,redArrows,bayArrows,pay,post,postHeld,ReedPatrol.NONE);
        }
        void write(FriendlyByteBuf b){
            b.writeLong(token).writeLong(previous);
            b.writeUUID(batch).writeEnum(phase);
            b.writeByte(side).writeByte(owner).writeByte(attacker).writeByte(red).writeByte(bay)
                    .writeByte(allegiance).writeByte(supplied).writeByte(food);
            b.writeVarInt(ticks).writeBoolean(active);
            b.writeEnum(notice);
            b.writeByte(service.banner());
            b.writeEnum(service.rank());
            b.writeVarInt(service.merit());
            b.writeBoolean(service.pending()).writeBoolean(service.won()).writeBoolean(service.mayBack())
                    .writeBoolean(service.mayEnlist()).writeBoolean(service.mayRetire()).writeBoolean(service.mayPromote());
            service.muster().write(b);
            b.writeBoolean(service.mayCommission()).writeByte(service.orderSide());
            b.writeBoolean(bows).writeByte(redArrows).writeByte(bayArrows);
            b.writeVarInt(pay.unpaid()).writeVarInt(pay.amount()).writeLong(pay.silver());
            b.writeNullable(post,ReedPost.View::write);
            b.writeBoolean(postHeld);
            patrol.write(b);
        }
        static Page read(FriendlyByteBuf b){
            return new Page(b.readLong(),b.readLong(),b.readUUID(),b.readEnum(Phase.class),
                    b.readByte(),b.readByte(),b.readByte(),b.readByte(),b.readByte(),b.readByte(),
                    b.readByte(),b.readByte(),b.readVarInt(),b.readBoolean(),b.readEnum(Notice.class),
                    new ReedFront.Service(b.readByte(),b.readEnum(ReedService.Rank.class),b.readVarInt(),
                            b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),
                            ReedMuster.View.read(b),b.readBoolean(),b.readByte()),
                    b.readBoolean(),b.readUnsignedByte(),b.readUnsignedByte(),
                    new ReedPay.View(b.readVarInt(),b.readVarInt(),b.readLong()),
                    b.readNullable(ReedPost.View::read),b.readBoolean(),ReedPatrol.View.read(b));
        }
        boolean joinable(){
            return active&&service.mayBack()&&(phase==Phase.STANDOFF||phase==Phase.WAR)&&
                    (allegiance==0||allegiance==-side);
        }
        boolean maySupply(){return active&&service.mayBack()&&phase==Phase.STANDOFF&&allegiance==0&&supplied==0;}
        boolean mayCall(){
            return active&&!bows&&phase==Phase.STANDOFF&&ticks>0&&allegiance==side&&service.mayBack()&&
                    service.banner()==side&&service.rank().regular()&&!service.muster().held();
        }
        boolean permits(Action action){
            if(action==Action.POST)return active&&phase==Phase.TRUCE&&owner==side&&service.mayBack()&&
                    !service.muster().held()&&!postHeld&&post!=null&&post.winner()==owner;
            if(!active||service.banner()!=side)return false;
            var view=service.muster();
            return switch(action){
                case PATROL,PATROL_BOW,RECALL->service.rank()==ReedService.Rank.CAPTAIN&&phase==Phase.TRUCE&&
                        !view.held()&&service.mayBack()&&patrol.state()==
                        (action==Action.RECALL?ReedPatrol.State.OUT:ReedPatrol.State.NONE);
                case PAY->phase!=Phase.WAR&&!view.held()&&service.mayBack()&&pay.fits();
                case CAPTAIN->service.mayCommission()&&phase!=Phase.WAR&&!view.held();
                case WEST->service.rank()==ReedService.Rank.CAPTAIN&&service.mayBack()&&
                        phase==Phase.STANDOFF&&allegiance==side&&service.orderSide()==0&&
                        ticks>=ReedCommand.DRESS&&!view.held();
                case SIGN->view.stage()==ReedMuster.Stage.UNSIGNED&&phase!=Phase.WAR;
                case REVIEW->view.held();
                case REPORT->view.canReport()&&phase==Phase.STANDOFF&&ticks>0;
                case DECLINE->view.stage()==ReedMuster.Stage.CALLED&&phase==Phase.STANDOFF&&
                        allegiance==0&&ticks>=ReedMuster.MIN_CHANGE;
                default->false;
            };
        }
    }
    static Component msg(String shortKey,Object... args){return Waystation.msg("front."+shortKey,args);}
    static Component summary(ReedPost.View v){
        return msg("post.record",name(v.winner()),v.ranks(),v.redLoss(),v.bayLoss());
    }
    static Component name(int side){return Waystation.msg(side==1?RealmAtlas.RED.key:RealmAtlas.BAY.key);}
    static void register(){
        wire=NetworkRegistry.newSimpleChannel(ResourceLocation.tryParse("crownatlas:reed_gate"),
                ()->VERSION,VERSION::equals,VERSION::equals);
        wire.registerMessage(0,Page.class,Page::write,Page::read,(m,s)->{
            var ctx=s.get();
            ctx.enqueueWork(()->ReedGateClient.receive(m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        wire.registerMessage(1,Choice.class,(m,b)->{b.writeLong(m.token);b.writeEnum(m.action);},
                b->new Choice(b.readLong(),b.readEnum(Action.class)),(m,s)->{
            var ctx=s.get();var p=ctx.getSender();
            if(p!=null)ctx.enqueueWork(()->decide(p,m));
            ctx.setPacketHandled(true);
        },Optional.of(NetworkDirection.PLAY_TO_SERVER));
        ReedDispatch.register(wire);
        MinecraftForge.EVENT_BUS.addListener(ReedGateDesk::touch);
        MinecraftForge.EVENT_BUS.addListener(ReedRelief::touch);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,ReedGateDesk::watch);
    }
    static void send(Page page,Action action){wire.sendToServer(new Choice(page.token,action));}

    private static boolean world(ServerLevel l){
        return l.dimension()==Level.OVERWORLD&&l.getChunkSource().getGenerator() instanceof MapGenerator&&RoadCamp.single(l);
    }
    private static int pillar(BlockPos hit){
        if(hit.getZ()!=76||(hit.getX()!=1106&&hit.getX()!=1112))return 0;
        int side=hit.getX()==1106?1:2;
        int dy=hit.getY()-ReedGate.post(side).getY();
        return dy>=-1&&dy<=2?side:0;
    }
    private static boolean near(ServerPlayer p,BlockPos pos){
        var l=p.serverLevel();
        if(p.isRemoved()||!p.isAlive()||p.isSpectator()||p.hasDisconnected()||p.isSleeping()||
                !p.getMainHandItem().isEmpty()||!world(l)||!ReedGate.intact(l))return false;
        return clear(p,p.getEyePosition(),pos);
    }
    static boolean clear(ServerPlayer p,Vec3 eye,BlockPos pos){
        var l=p.serverLevel();
        var at=Vec3.atCenterOf(pos);
        if(eye.distanceToSqr(at)>25||l.getBlockState(pos).isAir())return false;
        var ray=l.clip(new ClipContext(eye,at,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return ray.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK&&ray.getBlockPos().equals(pos);
    }
    private static void touch(PlayerInteractEvent.RightClickBlock e){
        if(e.getHand()!=InteractionHand.MAIN_HAND||!(e.getEntity() instanceof ServerPlayer p)||
                !p.getMainHandItem().isEmpty()||!world(p.serverLevel()))return;
        int side=pillar(e.getPos());
        if(side==0||!near(p,e.getPos()))return;
        var front=ReedFront.get(p.serverLevel());
        if(front.locked()||front.batch()==null)return;
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
        issue(p,front,side,e.getPos().immutable(),0,Notice.NONE);
    }
    static boolean occupied(ServerPlayer p,VoyageBook book){
        var id=p.getUUID();
        return book.locked()||p.isPassenger()||p.isCreative()||book.escorts.active(id)||
                book.contract(id)!=null||id.equals(book.packWork.helper());
    }
    private static void issue(ServerPlayer p,ReedFront f,int side,BlockPos pos,long previous,Notice notice){
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        long now=l.getGameTime();
        var c=b.escorts.view(p.getUUID());
        boolean busy=occupied(p,b);
        var offer=busy?null:b.payments.quote(b,f,p.getUUID(),side);
        var pay=offer==null?new ReedPay.View(0,ReedPay.AWARD,b.coins(p.getUUID())):offer.view();
        var held=b.post.held(p.getUUID());
        var letter=busy||held!=null?null:b.post.offer(b,f,p.getUUID(),side);
        var post=held!=null?held.view():letter==null?null:letter.view();
        var page=new Page(++serial,previous,f.batch(),f.phase(),side,f.owner(),f.attacker(),f.red(),f.bay(),
                f.allegiance(p.getUUID()),f.supplied(),c.food,(int)f.remaining(now),
                !busy&&(ReedGate.active(l)||f.phase()==Phase.TRUCE),busy&&notice==Notice.NONE?Notice.BUSY:notice,
                f.service(p.getUUID(),side),f.bows(),f.arrows(1),f.arrows(2),pay,post,held!=null,
                ReedPatrol.get(l).view(f.batch(),p.getUUID(),side));
        open.put(p,new Pending(page,pos,c.revision,now+200,offer,letter));
        wire.send(PacketDistributor.PLAYER.with(()->p),page);
    }
    private static void decide(ServerPlayer p,Choice choice){
        var prior=open.get(p);
        if(prior==null||prior.page.token!=choice.token)return;
        open.remove(p);
        if(choice.action==Action.BACK||!near(p,prior.post))return;
        var old=prior.page;
        var l=p.serverLevel();var f=ReedFront.get(l);var b=VoyageBook.get(l);
        if(f.locked()||f.batch()==null)return;
        var id=p.getUUID();
        Notice result=Notice.NONE;
        if(choice.action!=Action.REFRESH){
            if(l.getGameTime()>=prior.until||!old.batch.equals(f.batch())||old.phase!=f.phase()||
                    old.allegiance!=f.allegiance(id)||old.bows!=f.bows()||!old.service.equals(f.service(id,old.side))||
                    !old.active||(!ReedGate.active(l)&&f.phase()!=Phase.TRUCE))result=Notice.STALE;
            else if(occupied(p,b))result=Notice.BUSY;
            else result=switch(choice.action){
                case JOIN->old.joinable()&&f.join(id,old.side)?Notice.NONE:Notice.STALE;
                case LEAVE->old.allegiance>0&&f.withdraw(id)?Notice.NONE:Notice.STALE;
                case ENLIST->old.service.mayEnlist()&&f.enlist(id,old.side)?Notice.NONE:Notice.STALE;
                case RETIRE->old.service.mayRetire()&&f.retire(id,old.side)?Notice.NONE:Notice.STALE;
                case PROMOTE->old.service.mayPromote()&&f.promote(id,old.side)?Notice.NONE:Notice.STALE;
                case PAY->old.permits(Action.PAY)&&b.payments.collect(b,f,id,old.side,prior.pay)?Notice.PAID:Notice.STALE;
                case POST->old.permits(Action.POST)&&b.post.take(b,f,id,old.side,prior.letter)?Notice.NONE:Notice.STALE;
                case CAPTAIN->old.permits(Action.CAPTAIN)&&f.commission(id,old.side)?Notice.GRANTED:Notice.STALE;
                case PATROL,PATROL_BOW,RECALL->{
                    var detail=ReedPatrol.get(l);
                    if(!old.permits(choice.action)||!old.patrol.equals(detail.view(f.batch(),id,old.side)))
                        yield Notice.STALE;
                    if(choice.action==Action.RECALL)
                        yield detail.march.give(p,f,old.side)?Notice.NONE:Notice.STALE;
                    yield detail.march.take(p,f,old.batch,old.side,choice.action==Action.PATROL_BOW)?
                            Notice.NONE:Notice.NO_ROOM;
                }
                case WEST->!old.permits(Action.WEST)||!f.mayOrder(id,old.batch,old.side,l.getGameTime())?
                        Notice.STALE:f.scene.massWest(p,old.batch,old.side)?Notice.NONE:Notice.BLOCKED;
                case BOWS->old.mayCall()&&f.scene.callBows(p,old.batch,old.side)?Notice.NONE:Notice.STALE;
                case SIGN,REVIEW,REPORT,DECLINE->old.permits(choice.action)&&
                        f.reply(id,old.batch,old.side,l.getGameTime(),choice.action)?
                        choice.action==Action.REVIEW?Notice.RESTORED:Notice.NONE:Notice.STALE;
                case SUPPLY->old.food<ReedPledge.BAGS?Notice.NOFOOD:old.maySupply()&&
                        b.pledge.send(b,f,id,old.batch,old.side,prior.foodRevision)?Notice.NONE:Notice.STALE;
                default->Notice.STALE;
            };
        }
        issue(p,f,old.side,prior.post,choice.token,result);
    }

    // One hint on entering each area. No HUD or chunk loading on other roads.
    private static void watch(TickEvent.LevelTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.level instanceof ServerLevel level)||level.getGameTime()%10!=0||!world(level))return;
        var p=level.players().get(0);
        if(p.isSpectator()||!p.isAlive()||Math.abs(p.getX()-1109)>110||Math.abs(p.getZ()-75)>110){
            seen.remove(p);open.remove(p);return;
        }
        var f=ReedFront.get(level);
        if(f.locked()||f.batch()==null)return;
        boolean fork=Math.abs(p.getX()-1110)<16&&Math.abs(p.getZ()-41)<8;
        boolean at=ReedGate.inside(p.position());
        ReedRelief.watch(p,f,at||fork);
        var old=seen.get(p);
        if(old!=null&&!old.batch.equals(f.batch()))old=null;
        if(f.phase()==Phase.TRUCE){
            if(old==null||old.phase!=Phase.TRUCE){
                // The outer streaming ring is not an encounter. A returning
                // traveller still needs the result when reaching the fork.
                if(!at&&!fork&&(old==null||old.phase!=Phase.WAR))return;
                var b=VoyageBook.get(level);
                var letter=occupied(p,b)||!ReedGate.intact(level)?null:b.post.offer(b,f,p.getUUID(),f.owner());
                var result=msg("result",name(f.owner())).copy();
                if(letter!=null)result.append("\n").append(msg("post.hint",name(f.owner()),letter.view().pay()));
                p.displayClientMessage(result,false);
                if(old!=null&&old.phase==Phase.WAR&&f.service(p.getUUID(),f.owner()).won()){
                    p.displayClientMessage(msg("won"),false);
                    var offer=b.payments.quote(b,f,p.getUUID(),f.owner());
                    if(offer!=null)p.displayClientMessage(msg("pay.hint",offer.view().amount()),true);
                }
            }
        }else if(f.phase()==Phase.WAR&&old!=null&&old.phase==Phase.STANDOFF){
            if(at||f.field()&&fork)p.displayClientMessage(msg(f.field()?"field.start":"start"),false);
            if(f.muster(p.getUUID()).held())p.displayClientMessage(msg("call.held"),false);
        }
        else if(at&&(old==null||!old.atYard))p.displayClientMessage(msg(f.field()?"field.notice":"notice"),false);
        else if(fork&&(old==null||!old.atFork))p.displayClientMessage(msg(f.field()?"field.turn":"turn"),true);
        seen.put(p,new Sight(f.batch(),f.phase(),fork,at));
    }
}
