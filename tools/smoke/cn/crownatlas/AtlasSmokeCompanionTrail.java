package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.BirchGuide.*;

/** The regular 0 -> 1 ticket and inn invitation, then a continuous walk
 * south, across the real lamp trail and up to the existing cake. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCompanionTrail implements AtlasSmokeRegional {
    private static final String PREFIX="regional_companion_trail_";
    private static final List<String> PHOTOS=List.of("desk","road","birch","invite","joined","fork","cloth",
            "point","path","lantern","lodge","meal","bite","back").stream().map(s->PREFIX+s).toList();
    private static final List<Routes.Point> ROAD=RegionalRoads.at(1,Routes.S).line().stream()
            .takeWhile(n->n.z()<-481).toList();
    private static final List<AtlasSmokeWild.Blaze> MARKS=AtlasSmokeWild.blazes();
    private static volatile WeakReference<AtlasSmokeCompanionTrail> active=new WeakReference<>(null);
    private enum Step {COACH,ACCEPT,START,ROAD,FORK,ASK,POINT,SIGHT,MARK,HILL,DOOR,ENTER,WALK_IN,CAKE,BITE,SAVE,BACK}
    private volatile Step step=Step.COACH;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner,guest;
    private volatile AtlasSmokeCompanionHold first;
    private AtlasSmokeFreeMarchSave reopen;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int age,index,asks,photos;
    private volatile int mark,seen,turns,meals,food,after,still;
    private volatile boolean joined,together,returned,raised;
    private volatile double gap;
    private volatile Vec3 feet;
    private Vec3 previous,last;
    private double walked,followed;
    private double forkY=Double.NaN,lampY=Double.NaN;
    private int highSteps;
    private long clock;
    private int beforeBody=-1;
    private boolean writing;
    private volatile boolean sent;

    AtlasSmokeCompanionTrail(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();guest=Wayfarer.stableId(p.serverLevel(),Companion.ID);
        first=new AtlasSmokeCompanionHold(p,save,scratch,seed);
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return PHOTOS;}
    List<String> approachFrames(){return PHOTOS.subList(0,PHOTOS.indexOf(PREFIX+"meal"));}
    boolean atLodge(){return step==Step.WALK_IN;}
    void handOver(ServerPlayer p){
        int climbed=(int)Math.floor(lampY-forkY);
        check(atLodge()&&photos==approachFrames().size()&&seen==8&&asks==3&&turns==1&&meals==0&&
                walked>390&&followed>380&&climbed>=5&&highSteps>0&&bites(p)==0&&
                p.position().distanceToSqr(71.5,101,-562.5)<3&&p.getInventory().isEmpty()&&
                p.serverLevel().getEntity(guest) instanceof Wayfarer w&&Companion.get(p.serverLevel()).present(w),
                "incomplete journey to the porch "+p.position());
        active.clear();
        log("CACHE_APPROACH guest="+guest+" marks=8 asks=3 bites=0 silver=4 walked="+walked+" followed="+followed);
    }
    @SubscribeEvent public static void line(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents t)||
                !t.getKey().equals("chat.type.text")||t.getArgs().length!=2||
                !(t.getArgs()[0] instanceof Component name)||!(name.getContents() instanceof TranslatableContents sender)||
                !sender.getKey().equals("journey.crownatlas.companion.name")||
                !(t.getArgs()[1] instanceof Component words)||!(words.getContents() instanceof TranslatableContents text))return;
        switch(text.getKey()){
            case "journey.crownatlas.companion.trail.turn"->a.turns++;
            case "journey.crownatlas.companion.trail.meal"->a.meals++;
            default->{return;}
        }
        log("TRAIL_HEARD key="+text.getKey()+" words="+words.getString());
    }
    private static int bites(ServerPlayer p){
        var s=p.serverLevel().getBlockState(TABLE);
        check(s.is(Blocks.CAKE),"cake missing");
        return s.getValue(CakeBlock.BITES);
    }
    static CompoundTag receipt(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var c=Companion.get(l);
        var tag=c.save(new CompoundTag());
        check(!c.locked()&&tag.getInt("version")==1&&!tag.contains("holding")&&c.pact().equals(new CompanionPact(p.getUUID(),1))&&
                c.lastFootprint(p.getUUID()).distanceToSqr(p.position())<25&&inside(p.position())&&bites(p)==1&&
                !b.locked()&&b.escorts.live(p.getUUID())==null&&b.coins(p.getUUID())==4&&p.getInventory().isEmpty(),"lost company, cake or fare");
        tag.putInt("food",p.getFoodData().getFoodLevel());
        return tag;
    }
    static void disk(CompoundTag player,CompoundTag saved,CompoundTag receipt,VoyageBook b){
        var key=player.getUUID("UUID");var c=Companion.load(saved);
        var tag=receipt.copy();int food=tag.getInt("food");tag.remove("food");
        check(!b.locked()&&b.coins(key)==4&&b.escorts.live(key)==null&&tag.equals(saved)&&!c.locked()&&
                c.pact().equals(new CompanionPact(key,1))&&player.getList("Inventory",Tag.TAG_COMPOUND).isEmpty()&&
                player.getInt("foodLevel")==food,"bad saved companion or meal");
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE)return;
        var l=p.serverLevel();var c=Companion.get(l);
        if(step==Step.COACH||step==Step.ACCEPT){
            var approach=first;
            if(approach!=null)approach.sample(p);
            if(!owner.equals(c.pact().owner()))return;
        }
        var b=VoyageBook.get(l);
        check(p.getUUID().equals(owner)&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&!p.isPassenger()&&p.getInventory().isEmpty()&&!p.isInWaterOrBubble()&&!p.isInWall()&&
                !b.locked()&&b.escorts.live(owner)==null&&b.coins(owner)==4&&!c.locked()&&c.pact().equals(new CompanionPact(owner,1))&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getGameTime()==l.getDayTime()&&l.getGameTime()>=clock,
                "changed escort, agreement, fare, inventory or time");
        clock=l.getGameTime();
        var w=(Wayfarer)l.getEntity(guest);
        if(step==Step.BACK&&w==null&&!returned)return;
        check(w!=null&&c.present(w)&&!w.isInWall()&&w.isAlive()&&Companion.ID.equals(w.identity()),"lost companion");
        if(!joined){beforeBody=w.getId();joined=true;}
        if(step==Step.BACK){
            check(reopen.done()&&w.getId()!=beforeBody&&bites(p)==1&&p.getFoodData().getFoodLevel()==after,"missing saved meal");
            returned=true;
        }else check(beforeBody==w.getId(),"body replacement");
        gap=p.distanceTo(w);feet=p.position();
        if(previous!=null){
            double d=feet.subtract(previous).horizontalDistance();
            var shift=w.position().subtract(last);
            check(d<5&&shift.horizontalDistance()<.8&&Math.abs(shift.y)<=1.15,"unexpected move "+d+" / "+shift);
            walked+=d;followed+=shift.horizontalDistance();
            if(Double.isFinite(forkY)&&Double.isNaN(lampY)&&shift.y>.61)highSteps++;
            still=d<.004&&shift.lengthSqr()<.00001?still+1:0;
        }
        previous=feet;last=w.position();
        together=gap<=5&&p.onGround()&&w.onGround()&&!w.busy()&&p.hasLineOfSight(w);
        check(turns<=1&&meals<=1,"repeated trail hint");
        if((step==Step.ASK||step==Step.POINT)&&together&&w.activity()==Wayfarer.Activity.WORK){
            var target=Vec3.atCenterOf(goal()).subtract(w.position());
            float yaw=(float)Math.toDegrees(Math.atan2(-target.x,target.z));
            if(Math.abs(Mth.wrapDegrees(w.getYHeadRot()-yaw))<20){
                // Both are grounded, pointing observations. Count complete
                // blocks gained, including steps made over slabs and paths.
                if(mark==0)forkY=w.getY();
                else if(mark==MARKS.size())lampY=w.getY();
                raised=true;
            }
        }
        if(step==Step.SIGHT&&seen==mark&&p.onGround()){
            var at=goal();var eye=p.getEyePosition();var target=Vec3.atCenterOf(at);
            if(p.getLookAngle().dot(target.subtract(eye).normalize())>.995){
                var hit=l.clip(new ClipContext(eye,target,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
                if(hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(at)&&eye.distanceTo(target)<19&&
                        l.getBlockState(at).is(Blocks.ORANGE_WOOL)){
                    log("TRAIL_SIGHT n="+(mark+1)+" from="+feet+" marker="+at+" companion="+last);
                    seen++;
                }
            }
        }
        if(!inside(feet))return;
        int hunger=p.getFoodData().getFoodLevel(),used=bites(p);
        int slices=p.getStats().getValue(Stats.CUSTOM.get(Stats.EAT_CAKE_SLICE));
        check(used==slices&&used<=1,"repeated cake");
        if(used==0){check(after==0,"cake replaced");food=hunger;}
        else{
            check(sent||after>0,"unexpected meal");
            check(food>0&&food<20&&hunger==Math.min(20,food+2),"food "+food+" -> "+hunger);
            after=hunger;
        }
    }
    private void next(Step s){age=0;sent=raised=false;step=s;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,String name,boolean ready){
        if(!writing&&!ready)return false;
        check(PHOTOS.get(photos).equals(PREFIX+name),"unexpected frame "+name);
        writing=!capture.test(mc,PREFIX+name);
        if(!writing)photos++;
        return !writing;
    }
    private boolean move(Minecraft mc,double x,double z,boolean run){
        if(gap>7)return false; // wait for the real walker, do not pull them along
        boolean there=walk.go(mc,x,z,run?.48:.28);
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(run);
            mc.options.keyJump.setDown(mc.player.onGround()&&mc.player.horizontalCollision);
        }
        return there&&mc.player.onGround();
    }
    private BlockPos goal(){return mark==MARKS.size()?LAMP:MARKS.get(mark).cloth();}
    private boolean face(Minecraft mc,BlockPos at,double y){return walk.face(mc,at.getX()+.5,at.getY()+y,at.getZ()+.5);}
    private Wayfarer find(Minecraft mc){
        for(var entity:mc.level.entitiesForRendering())if(entity instanceof Wayfarer w&&guest.equals(w.getUUID()))return w;
        return null;
    }
    private boolean look(Minecraft mc,Wayfarer w){
        return w!=null&&walk.face(mc,w.getX(),w.getY()+1.18,w.getZ());
    }
    private void ask(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(!sent){
            if(age>12&&still>=6&&together&&mc.screen==null){
                sent=true;asks++;KeyMapping.click(EscortClient.PARTY.getKey());
            }
            return;
        }
        if(!(mc.screen instanceof EscortClient.Panel ui))return;
        var note=ui.offer.message();
        check(ui.offer.place()==EscortLedger.Place.FIELD&&ui.offer.cash()==4&&ui.offer.team().count()==0&&
                note!=null&&note.getString().startsWith(bearing(mc.player.position(),goal()).getString())&&
                note.getSiblings().stream().anyMatch(row->row.getContents() instanceof TranslatableContents t&&
                        t.getKey().equals("journey.crownatlas.companion.near")),"missing or wrong direction "+note);
        if(!raised||age<27)return;
        if(asks!=2&&!photo(mc,capture,asks==1?"cloth":"lantern",true))return;
        log("TRAIL_ORDER n="+asks+" target="+(mark==8?"lamp":"cloth"+(mark+1))+" raised=true at="+feet+" gap="+gap);
        ui.onClose();
        next(asks==1?Step.POINT:asks==2?Step.SIGHT:Step.HILL);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.SAVE){if(reopen.rejoin(mc))next(Step.BACK);return false;}
        if(step==Step.COACH){
            first.drive(mc,(client,label)->{
                var name=label.substring("regional_companion_hold_".length());
                boolean written=photo(client,capture,name,true);
                if(written&&name.equals("invite"))next(Step.ACCEPT);
                return written;
            });
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;var w=find(mc);
        walk.stop(mc);
        mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        if(++age%140==0)log("TRAIL_WAIT step="+step+" node="+index+" mark="+mark+" at="+p.position()+
                " actor="+(w==null?null:w.position())+" activity="+(w==null?null:w.activity())+" gap="+gap+
                " notes="+turns+"/"+meals+" food="+p.getFoodData().getFoodLevel()+" seen="+seen+" raised="+raised+" screen="+mc.screen);
        check(age<(step==Step.ROAD?2300:440),"woodland walk stalled "+step+" mark="+mark+" at "+p.position()+" actor="+w);
        switch(step){
            case ACCEPT->{
                if(photo(mc,capture,"joined",age>18&&joined&&together&&look(mc,w))){
                    next(Step.START);first=null;
                }
            }
            case START->{if(move(mc,-87.5,-784.5,false))next(Step.ROAD);}
            case ROAD->{
                if(index<ROAD.size()){
                    var node=ROAD.get(index);
                    if(move(mc,node.x()+.5,node.z()+.5,true))index++;
                }else if(move(mc,-4.5,-480.5,true))next(Step.FORK);
            }
            case FORK->{
                if(photo(mc,capture,"fork",age>12&&together&&turns==1&&face(mc,goal(),.5)))next(Step.ASK);
            }
            case ASK->ask(mc,capture);
            case POINT->{
                if(photo(mc,capture,"point",raised&&look(mc,w)&&w.activity()==Wayfarer.Activity.WORK))next(Step.SIGHT);
            }
            case SIGHT->{
                if(!face(mc,goal(),.5)||seen<=mark)break;
                if(mark!=4||photo(mc,capture,"path",true))next(Step.MARK);
            }
            case MARK->{
                var at=MARKS.get(mark);
                if(move(mc,at.x(),at.z(),false)){
                    mark++;
                    next(mark==4||mark==8?Step.ASK:Step.SIGHT);
                }
            }
            case HILL->{if(move(mc,68.5,-558.5,false))next(Step.DOOR);}
            case DOOR->{if(move(mc,71.5,-562.5,false))next(Step.ENTER);}
            case ENTER->{
                if(photo(mc,capture,"lodge",age>10&&face(mc,LAMP,.5)&&mc.level.getBlockState(LAMP).is(Blocks.LANTERN)))
                    next(Step.WALK_IN);
            }
            case WALK_IN->{if(move(mc,71.5,-570.5,false))next(Step.CAKE);}
            case CAKE->{
                if(!sent){
                    boolean aimed=face(mc,TABLE,.24)&&mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(TABLE);
                    if(!photo(mc,capture,"meal",together&&meals==1&&food>0&&food<20&&aimed))break;
                    sent=true;
                    KeyMapping.click(mc.options.keyUse.getKey());
                }else if(after>0&&photo(mc,capture,"bite",mc.level.getBlockState(TABLE).getValue(CakeBlock.BITES)==1)){
                    log("TRAIL_SLICE bites=1 food="+food+"->"+after+" at="+feet);
                    next(Step.BITE);
                }
            }
            case BITE->{
                if(age>35&&still>=20&&together){
                    reopen=AtlasSmokeFreeMarchSave.guided(mc,save,scratch,seed);
                    next(Step.SAVE);
                }
            }
            case BACK->{return photo(mc,capture,"back",returned&&age>20&&together&&look(mc,w));}
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        receipt(p);
        int sprint=p.getStats().getValue(Stats.CUSTOM.get(Stats.SPRINT_ONE_CM));
        int climbed=(int)Math.floor(lampY-forkY);
        log("TRAIL_ASCENT forkY="+forkY+" lampY="+lampY+" blocks="+climbed+" highSteps="+highSteps);
        check(Double.isFinite(lampY-forkY)&&climbed>=5&&highSteps>0,"missing supported climb");
        check(photos==PHOTOS.size()&&step==Step.BACK&&seen==8&&asks==3&&turns==1&&meals==1&&
                after>food&&reopen.done()&&returned&&together&&walked>399&&followed>395&&sprint>23500&&
                p.serverLevel().getEntity(guest) instanceof Wayfarer w&&Companion.get(p.serverLevel()).present(w),
                "missing trail evidence "+step+" photos="+photos+" marks="+seen+" asks="+asks+" hints="+turns+"/"+meals+
                " meal="+food+"->"+after+" reload="+reopen.done()+"/"+returned+" together="+together+
                " walked="+walked+" followed="+followed+" sprint="+sprint);
        active.clear();
        log("REGIONAL_COMPANION_TRAIL_OK guest="+guest+" marks=8 asks=3 hints=2 bites=1 silver=4 revision=1 reloaded=true"+
                " walked="+walked+" followed="+followed+" climbs="+climbed+" sprintCm="+sprint);
    }
}
