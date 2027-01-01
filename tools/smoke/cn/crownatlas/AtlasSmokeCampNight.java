package cn.crownatlas;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;

/** One dusk preset. The only clock advance after the first frame must be
 * the completed, uninterrupted rest, including across both native reopens. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCampNight implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_biv_lane","regional_biv_tents","regional_biv_roll",
            "regional_biv_cancel","regional_biv_reopen","regional_biv_dawn","regional_biv_exit");
    private static final double[][] ROAD={{.5,143.5},{-3.5,160.5},{-15.5,184.5},{-30.5,208.5},
            {-47.5,232.5},{-63.5,256.5},{-69.5,268.5},{-77.5,285.5}};
    private static final double[][] LANE={{-89.5,283.5},{-99.5,280.5},{-104.5,279.5}};
    private static final BlockPos ROLL=new BlockPos(-113,89,272);
    private enum Step { ROAD,FORK,LANE,TENTS,ENTRY,HOME,OFFER,CONFIRM,LEAVE,SAVE,RETURN,DAWN,DAY,EXIT,END }
    private static volatile AtlasSmokeCampNight active;
    private final Path save;
    private final String scratch;
    private final long seed,base;
    private final UUID owner;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.ROAD;
    private volatile int hints,offers,attempts,cancelled,dawns,days;
    private volatile boolean crouching;
    private volatile long elapsed,raw;
    private volatile Vec3 atRest;
    private int point,age,shot,pass;
    private boolean writing,used;
    private double metres;
    private Vec3 previous;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeCampNight(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        var l=p.serverLevel();
        owner=p.getUUID();base=l.getGameTime();previous=p.position();
        // The dusk fixture sets its starting hour via the standard fixed-light
        // path. From this exact sample onward the vanilla sun must move.
        var daylight=l.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT);
        daylight.set(true,l.getServer());
        check(daylight.get(),"no daylight cycle");
        check(p.blockPosition().equals(FirstStop.MAIN.feet())&&l.getDayTime()==12600&&
                VoyageBook.get(l).elapsed==0,"wrong camp start");
        unchanged(p);
        active=this;
        log("BIV_START fixture=dusk clock=12600 origin=green silver=6 respawn=false raw="+base);
    }
    @Override public List<String> frames(){return SHOTS;}
    @SubscribeEvent public static void receive(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        switch(t.getKey()){
            case "journey.crownatlas.bivouac.hint"->a.hints++;
            case "journey.crownatlas.bivouac.offer"->a.offers++;
            case "journey.crownatlas.bivouac.wait"->a.attempts++;
            case "journey.crownatlas.bivouac.cancel"->a.cancelled++;
            case "journey.crownatlas.bivouac.dawn"->a.dawns++;
            case "journey.crownatlas.bivouac.day"->a.days++;
        }
    }
    private static void unchanged(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(p.isAlive()&&!p.isPassenger()&&!p.isSleeping()&&!p.getAbilities().mayfly&&!p.isInWall()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getRespawnPosition()==null&&
                l.getSharedSpawnPos().equals(FirstStop.MAIN.feet())&&p.getInventory().isEmpty()&&p.getHealth()==20&&
                !b.locked()&&b.coins(p.getUUID())==6,"changed spawn, inventory or health "+p.position());
    }
    static void restore(ServerPlayer p,boolean dawn){
        unchanged(p);
        var l=p.serverLevel();
        check(Bivouac.Roll.SE.beside(p.position())&&Bivouac.Roll.SE.intact(l)&&
                (VoyageBook.get(l).elapsed>0)==dawn&&HouseholdPlan.daytime(l.getDayTime())==dawn,
                "wrong camp, stock or clock after save");
    }
    static long disk(Path path,UUID owner,CompoundTag world,CompoundTag p,boolean dawn)throws IOException{
        check(!p.contains("SpawnX")&&!p.contains("SpawnY")&&!p.contains("SpawnZ")&&p.getFloat("Health")==20&&
                p.getList("Inventory",Tag.TAG_COMPOUND).isEmpty()&&HouseholdPlan.daytime(world.getLong("DayTime"))==dawn,
                "respawn, inventory or day changed on disk");
        if(!dawn&&!Files.exists(path))return 0;
        var b=VoyageBook.read(NbtIo.readCompressed(path.toFile()).getCompound("data"));
        check(!b.locked()&&b.coins(owner)==6&&(b.elapsed>0)==dawn,"bad overnight ledger");
        return b.elapsed;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        unchanged(p);
        var l=p.serverLevel();var b=VoyageBook.get(l);
        var at=p.position();var now=l.getGameTime();var clock=l.getDayTime();
        double d=at.subtract(previous).horizontalDistance();
        check(owner.equals(p.getUUID())&&d<1.3&&clock==12600+now-base+b.elapsed&&
                b.travelTime(now)==now+b.elapsed&&now>=raw,"unexpected jump at "+at+" raw="+now+" day="+clock);
        metres+=d;previous=at;raw=now;crouching=p.isShiftKeyDown();
        if(b.elapsed!=elapsed){
            check(step==Step.DAWN&&elapsed==0&&b.elapsed>0&&b.elapsed<11400&&clock>=24000&&clock<=24002&&
                    HouseholdPlan.daytime(clock)&&atRest!=null&&atRest.distanceToSqr(at)<.04,"invalid passage "+clock);
            log("BIV_DAWN elapsed="+b.elapsed+" raw="+now+" day="+clock+" stationary=true hp=20 respawn=false");
            elapsed=b.elapsed;
        }
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        unchanged(p);
        check(shot==SHOTS.size()&&attempts==3&&offers==3&&cancelled==1&&dawns==1&&days==1&&
                pass==2&&hints>=1&&elapsed>0&&elapsed==VoyageBook.get(p.serverLevel()).elapsed&&
                p.onGround()&&p.getX()>-106&&metres>263&&metres<325,
                "incomplete bivouac "+metres+" "+hints+" "+attempts+" "+cancelled+" "+p.position());
        log("REGIONAL_BIV_OK attempts=3 move=cancel logout=cancel dawn=1 replay=false respawn=false"+
                " silver=6 inventory=0 hp=20 elapsed="+elapsed+" walked="+metres);
    }
    private void set(Step s){step=s;age=point=0;used=false;}
    private boolean go(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.265);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean follow(Minecraft mc,double[][] road){
        return go(mc,road[point][0],road[point][1])&&++point==road.length;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> write,boolean can){
        if(!writing&&!can)return false;
        writing=!write.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private void tap(Minecraft mc,boolean shift){
        mc.options.keyShift.setDown(shift);
        if(!walk.face(mc,-112.5,89.5,272.5)||age<10||used||shift!=crouching||mc.player.isShiftKeyDown()!=shift||
                !(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(ROLL))return;
        check(mc.player.getMainHandItem().isEmpty()&&mc.player.onGround(),"wrong camp use");
        used=true;
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
    }
    private void pause(Minecraft mc,boolean dawn){
        mc.options.keyShift.setDown(false);
        reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,dawn
                ?AtlasSmokeFreeMarchSave.Stop.CAMP_PASS:AtlasSmokeFreeMarchSave.Stop.CAMP_BREAK);
        set(Step.SAVE);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))set(pass==1?Step.RETURN:Step.DAY);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(step!=Step.CONFIRM)mc.options.keyShift.setDown(false);
        if(++age%260==0)log("BIV_WAIT step="+step+" point="+point+" feet="+p.position()+" hit="+mc.hitResult+
                " hint="+hints+" offer="+offers+" attempts="+attempts+" elapsed="+elapsed);
        check(age<(step==Step.ROAD?1950:460),"camp timeout "+step+" feet="+p.position()+" shot="+shot+" pass="+pass);
        switch(step){
            case ROAD->{if(follow(mc,ROAD))set(Step.FORK);}
            case FORK->{
                if(photo(mc,write,walk.face(mc,-84.5,91,290.5)&&age>18))set(Step.LANE);
            }
            case LANE->{if(follow(mc,LANE))set(Step.TENTS);}
            case TENTS->{
                if(photo(mc,write,walk.face(mc,-115.5,90,279.5)&&age>15)){
                    check(hints==1,"no south trail hint");
                    log("BIV_ROAD hint=1 west=true feet="+p.position());
                    set(Step.ENTRY);
                }
            }
            case ENTRY->{if(go(mc,-104.5,270.5))set(Step.HOME);}
            case HOME->{if(go(mc,-112.5,270.5))set(Step.OFFER);}
            case OFFER->{
                tap(mc,false);
                if(!used||offers!=pass+1||age<(pass==0?92:21))break;
                if(pass==0){
                    if(!photo(mc,write,true))break;
                    check(elapsed==0&&attempts==0,"unconfirmed skip");
                    log("BIV_OFFER alone=true elapsed=0");
                }
                set(Step.CONFIRM);
            }
            case CONFIRM->{
                tap(mc,true);
                if(!used||attempts!=pass+1)break;
                if(pass==0)set(Step.LEAVE);
                else if(pass==1)pause(mc,false);
                else{atRest=p.position();set(Step.DAWN);}
            }
            case LEAVE->{
                if(go(mc,-110.5,270.5)&&cancelled==1&&age>22&&photo(mc,write,true)){
                    check(elapsed==0,"movement advanced clock");
                    log("BIV_CANCEL movement=true elapsed=0");pass=1;set(Step.HOME);
                }
            }
            case RETURN->{
                if(photo(mc,write,walk.face(mc,-112.5,89.5,272.5)&&age>82)){
                    check(elapsed==0&&dawns==0,"interrupted rest resumed");
                    log("BIV_RETURN interrupted=true elapsed=0");
                    pass=2;set(Step.OFFER);
                }
            }
            case DAWN->{
                if(photo(mc,write,walk.face(mc,-105.5,90.5,270.5)&&elapsed>0&&dawns==1)){
                    pause(mc,true);
                }
            }
            case DAY->{
                tap(mc,false);
                if(used&&days==1&&age>25){
                    log("BIV_DAY refused=true elapsed="+elapsed);set(Step.EXIT);
                }
            }
            case EXIT->{if(go(mc,-104.5,270.5))set(Step.END);}
            case END->{if(photo(mc,write,walk.face(mc,-92.5,90,279.5)&&age>18))return true;}
        }
        return false;
    }
}
