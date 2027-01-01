package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.LIMIT;

/** Same survival purchase, sword strike, commission and reload as the hire
 * route. Only after an actual paid victory may this isolated server omit
 * the unused part of that truce. Both battles run at their normal pace. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSandReserve implements AtlasSmokeRegional {
    private enum Step { FIRST,REST,LOOK,JOIN,REGULAR,OFFER,ACCEPT,REVIEW,CANCEL,AGAIN,ADOPT,
        SAVE,RELOAD,WATCH,MARK,FLAG,SIGNAL,ADVANCE,SCREEN,SAFE,SWEEP,FINISH,DONE }
    private static final Vec3 WATCH=SandField.watch(),CENTER=SandField.center();
    private final String prefix;
    private final AtlasSmokeSandFlank flank;
    private static volatile AtlasSmokeSandReserve active;
    private final AtlasSmokeSandJoin first;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID player;
    private final UUID[] identities=new UUID[LIMIT];
    private final RoadFighter[] bodies=new RoadFighter[LIMIT];
    private final Vec3[] before=new Vec3[LIMIT],last=new Vec3[LIMIT];
    private final float[] hp=new float[LIMIT];
    private final int[] arrows=new int[LIMIT],steps=new int[2];
    private final double[] east=new double[2],origin=new double[2],motion=new double[2];
    private ServerLevel level;
    private UUID original,batch;
    private Vec3 feet;
    private long skip,opened,war;
    private int wear,stable,damage;
    private double drift,jump;
    private volatile Step step=Step.FIRST;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile long clock,click=-1,elapsed,signal=-1;
    private volatile boolean crouch,formed,joined,restored,held,moved,closed;
    private volatile int changes;
    private int age,clicks,earned,hints,waiting,sent;
    private boolean writing;
    private String reply;

    AtlasSmokeSandReserve(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,false);
    }
    AtlasSmokeSandReserve(ServerPlayer p,Path save,String scratch,long seed,boolean sweep){
        prefix=sweep?"regional_sand_flank_":"regional_sand_reserve_";
        flank=sweep?new AtlasSmokeSandFlank():null;
        this.save=save;this.scratch=scratch;this.seed=seed;player=p.getUUID();
        first=new AtlasSmokeSandJoin(p,save,scratch,seed);
        active=this;
    }
    @Override public List<String> frames(){
        var frames=new ArrayList<>(first.frames());
        for(var name:List.of("normal","offer","cancel","accept","return","hold"))frames.add(prefix+name);
        if(flank!=null)frames.add(prefix+"flag");
        frames.add(prefix+"sent");frames.add(prefix+"advance");
        if(flank!=null){frames.add(prefix+"screen");frames.add(prefix+"sweep");}
        frames.add(prefix+"result");
        return frames;
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents m))return;
        if(a.flank!=null&&a.flank.message(m.getKey()))return;
        switch(m.getKey()){
            case "journey.crownatlas.sand.reserve.earned"->a.earned++;
            case "journey.crownatlas.sand.reserve.hint"->a.hints++;
            case "journey.crownatlas.sand.reserve.waiting"->a.waiting++;
            case "journey.crownatlas.sand.reserve.sent"->a.sent++;
            case "journey.crownatlas.sand.flank.sent"->{if(a.flank!=null)a.sent++;}
        }
        if(a.click>=0&&m.getKey().startsWith("journey.crownatlas.sand.")&&
                !m.getKey().endsWith(".hint"))a.reply=m.getKey();
    }
    private void afterHire(ServerPlayer p){
        first.verify(p);
        level=p.serverLevel();feet=p.position();
        var server=level.getServer();var f=SandFront.get(level);var b=VoyageBook.get(level);
        long now=level.getGameTime(),left=f.remaining(now);
        original=f.batch();wear=p.getInventory().getItem(0).getDamageValue();
        check(Boolean.getBoolean("atlas.smoke")&&server.isSingleplayerOwner(p.getGameProfile())&&
                RoadCamp.single(level)&&level.getSeed()==seed&&server.getWorldData().getLevelName().equals(scratch)&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                Files.isRegularFile(save.resolve(".atlas-hire"),LinkOption.NOFOLLOW_LINKS)&&
                now==level.getDayTime()&&p.onGround()&&p.distanceToSqr(WATCH)<1&&
                f.phase()==Phase.TRUCE&&f.owner()==1&&f.reserve.side()==0&&b.wages.paid(player,original)&&
                b.wages.earned(player,original,1)&&b.coins(player)==7&&wear>0&&earned==1&&
                left>1&&left<=SandFront.REST,"requires a paid Wheat victory in the isolated hire world");
        // The clock changes here once. No edits to daylight, volunteers,
        // flag, payment, NPCs or the battle's saved opening/closing times.
        skip=left-1;opened=now+left;
        server.getWorldData().overworldData().setGameTime(opened-1);
        check(level.getGameTime()==opened-1&&level.getDayTime()==now,"wrong truce skip");
        log("RESERVE_CLOCK world="+scratch+" localQA=true batch="+original+" closed="+f.tick()+
                " at="+now+" skipped="+skip+" opening="+opened+" silver=7");
        clock=opened-1;
    }
    static void checkpoint(VoyageBook b,SandFront f,UUID player,long now){
        var win=b.wages.previous(b,f,player);
        check(!b.locked()&&!f.locked()&&win!=null&&win.victory()&&win.side()==1&&b.coins(player)==7&&
                f.phase()==Phase.STANDOFF&&f.remaining(now)>0&&f.sideOf(player)==1&&
                f.reserve.sponsor(player,1)&&f.reserve.signalTick()<0&&f.reserve.eligible(b,player,1,now)&&
                f.alive(1)==12&&f.alive(2)==12&&f.arrows(1)==32&&f.arrows(2)==32,"missing conserved proposal");
        for(int i=0;i<LIMIT;i++)check(f.last(i)!=null&&f.last(i).distanceToSqr(SandField.post(i))<1.5&&
                f.hp(i)==20&&f.effort(i)!=null,"missing saved rank "+i);
    }
    private void player(ServerPlayer p,VoyageBook b,SandFront f,long now){
        var bag=p.getInventory();var blade=bag.getItem(0);
        check(p.serverLevel()==level&&p.getUUID().equals(player)&&!p.isPassenger()&&p.isAlive()&&
                !p.getAbilities().invulnerable&&!p.getAbilities().mayfly&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getHealth()>0&&p.getHealth()<=20&&
                p.position().subtract(feet).horizontalDistance()<1.6&&p.distanceToSqr(CENTER)<55*55&&
                now==clock+1&&now==level.getDayTime()+skip&&!f.locked()&&!b.locked()&&
                b.coins(player)==7&&b.wages.paid(player,original)&&!b.wages.earned(player,f.batch(),1)&&
                b.escorts.live(player)==null&&b.contract(player)==null&&b.mounts.owned(player)==null&&
                bag.selected==1&&blade.is(Items.IRON_SWORD)&&blade.getCount()==1&&!blade.isEnchanted()&&
                blade.getDamageValue()==wear,"changed volunteer, gear, funds or clock at "+now+" after "+clock);
        for(int i=1;i<bag.getContainerSize();i++)check(bag.getItem(i).isEmpty(),"unexpected supply "+i);
        feet=p.position();crouch=p.isShiftKeyDown();
    }
    private void roll(SandFront f,long now){
        if(!f.scene.active()){
            check(bodies[0]==null&&now-opened<SandFront.MUSTER-100,"lost muster");return;
        }
        boolean posted=true;
        for(int i=0;i<LIMIT;i++){
            var u=f.scene.fighter(i);var group=SandFront.group(batch,i);
            check(u!=null&&u.isAlive()&&u.getHealth()==20&&f.hp(i)==20&&u.sandIndex()==i&&
                    u.run().equals(group)&&u.owner().equals(player)&&u.slot()==i%6&&u.gateSide()==SandFront.side(i)+2&&
                    u.getUUID().equals(RoadFighter.id(level,group,i%6))&&level.getEntity(u.getUUID())==u&&
                    u.getMainHandItem().is(Items.BOW)==SandFront.bow(i)&&!u.visibleEnemy()&&
                    (bodies[i]==null||bodies[i]==u),"incomplete or replaced rank "+i);
            if(identities[i]==null)identities[i]=u.getUUID();
            check(identities[i].equals(u.getUUID()),"different soldier after reload "+i);
            bodies[i]=u;last[i]=u.position();hp[i]=20;
            if(reload!=null)check(before[i]!=null&&last[i].distanceToSqr(before[i])<.04,"shifted saved feet "+i);
            posted&=u.onGround()&&last[i].distanceToSqr(SandField.post(i))<1.5&&f.last(i)!=null&&
                    last[i].distanceToSqr(f.last(i))<.0001;
        }
        stable=posted?stable+1:0;
        if(stable>=12&&!formed){
            formed=true;
            System.arraycopy(last,0,before,0,LIMIT);
            log("RESERVE_OPEN batch="+batch+" original="+original+" at="+opened+" soldiers=24 normal=true");
        }
        if(reload!=null&&stable>=8&&!restored){
            check(f.reserve.sponsor(player,1)&&f.reserve.signalTick()<0&&changes==3,"lost accepted suggestion");
            log("RESERVE_RETURN batch="+batch+" uuid=24 feet=24 side=1 remaining="+f.remaining(now));
            restored=true;
        }
    }
    private void proposal(SandFront f,VoyageBook b,long now){
        check(f.alive(1)==12&&f.alive(2)==12&&f.arrows(1)==32&&f.arrows(2)==32&&
                f.reserve.signalTick()==-1&&feet.distanceToSqr(WATCH)<1,"not at intact standard");
        if(!joined&&f.sideOf(player)!=0){
            check(step==Step.JOIN&&click>=0&&crouch&&f.reserve.eligible(b,player,1,now),"no volunteer confirmation");
            joined=true;
        }
        check(f.allegiance(player)==(joined?1:0),"changed volunteer");
        if(f.reserve.side()!=(changes%2)){
            check(changes<3&&step==(changes==0?Step.ACCEPT:changes==1?Step.CANCEL:Step.ADOPT)&&click>=0&&crouch&&
                    f.reserve.side()==1-changes%2,"unrequested formation change");
            log("RESERVE_PLAN batch="+batch+" change="+(++changes)+" reserve="+f.reserve.side()+" at="+now);
        }
        if(f.reserve.side()==1)check(f.reserve.sponsor(player,1),"wrong adviser");
        roll(f,now);
    }
    private void action(SandFront f,long now){
        if(war==0){
            check(now==opened+SandFront.MUSTER&&formed&&restored&&f.alive(1)==12&&f.alive(2)==12&&
                    f.reserve.remaining(now)==SandReserve.AUTO&&feet.distanceToSqr(WATCH)<1,"incomplete second muster");
            war=now;
        }
        check(f.scene.active()&&f.reserve.sponsor(player,1)&&f.sideOf(player)==1,"lost front or volunteer");
        long t=now-war;
        if(signal<0&&f.reserve.signalTick()>=0){
            long at=f.reserve.signalTick();
            check(step==Step.SIGNAL&&held&&click>=0&&crouch&&at>=click&&at<=now&&at-war>=150&&
                    at-war<SandReserve.AUTO&&feet.distanceToSqr(WATCH)<1,"nonlocal or unconfirmed signal");
            origin[0]=last[1].z;origin[1]=last[7].z;
            log("RESERVE_SIGNAL batch="+batch+" at="+at+" elapsed="+(at-war)+" side=1");
            signal=at;
        }
        check(signal==f.reserve.signalTick()&&f.reserve.remaining(now)==(signal<0?SandReserve.AUTO-t:0),
                "timer restarted or unexpected auto-release");
        for(int i=0;i<LIMIT;i++){
            float life=f.hp(i);
            check(life<=hp[i]&&f.spent(i)>=arrows[i],"regenerated roster "+i);
            if(life<hp[i])damage++;
            hp[i]=life;arrows[i]=f.spent(i);
            if(life==0){check(!bodies[i].isAlive(),"replacement on death");continue;}
            var u=f.scene.fighter(i);
            check(u==bodies[i]&&u.getUUID().equals(identities[i])&&u.isAlive()&&u.getHealth()==life&&
                    u.visibleEnemy()==(SandFront.side(i)==2),"changed live soldier "+i);
            var pos=u.position();
            if(i==13||i==19){
                int j=(i-13)/6;east[j]=Math.max(east[j],pos.z-before[i].z);
            }
            if(i==1||i==7){
                int j=(i-1)/6;
                double stride=pos.subtract(last[i]).horizontalDistance();
                jump=Math.max(jump,stride);
                check(stride<1.6&&f.reserve.holding(i,now)==(signal<0),"jumping or wrongly released soldier "+i);
                if(signal<0)drift=Math.max(drift,pos.subtract(before[i]).horizontalDistance());
                else{
                    if(pos.z>last[i].z+.01)steps[j]++;
                    motion[j]=Math.max(motion[j],pos.z-origin[j]);
                }
            }
            last[i]=pos;
        }
        if(signal<0){
            check(f.hp(1)>0&&f.hp(7)>0&&drift<2,"west advanced before signal "+drift);
            if(!held&&t>=125&&Math.min(east[0],east[1])>4){
                log("RESERVE_HELD batch="+batch+" war="+war+" elapsed="+t+" slots=1,7 max="+drift+
                        " east13="+east[0]+" east19="+east[1]);
                held=true;
            }
        }else if(!moved&&Math.min(steps[0],steps[1])>=8&&Math.min(motion[0],motion[1])>3){
            check(now-signal<=140,"late advance");
            log("RESERVE_WALK batch="+batch+" ticks="+(now-signal)+" west1="+motion[0]+" west7="+motion[1]+
                    " strides="+steps[0]+","+steps[1]+" maxStep="+jump+" sameBodies=true");
            moved=true;
        }
        if(flank!=null)flank.sample(f,now,signal,before);
        elapsed=t;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.FIRST){first.sample(p);return;}
        if(step==Step.SAVE||reload!=null&&(!reload.done()||p.isRemoved()))return;
        if(original==null){afterHire(p);return;}
        if(reload!=null&&level!=p.serverLevel()){
            check(!restored&&feet.distanceToSqr(p.position())<.04,"unexpected returning volunteer");
            level=p.serverLevel();clock=level.getGameTime()-1;stable=0;Arrays.fill(bodies,null);
        }
        var f=SandFront.get(level);var b=VoyageBook.get(level);long now=level.getGameTime();
        player(p,b,f,now);
        if(batch==null){
            check(now==opened&&f.phase()==Phase.STANDOFF&&f.opened()==opened&&!original.equals(f.batch())&&
                    f.allegiance(player)==0&&f.reserve.side()==0,"wrong battle before new sign-up");
            batch=f.batch();
        }
        check(batch.equals(f.batch()),"changed battle");
        if(f.phase()==Phase.STANDOFF)proposal(f,b,now);
        else if(f.phase()==Phase.WAR)action(f,now);
        else{
            check(f.phase()==Phase.TRUCE&&f.reserve.side()==0&&f.allegiance(player)==0&&!f.scene.active()&&
                    moved&&damage>0&&f.tick()>war&&f.tick()-war<=SandFront.BATTLE,"missing muster outcome");
            closed=true;
        }
        clock=now;
    }

    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String key,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,prefix+key);
        return !writing;
    }
    private void move(Step to){step=to;click=-1;reply=null;age=0;}
    private boolean face(Minecraft mc){return walk.face(mc,CENTER.x-3,70.5,CENTER.z-8);}
    private void use(Minecraft mc,BiPredicate<Minecraft,String> shot){
        boolean pole=step==Step.LOOK||step==Step.JOIN;
        boolean sneak=step==Step.JOIN||step==Step.ACCEPT||step==Step.CANCEL||step==Step.ADOPT||step==Step.SIGNAL;
        var pos=flank!=null&&(step==Step.FLAG||step==Step.SIGNAL)?SandColors.hem(1):
                pole?SandField.flag(1).above():SandField.flag(1);
        mc.options.keyShift.setDown(sneak);
        boolean aim=walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        if(click<0){
            if(!formed||!aim||crouch!=sneak||mc.player.isShiftKeyDown()!=sneak||
                    !mc.player.getMainHandItem().isEmpty()||!(mc.hitResult instanceof BlockHitResult hit)||
                    !pos.equals(hit.getBlockPos()))return;
            click=clock;clicks++;
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
            return;
        }
        if(clock-click<8||reply==null)return;
        switch(step){
            case LOOK->{if(reply.endsWith(".choose")&&!joined)move(Step.JOIN);}
            case JOIN->{if(reply.endsWith(".stand")&&joined&&hints==1)move(Step.REGULAR);}
            case OFFER->{if(photo(mc,shot,"offer",aim&&reply.endsWith(".reserve.offer")&&changes==0))move(Step.ACCEPT);}
            case ACCEPT->{if(reply.endsWith(".reserve.accepted")&&changes==1)move(Step.REVIEW);}
            case REVIEW->{if(reply.endsWith(".reserve.cancel")&&changes==1)move(Step.CANCEL);}
            case CANCEL->{if(photo(mc,shot,"cancel",aim&&reply.endsWith(".reserve.normal")&&changes==2))move(Step.AGAIN);}
            case AGAIN->{if(reply.endsWith(".reserve.offer")&&changes==2)move(Step.ADOPT);}
            case ADOPT->{if(photo(mc,shot,"accept",aim&&reply.endsWith(".reserve.accepted")&&changes==3))move(Step.SAVE);}
            case FLAG->{if(photo(mc,shot,"flag",aim&&reply.endsWith(".flank.offer")&&signal<0))move(Step.SIGNAL);}
            case SIGNAL->{if(photo(mc,shot,"sent",aim&&reply.endsWith(flank==null?".reserve.sent":".flank.sent")&&
                    signal>=0&&sent==1))move(Step.ADVANCE);}
            default->throw new AssertionError(step);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.FIRST){if(first.drive(mc,shot))move(Step.REST);return false;}
        if(step==Step.SAVE){
            mc.options.keyShift.setDown(false);
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.RESERVE);
            if(reload.rejoin(mc))move(Step.RELOAD);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);mc.options.keyDown.setDown(false);
        if(++age%220==0)log("RESERVE_WAIT step="+step+" clock="+clock+" elapsed="+elapsed+" reply="+reply+
                " hit="+mc.hitResult+" changes="+changes+" formed="+formed);
        check(age<1900,"stalled reserve "+step+" at "+clock+" "+reply);
        switch(step){
            case REST->{if(formed)move(Step.LOOK);}
            case LOOK,JOIN,OFFER,ACCEPT,REVIEW,CANCEL,AGAIN,ADOPT,FLAG,SIGNAL->use(mc,shot);
            case REGULAR->{if(photo(mc,shot,"normal",face(mc)&&joined&&changes==0))move(Step.OFFER);}
            case RELOAD->{if(photo(mc,shot,"return",face(mc)&&restored))move(Step.WATCH);}
            case WATCH->{if(photo(mc,shot,"hold",face(mc)&&held&&waiting==1))move(Step.MARK);}
            case MARK->{if(face(mc)&&elapsed>=165&&(flank==null||flank.hint()))move(flank==null?Step.SIGNAL:Step.FLAG);}
            case ADVANCE->{
                boolean turned=flank==null?face(mc):walk.face(mc,CENTER.x-11,70.5,CENTER.z-8)&&flank.crossed();
                if(photo(mc,shot,"advance",turned&&moved))move(flank==null?Step.SAFE:Step.SCREEN);
            }
            case SCREEN->{
                if(photo(mc,shot,"screen",walk.face(mc,CENTER.x-10,70,CENTER.z+1)&&flank.answered()))move(Step.SAFE);
            }
            case SAFE->{if(walk.go(mc,11728.5,WATCH.z,.55)&&mc.player.onGround())move(flank==null?Step.FINISH:Step.SWEEP);}
            case SWEEP->{
                if(photo(mc,shot,"sweep",walk.face(mc,CENTER.x-9,70,CENTER.z+4)&&flank.contact()))move(Step.FINISH);
            }
            case FINISH->{
                boolean aim=walk.face(mc,CENTER.x,CENTER.y+1.25,CENTER.z);
                if(photo(mc,shot,"result",aim&&closed&&sent==1))move(Step.DONE);
            }
            case DONE->{return age>=12&&mc.screen==null&&mc.player.onGround();}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var f=SandFront.get(level);var b=VoyageBook.get(level);var east=ReedFront.get(level).service(player,1);
        check(step==Step.DONE&&earned==1&&hints==1&&changes==3&&restored&&waiting==1&&held&&sent==1&&moved&&
                clicks==(flank==null?9:10)&&closed&&f.phase()==Phase.TRUCE&&f.reserve.side()==0&&f.allegiance(player)==0&&
                b.wages.paid(player,original)&&b.wages.quote(b,f,player,1,clock)==null&&b.coins(player)==7&&
                east.rank()==ReedService.Rank.CIVILIAN&&east.merit()==0&&!east.pending()&&
                !SandField.inside(p.position())&&p.isAlive(),"incomplete reserve evidence");
        if(flank!=null)flank.verify(f,clicks);
        log("REGIONAL_SAND_RESERVE_OK batch="+batch+" original="+original+" owner="+f.owner()+
                " damage="+damage+" changes=3 saved=true manual=1 freshWages=0 civilian=true silver=7 wear="+wear);
    }
}
