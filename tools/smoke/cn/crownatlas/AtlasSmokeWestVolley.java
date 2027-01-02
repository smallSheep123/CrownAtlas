package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestCampaign.Phase;
import static cn.crownatlas.WestRoute.*;

/** Real Sandford purchase and sale, then visit the NEXT colour carrying it.
 * Advance only the wait between deployments in the isolated trade world.
 * Observe the server's physical arrows independently of its shot counts. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestVolley implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestVolley> active=new WeakReference<>(null);
    private static final long WAIT_TO=64250;
    private static final String DEAL="journey.crownatlas.west.arrows.";
    private static final List<String> VIEWS=List.of("march","ask","again","draw","loose").stream()
            .map(s->"regional_west_volley_"+s).toList();
    private enum Step { SALE,HANDOFF,LEAVE,ROAD,WAIT,MARCH,WALK,ASK,SAVE,BACK,WATCH,DRAW,LOOSE,DONE }
    private volatile Step step=Step.SALE;
    private final AtlasSmokeWestTrade sale;
    private final AtlasSmokeWestJoin road;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private AtlasSmokeFreeMarchSave reload;
    private ServerLevel level;
    private WestArrows.Receipt cargo;
    private Vec3 feet,post;
    private double metres;
    private UUID dispatch,archer;
    private long offset,start;
    private int index,dir,shots;
    private final Set<UUID> arrows=new HashSet<>();
    private final int[] live=new int[24];
    private volatile long tick,open,first,opposing;
    private volatile int entity=-1,issued,replies,seenFlag,signal,aiming=-1;
    private int taken,clicks,age;
    private long clicked;
    private boolean writing,changed,drawn;
    private volatile String fault;

    AtlasSmokeWestVolley(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        sale=new AtlasSmokeWestTrade(p,save,scratch,seed);
        road=new AtlasSmokeWestJoin(p,save,scratch,seed);
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){
        var list=new ArrayList<>(sale.frames());list.addAll(VIEWS);return List.copyOf(list);
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a!=null&&!e.isCanceled())a.read(e.getMessage());
    }
    private void read(Component message){
        if(message.getContents() instanceof TranslatableContents t&&t.getKey().startsWith(DEAL)){
            var args=t.getArgs();String type=t.getKey().substring(DEAL.length());
            if(type.equals("bound")||type.equals("quiver")||type.equals("volley")){
                int side=0;
                if(args.length>=2&&args[0] instanceof Component flag)
                    for(int n=1;n<=2;n++)if(flag.getString().equals(SandColors.name(n).getString()))side=n;
                if(side==0||seenFlag!=0&&seenFlag!=side)fault="wrong flag in "+type;
                else if(type.equals("bound")&&step==Step.SALE&&args.length==2&&"3".equals(args[1].toString())&&seenFlag==0)
                    seenFlag=side;
                else if(type.equals("quiver")&&(step==Step.ASK||step==Step.BACK)&&args.length==3&&
                        "11".equals(args[1].toString())&&"11".equals(args[2].toString()))replies++;
                else if(type.equals("volley")&&args.length==2&&signal==0&&args[1].toString().matches("[1-4]"))
                    signal=Integer.parseInt(args[1].toString());
                else fault="inconsistent notice "+type+" in "+step;
            }
        }
        for(var child:message.getSiblings())read(child);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void flight(EntityJoinLevelEvent e){
        var a=active.get();
        if(a==null||a.open==0||e.isCanceled()||e.getLevel()!=a.level||
                !(e.getEntity() instanceof AbstractArrow arrow)||!(arrow.getOwner() instanceof RoadFighter f))return;
        var c=WestCampaign.get(a.level);
        if(!c.scene.belongs(f))return;
        int i=f.sandIndex();long age=a.level.getGameTime()-a.open;
        if(!a.dispatch.equals(c.batch())||!SandFront.bow(i)||!f.isUsingItem()||!f.getUseItem().is(Items.BOW)||
                f.getTicksUsingItem()<21||f.arrowsSpent()!=a.live[i]||!a.arrows.add(arrow.getUUID())){
            a.fault="invalid release "+i+" at "+age;return;
        }
        if(a.live[i]++==0)log("WEST_VOLLEY_FIRST i="+i+" boosted="+(SandFront.side(i)==a.seenFlag)+
                " age="+age+" draw="+f.getTicksUsingItem()+" at="+f.position());
        if(SandFront.side(i)!=a.seenFlag){if(a.opposing==0)a.opposing=age;return;}
        if(age>=100||a.opposing!=0)return;
        if(a.first==0)a.first=age;
        a.shots++;
        log("WEST_VOLLEY_ARROW batch="+a.dispatch+" i="+i+" age="+age+" draw="+f.getTicksUsingItem()+
                " arrow="+arrow.getUUID()+" remaining="+(f.arrowLimit()-a.live[i]));
    }
    private void skip(ServerPlayer p,WestCampaign c,VoyageBook b){
        var server=level.getServer();
        long sun=level.getDayTime(),now=level.getGameTime();
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&RoadCamp.single(level)&&
                server.isSingleplayerOwner(p.getGameProfile())&&server.getWorldData().getLevelName().equals(scratch)&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&level.getSeed()==seed&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                now-sun==12000&&now<21000&&WestArrows.sold(b,c)&&c.phase()==Phase.REST&&
                cargo.equals(c.pending())&&b.westArrows.issued()==0&&p.distanceToSqr(WATCH.x,p.getY(),7998.6)<1&&
                p.onGround()&&p.getLookAngle().z<-.8,"unsafe second fixture");
        server.getWorldData().overworldData().setGameTime(WAIT_TO);
        check(level.getGameTime()==WAIT_TO&&level.getDayTime()==sun,"sun changed");
        offset=WAIT_TO-sun;
        log("WEST_VOLLEY_WAIT world="+scratch+" from="+cargo.batch()+" side="+seenFlag+
                " before="+now+" to="+WAIT_TO+" sun="+sun+" silver=9 arrows=0");
        tick=WAIT_TO;step=Step.MARCH;
    }
    CompoundTag snapshot(VoyageBook b,WestCampaign c,long now,long day){
        var r=b.save(new CompoundTag()).getCompound("westArrows");
        check(now-day==offset&&c.phase()==Phase.MARCH&&now>=start&&now<open&&
                c.pending()==null&&dispatch.equals(c.batch())&&cargo.equals(c.fight().supply())&&
                WestArrows.supplied(b,c)&&b.coins(owner)==9&&b.westArrows.issued()==start&&
                r.getUUID("batch").equals(cargo.batch())&&r.getUUID("recipient").equals(dispatch)&&
                r.getLong("issued")==start&&r.getUUID("owner").equals(owner)&&!c.met(owner),"lost resupply on disk");
        var t=c.save(new CompoundTag());t.put("receipt",r);return t;
    }
    private void formation(WestCampaign c,VoyageBook b){
        if(c.plan()!=Plan.BATTLE||cargo.batch().equals(c.batch())){
            check(cargo.equals(c.pending())&&b.westArrows.issued()==0&&tick<WAIT_TO+700,"late or lost order");
            return;
        }
        var w=c.fight();
        if(dispatch==null){
            start=c.started();dispatch=c.batch();
            check(start>WAIT_TO&&start<=WAIT_TO+600&&start==SandFront.get(level).opened()+400&&
                    w.opened()==start+1000&&tick==start&&c.phase()==Phase.MARCH,"wrong next army");
            log("WEST_VOLLEY_ORDER from="+cargo.batch()+" batch="+dispatch+" side="+seenFlag+" at="+start+" open="+w.opened());
            open=w.opened();
        }
        check(dispatch.equals(c.batch())&&c.pending()==null&&WestArrows.supplied(b,c)&&
                cargo.equals(w.supply())&&!c.met(owner)&&w.ally(owner)==0&&w.ended()==0,"wrong charge or actor");
        int ready=0,other=0;int aim=-1;
        for(int i=0;i<24;i++){
            if(!SandFront.bow(i))continue;
            boolean supplied=SandFront.side(i)==seenFlag;
            int capacity=supplied?11:8;
            var f=c.scene.fighter(i);
            check(w.limit(i)==capacity&&w.spent(i)==live[i],"booked an unreal shot "+i+" at "+tick);
            if(f==null)continue;
            check(c.scene.belongs(f)&&f.arrowLimit()==capacity&&f.arrowsSpent()==live[i],"wrong physical load "+i);
            if(supplied)ready++;else other++;
            if(i==index){
                if(archer==null)archer=f.getUUID();
                check(archer.equals(f.getUUID()),"different archer");
                if(f.position().distanceToSqr(post)<1.5&&c.phase()==Phase.MARCH)entity=f.getId();
            }
            if(tick>=open+36&&tick<open+114&&(tick-open)%12==0&&(i==20||i==22))
                log("WEST_VOLLEY_LANE age="+(tick-open)+" i="+i+" at="+f.position()+
                        " draw="+f.getTicksUsingItem()+" spent="+f.arrowsSpent());
            if(supplied&&tick>=open&&f.isUsingItem()&&f.getUseItem().is(Items.BOW)&&f.getTicksUsingItem()>=3){
                drawn=true;if(i==index||aim<0)aim=f.getId();
            }
        }
        if(aim!=-1)aiming=aim;
        if(ready==4&&other==4&&c.phase()==Phase.MARCH&&entity>=0&&issued==0){
            check(tick<open,"late archer");
            issued=entity;
            log("WEST_VOLLEY_LOAD batch="+dispatch+" at="+tick+" side="+seenFlag+" i="+index+" archer="+archer+
                    " entity="+entity+" same=4x11 other=4x8");
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SALE){sale.sample(p);return;}
        if(step==Step.SAVE||p.isRemoved())return;
        if(step==Step.HANDOFF){
            sale.verify(p);level=p.serverLevel();feet=p.position();tick=level.getGameTime();
            cargo=WestCampaign.get(level).pending();
            check(cargo!=null&&cargo.owner().equals(owner)&&cargo.side()==seenFlag&&fault==null,"missing promise "+fault);
            index=seenFlag==1?20:22;dir=seenFlag==1?1:-1;post=WestMelee.post(index);
            offset=12000;step=Step.LEAVE;return;
        }
        var back=p.serverLevel()!=level;
        if(back){
            check(!changed&&step==Step.BACK&&p.position().distanceToSqr(feet)<.04,"changed observer on login");
            changed=true;level=p.serverLevel();entity=-1;issued=0;
        }
        var c=WestCampaign.get(level);var b=VoyageBook.get(level);
        var stride=p.position().subtract(feet).horizontalDistance();
        long now=level.getGameTime();
        check(fault==null&&!c.locked()&&!b.locked()&&owner.equals(p.getUUID())&&p.getHealth()==20&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&SandFront.get(level).allegiance(owner)==0&&
                p.getInventory().isEmpty()&&b.coins(owner)==9&&stride<1.3&&Math.abs(p.getY()-feet.y)<2&&
                now-level.getDayTime()==offset&&(back?now>tick&&now-tick<180:now==tick+1),
                "not same merchant "+step+" "+tick+" to "+now+" at "+p.position()+" "+fault);
        tick=now;feet=p.position();metres+=stride;
        if(step==Step.WAIT){
            if(p.onGround()&&p.getLookAngle().z<-.8)skip(p,c,b);
            return;
        }
        if(offset!=12000)formation(c,b);
    }
    private RoadFighter actor(Minecraft mc,int id){
        return mc.level.getEntity(id) instanceof RoadFighter f&&f.isAlive()?f:null;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,VIEWS.get(taken));if(!writing)taken++;return !writing;
    }
    private void next(Step value){age=0;step=value;}
    private void ask(Minecraft mc,BiPredicate<Minecraft,String> shot){
        var p=mc.player;var f=actor(mc,entity);
        boolean facing=road.face(mc,f);int ordinal=step==Step.ASK?1:2;
        if(clicks<ordinal){
            if(issued==0||issued!=entity||!facing||!p.onGround()||p.isShiftKeyDown()||
                    p.distanceTo(f)>=2.95||!p.hasLineOfSight(f)||age<6)return;
            check(f.getUUID().equals(archer)&&f.getMainHandItem().is(Items.BOW)&&p.getMainHandItem().isEmpty()&&
                    mc.gameMode.interact(p,f,InteractionHand.MAIN_HAND).consumesAction(),"missed archer");
            clicked=tick;clicks++;return;
        }
        if(photo(mc,shot,replies==ordinal&&tick-clicked>=7&&facing)){
            log("WEST_VOLLEY_QUOTE batch="+dispatch+" i="+index+" entity="+entity+" at="+tick+" answer=11/11");
            if(step==Step.ASK){
                reload=AtlasSmokeFreeMarchSave.westVolley(mc,save,scratch,seed,this);
                next(Step.SAVE);
            }else next(Step.WATCH);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SALE){if(sale.drive(mc,shot))next(Step.HANDOFF);return false;}
        if(step==Step.SAVE){if(reload.rejoin(mc))next(Step.BACK);return false;}
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null||step==Step.HANDOFF)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        if(++age%300==0)log("WEST_VOLLEY_WALK step="+step+" tick="+tick+" open="+open+" archer="+entity+
                " replies="+replies+" first="+first+" opposing="+opposing+" signal="+signal+" feet="+p.position());
        check(age<1450&&fault==null&&mc.options.renderDistance().get()>=8&&(open==0||tick<open+240),
                "stalled "+step+" t="+tick+" open="+open+" reply="+replies+" first="+first+" enemy="+opposing+
                " seen="+signal+" feet="+p.position()+" "+fault);
        switch(step){
            case LEAVE->{if(road.go(mc,WATCH.x,WATCH.z))next(Step.ROAD);}
            case ROAD->{if(road.go(mc,WATCH.x,7998.6))next(Step.WAIT);}
            case WAIT->walk.face(mc,WATCH.x,78,7985);
            case MARCH->{
                if(open==0)return false;
                if(photo(mc,shot,tick>=start+475&&walk.face(mc,post.x-dir*9,79,7999.5)))next(Step.WALK);
            }
            case WALK->{if(road.go(mc,post.x+dir*1.8,post.z-1.45))next(Step.ASK);}
            case ASK,BACK->ask(mc,shot);
            case WATCH->{if(road.go(mc,post.x+dir*3,post.z-3))next(Step.DRAW);}
            case DRAW,LOOSE->{
                boolean looking=walk.face(mc,post.x+dir*11,post.y+1.5,post.z+6);
                if(step==Step.DRAW){
                    var body=actor(mc,aiming);
                    if(photo(mc,shot,looking&&body!=null&&body.isUsingItem()&&body.getUseItem().is(Items.BOW)&&
                            p.hasLineOfSight(body)))next(Step.LOOSE);
                }else if(photo(mc,shot,looking&&tick>=open+104&&first>0&&signal>0))next(Step.DONE);
            }
            case DONE->{return age>7;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var b=VoyageBook.get(p.serverLevel());var c=WestCampaign.get(p.serverLevel());
        check(step==Step.DONE&&taken==VIEWS.size()&&changed&&reload.done()&&replies==2&&clicks==2&&
                fault==null&&p.getHealth()==20&&p.getInventory().isEmpty()&&b.coins(owner)==9&&
                WestArrows.supplied(b,c)&&c.phase()==Phase.WAR&&c.scene.attended(dispatch)&&drawn&&
                first>=57&&first<100&&(opposing==0||first<opposing)&&signal>0&&signal<=shots&&metres>40,
                "missing volley on rejoin "+fault);
        log("REGIONAL_WEST_VOLLEY_OK batch="+dispatch+" side="+seenFlag+" issued=12 same=4x11 other=4x8 first="+first+
                " enemy="+opposing+" arrows="+shots+" seen="+signal+" silver=9 hp=20 twice=true walked="+metres);
    }
}
