package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;

/** One fixture before setting out. Everything after that uses living
 * formations and the player's real controls, reach and game clock. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestTransfer implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestTransfer> active=new WeakReference<>(null);
    private static final int WAIT=8000,SLOT=11;
    private static final List<String> FRAMES=List.of("flag","call","hills","offer","joined","battle","left")
            .stream().map(n->"regional_west_transfer_"+n).toList();
    private enum Step { SOUTH,EAST,ASK,SIGN,WEST,CLIMB,VIEW,CROSS,APPROACH,SPEAK,CONFIRM,BATTLE,LEAVE,RESULT,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final ServerLevel level;
    private final UUID owner;
    private Vec3 feet;
    private double metres;
    private long picked,offered,joined,opened;
    private int clicks;
    private UUID ford,west;
    private RoadFighter witness;
    private String fault;
    private boolean checkedAsk;
    private volatile int choices,stands,hints,offers,sworn,left,unit;
    private volatile long tick;
    private volatile boolean crouch,flags,signed,admitted,live,quit;
    private Step step=Step.SOUTH;
    private long pressed=-1;
    private boolean writing;
    private int age;

    AtlasSmokeWestTransfer(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        level=p.serverLevel();feet=p.position();owner=p.getUUID();
    }
    @Override public List<String> frames(){return FRAMES;}

    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        switch(t.getKey()){
            case "journey.crownatlas.sand.choose" -> a.choices++;
            case "journey.crownatlas.sand.stand" -> a.stands++;
            case "journey.crownatlas.west.transfer.hint" -> a.hints++;
            case "journey.crownatlas.west.transfer.offer" -> a.offers++;
            case "journey.crownatlas.west.transfer.joined" -> a.sworn++;
            case "journey.crownatlas.west.quit" -> a.left++;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void inspect(PlayerInteractEvent.EntityInteract e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||p.serverLevel()!=a.level||!a.owner.equals(p.getUUID()))return;
        var c=WestCampaign.get(a.level);var f=SandFront.get(a.level);
        var soldier=c.scene.fighter(SLOT);long now=a.level.getGameTime();
        if(soldier==null||soldier!=e.getTarget()||!soldier.isAlive()||!a.signed||!a.west.equals(c.batch())||
                !p.hasLineOfSight(soldier)||p.distanceTo(soldier)>3.4||e.getHand()!=InteractionHand.MAIN_HAND||
                !p.getMainHandItem().isEmpty()||soldier.gateSide()!=4||soldier.sandIndex()!=SLOT||
                !SandFront.group(a.west,SLOT).equals(soldier.run())||SandFront.bow(SLOT)||WestColumn.captain(SLOT)||
                f.sideOf(a.owner)!=2||c.fight().ally(a.owner)!=0||p.isShiftKeyDown()!=(a.clicks==1)||a.clicks>=2||
                a.clicks==1&&(a.witness!=soldier||now-a.offered<8||now-a.offered>200)){
            a.fault="unexpected footman, membership or input at "+now;return;
        }
        if(a.clicks++==0){a.witness=soldier;a.offered=now;}
    }
    private void roll(ServerPlayer p,SandFront f,WestCampaign c,long now){
        var w=c.fight();
        if(f.batch()!=null&&ford==null){
            check(f.remaining(now)==SandFront.MUSTER&&f.allegiance(owner)==0,"missed muster");
            ford=f.batch();opened=f.opened()+SandFront.MUSTER;
        }
        if(ford==null)return;
        check(ford.equals(f.batch()),"changed ford");
        flags=f.scene.active();
        if(f.sideOf(owner)!=0&&picked==0){
            check(flags&&f.sideOf(owner)==2&&p.isShiftKeyDown()&&p.distanceToSqr(SandField.watch())<1&&
                    metres>=101,"no volunteer at copper flag");
            picked=now;
        }
        if(w==null){check(now<opened-WestClash.MUSTER,"missed western dispatch");return;}
        check(w.opened()==opened&&WestTransfer.paired(f,c)&&!w.pact()&&!c.met(owner),"wrong battle or officer");
        if(west==null){
            west=c.batch();
            check(!west.equals(ford)&&now==c.started()&&now==opened-WestClash.MUSTER,"wrong departure");
        }
        check(west.equals(c.batch())&&f.pledgedSide(owner)==(picked==0?0:2),"lost colours");
        if(!signed&&picked>0){
            check(f.sideOf(owner)==2&&w.ally(owner)==0,"automatic transfer");
            log("WEST_TRANSFER_CALL ford="+ford+" west="+west+" muster="+f.opened()+" picked="+picked+
                    " march="+c.started()+" war="+opened+" side=2");
            signed=true;
        }
        var soldier=c.scene.fighter(SLOT);
        unit=soldier==null?-1:soldier.getId();
        if(clicks==1){
            check(w.ally(owner)==0&&f.sideOf(owner)==2&&!w.withdrawn(owner),"first question enlisted");
            if(!checkedAsk){
                checkedAsk=true;
                log("WEST_TRANSFER_ASK west="+west+" at="+offered+" actor="+witness.getUUID()+
                        " slot="+SLOT+" shift=false ford=2 ally=0 walked="+metres);
            }
        }
        if(w.ally(owner)!=0&&joined==0){
            check(checkedAsk&&clicks==2&&soldier==witness&&w.ally(owner)==2&&f.sideOf(owner)==0&&
                    p.isShiftKeyDown()&&metres>400&&WestMelee.inside(p.position()),"transfer without the journey");
            joined=now;
            checkRestored(f,c,2);
            log("WEST_TRANSFER_JOIN west="+west+" at="+now+" actor="+witness.getUUID()+
                    " slot="+SLOT+" shift=true ford=0 ally=2");
            admitted=true;
        }
        if(joined==0)return;
        check(f.sideOf(owner)==0&&w.pledgedSide(owner)==2&&w.ally(owner)==(w.withdrawn(owner)?0:2),
                "repeated commission");
        if(!live&&now>=opened&&now>joined&&c.scene.attended(west)){
            check(w.permits(owner,now)&&WestMelee.inside(p.position()),"missing live authorisation");
            int allies=0,enemies=0;
            for(int i=0;i<WestCampaign.COUNT;i++){
                var body=c.scene.fighter(i);
                if(w.hp(i)<=0)continue;
                boolean foe=SandFront.side(i)==1;
                check(body!=null&&body.visibleEnemy()==foe&&body.gateHostile(p)==foe,"wrong allegiance "+i);
                if(foe)enemies++;else allies++;
            }
            check(allies>0&&enemies>0&&allies==w.alive(2)&&enemies==w.alive(1),"phantom formation");
            log("WEST_TRANSFER_LIVE west="+west+" at="+now+" allies="+allies+" enemies="+enemies);
            live=true;
        }
        if(!quit&&w.withdrawn(owner)){
            double range=p.position().distanceTo(WestRoute.CENTER);
            check(live&&range>70&&range<72&&!w.permits(owner,now)&&!w.canPledge(now),"early or incomplete withdrawal");
            log("WEST_TRANSFER_EXIT west="+west+" at="+now+" range="+range+" ally=0");
            quit=true;
        }
    }
    private void checkRestored(SandFront f,WestCampaign c,int expected){
        var fd=SandFront.read(f.save(new CompoundTag()));var wc=WestCampaign.read(c.save(new CompoundTag()));
        check(!fd.locked()&&!wc.locked()&&ford.equals(fd.batch())&&west.equals(wc.batch())&&fd.sideOf(owner)==0&&
                fd.pledgedSide(owner)==2&&WestTransfer.pledge(fd,wc,owner)==2&&wc.fight().ally(owner)==expected,
                "lost pledge after round trip");
    }
    @Override public void sample(ServerPlayer p){
        var c=WestCampaign.get(level);var f=SandFront.get(level);var b=VoyageBook.get(level);
        double stride=p.position().subtract(feet).horizontalDistance();
        check(fault==null&&!c.locked()&&!f.locked()&&!b.locked()&&b.coins(owner)==6&&b.contract(owner)==null&&
                p.serverLevel()==level&&p.getUUID().equals(owner)&&p.isAlive()&&!p.isInWall()&&!p.isPassenger()&&
                !p.isInWaterOrBubble()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.getAbilities().invulnerable&&p.getInventory().isEmpty()&&stride<1.3,
                "transfer survival violation "+p.position()+" "+fault);
        if(tick==0){
            long start=AtlasSmokeWestJoin.skipWait(p,c,save,scratch,seed,WAIT);
            log("WEST_TRANSFER_FIXTURE world="+scratch+" at="+start+" skip=8000 sun="+start+" empty=true silver=6");
            active=new WeakReference<>(this);tick=level.getGameTime();return;
        }
        long now=level.getGameTime();
        check(now==tick+1&&now-level.getDayTime()==WAIT,"non-natural walk");
        metres+=stride;feet=p.position();crouch=p.isShiftKeyDown();
        roll(p,f,c,now);tick=now;
    }
    private boolean go(Minecraft mc,double x,double z,boolean sprint,boolean jumping){
        boolean reached=walk.go(mc,x,z,jumping?1:.32);
        if(mc.options.keyUp.isDown()){
            var p=mc.player;
            mc.options.keySprint.setDown(sprint);
            mc.options.keyJump.setDown(jumping&&p.distanceToSqr(x,p.getY(),z)>100||p.onGround()&&p.horizontalCollision);
        }
        return reached&&mc.player.onGround();
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,int n,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,frames().get(n));
        return !writing;
    }
    private void select(Minecraft mc,BiPredicate<Minecraft,String> shot){
        boolean shift=step==Step.SIGN;
        mc.options.keyShift.setDown(shift);
        var pos=SandField.flag(2).above();
        boolean aim=walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        if(pressed<0){
            if(!flags||!aim||crouch!=shift||mc.player.isShiftKeyDown()!=shift||
                    !(mc.hitResult instanceof BlockHitResult hit)||!pos.equals(hit.getBlockPos()))return;
            pressed=tick;
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);return;
        }
        if(tick-pressed<8)return;
        if(photo(mc,shot,shift?1:0,aim&&(shift?signed&&stands==1&&hints==1:choices==1&&!signed))){
            step=shift?Step.WEST:Step.SIGN;pressed=-1;
        }
    }
    private void approach(Minecraft mc,BiPredicate<Minecraft,String> shot){
        boolean shift=step==Step.CONFIRM;
        var p=mc.player;
        mc.options.keyShift.setDown(shift);
        if(!(mc.level.getEntity(unit) instanceof RoadFighter f)||!f.isAlive())return;
        if(pressed<0&&p.distanceTo(f)>2.8){walk.go(mc,f.getX(),f.getZ(),1.9);return;}
        boolean aim=walk.face(mc,f.getX(),f.getY()+1.15,f.getZ());
        if(pressed<0){
            if(!aim||!p.hasLineOfSight(f)||crouch!=shift||p.isShiftKeyDown()!=shift||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=f)return;
            check(p.getMainHandItem().isEmpty()&&f.gateSide()==4&&!f.visibleEnemy()&&
                    mc.gameMode.interact(p,f,InteractionHand.MAIN_HAND).consumesAction(),"missed footman");
            pressed=tick;
        }
        if(photo(mc,shot,shift?4:3,aim&&tick-pressed>=9&&(shift?admitted&&sworn==1:offers==1&&!admitted))){
            step=shift?Step.BATTLE:Step.CONFIRM;pressed=-1;
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(tick==0||mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        check(mc.screen==null&&mc.options.renderDistance().get()>=8&&++age<2800,"stalled "+step+" feet="+p.position());
        if(age%200==0)log("WEST_TRANSFER_WALK step="+step+" at="+tick+" feet="+p.position()+" offers="+offers+" unit="+unit);
        switch(step){
            case SOUTH->{if(go(mc,11721.5,8209.5,true,false))step=Step.EAST;}
            case EAST->{if(go(mc,11742.5,8209.5,true,false))step=Step.ASK;}
            case ASK,SIGN->select(mc,shot);
            case WEST->{if(go(mc,11726.5,8209.5,true,false))step=Step.CLIMB;}
            case CLIMB->{if(go(mc,11588.5,8107.1,true,true))step=Step.VIEW;}
            case VIEW->{if(photo(mc,shot,2,walk.face(mc,11483.5,79,8029.1)))step=Step.CROSS;}
            case CROSS->{if(go(mc,11483.5,8029.1,true,true))step=Step.APPROACH;}
            case APPROACH->{if(go(mc,11478.55,8027.95,false,false))step=Step.SPEAK;}
            case SPEAK,CONFIRM->approach(mc,shot);
            case BATTLE->{if(photo(mc,shot,5,walk.face(mc,11460.5,79.5,8025)&&live))step=Step.LEAVE;}
            case LEAVE->{if(go(mc,11525.5,8060.5,true,true)&&quit)step=Step.RESULT;}
            case RESULT->{if(photo(mc,shot,6,walk.face(mc,11460.5,80,8024.5)&&left==1))step=Step.DONE;}
            case DONE->{return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var f=SandFront.get(level);var c=WestCampaign.get(level);var b=VoyageBook.get(level);
        checkRestored(f,c,0);
        check(step==Step.DONE&&live&&quit&&left==1&&choices==1&&stands==1&&hints==1&&offers==1&&sworn==1&&
                clicks==2&&fault==null&&p.isAlive()&&b.coins(owner)==6&&p.getInventory().isEmpty()&&
                !b.wages.earned(owner,ford,2)&&!b.wages.earned(owner,west,2)&&
                ReedFront.get(level).service(owner,2).rank()==ReedService.Rank.CIVILIAN,"hidden reward or commission");
        log("REGIONAL_WEST_TRANSFER_OK ford="+ford+" west="+west+" at="+tick+" walked="+metres+
                " clicks=2 transfer=1 ally=0 pledged=2 roundtrip=true silver=6 wage=false rank=civilian");
    }
}
