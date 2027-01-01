package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.LIMIT;

/** Walk behind the west file, wait for a natural wound and help without
 * swinging a weapon. Clocks, actors, health and funds are observation-only. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSandAid implements AtlasSmokeRegional {
    private enum Step { SOUTH,EAST,ASK,JOIN,LINE,SEEK,QUOTE,CONFIRM,HOLD,PROOF,RETRY,
        ESCAPE,ROAD,RESULT,SAVE,RETURN,DONE }
    private static final String PREFIX="regional_sand_aid_",TEXT="journey.crownatlas.sand.";
    private static final Vec3 WATCH=SandField.watch(),CENTER=SandField.center();
    private static volatile AtlasSmokeSandAid active;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID player;
    private final int[] wounded=new int[LIMIT],ids=new int[LIMIT];
    private ServerLevel level;
    private UUID batch;
    private Vec3 feet;
    private double walked;
    private long opening;
    private int attacks,marks;
    private CompoundTag outcome;
    private volatile Phase phase=Phase.PEACE;
    private volatile long clock;
    private volatile int stance,injured=-1,winner=-1;
    private volatile boolean crouched,formed,away,restored;
    private volatile Step step=Step.SOUTH;
    private volatile int selected=-1;
    private int age,looks,stood,hints,prices,started,stops,done,spent,attempts;
    private int lastPrice,lastStart,lastStop;
    private boolean clicked,writing,quoted,working;
    private AtlasSmokeFreeMarchSave reload;
    private RoadFighter patient;

    AtlasSmokeSandAid(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        level=p.serverLevel();player=p.getUUID();feet=p.position();
        check(Boolean.getBoolean("atlas.smoke")&&active==null&&level.getServer().isSingleplayerOwner(p.getGameProfile())&&
                level.getServer().getPlayerCount()==1&&level==level.getServer().overworld()&&
                p.distanceToSqr(11721.5,71,8124.5)<.01&&p.getHealth()==20&&p.getInventory().isEmpty()&&
                VoyageBook.get(level).coins(player)==6,"not an empty Sandford start");
        active=this;
    }
    @Override public List<String> frames(){
        return List.of(PREFIX+"offer",PREFIX+"line",PREFIX+"cost",PREFIX+"working",PREFIX+"healed",
                PREFIX+"spent",PREFIX+"result",PREFIX+"return");
    }
    @SubscribeEvent public static void chat(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents t)||!t.getKey().startsWith(TEXT))return;
        switch(t.getKey().substring(TEXT.length())){
            case "choose"->a.looks++;
            case "stand"->a.stood++;
            case "aid.hint"->a.hints++;
            case "aid.cost"->{
                Object n=t.getArgs()[0];
                check((n instanceof Component c?c.getString():n.toString()).equals("1"),"unquoted price");
                a.prices++;
            }
            case "aid.working"->a.started++;
            case "aid.stop"->a.stops++;
            case "aid.done"->a.done++;
            case "aid.spent"->a.spent++;
        }
    }
    @SubscribeEvent(receiveCanceled=true) public static void attack(AttackEntityEvent e){
        var a=active;
        if(a!=null&&e.getEntity() instanceof ServerPlayer p&&a.player.equals(p.getUUID()))a.attacks++;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void hit(LivingDamageEvent e){
        var a=active;
        if(a!=null&&e.getAmount()>0&&e.getEntity() instanceof RoadFighter unit&&unit.level()==a.level&&
                unit.sandIndex()>=0&&unit.gateSide()==3&&e.getSource().getEntity() instanceof RoadFighter foe&&
                foe.sandIndex()>=0&&foe.gateSide()==4)a.wounded[unit.sandIndex()]++;
    }

    static void account(VoyageBook b,SandFront f,UUID who,long now){
        var d=f.dressing();
        check(!f.locked()&&!b.locked()&&f.phase()==Phase.TRUCE&&f.remaining(now)>0&&
                d!=null&&d.helper().equals(who)&&d.batch().equals(f.batch())&&SandFront.side(d.patient())==1&&
                !d.wool()&&d.after()>d.before()&&f.hp(d.patient())<=d.after()&&f.allegiance(who)==0&&
                b.coins(who)==5&&b.escorts.live(who)==null&&!b.wages.earned(who,f.batch(),1)&&
                !b.wages.earned(who,f.batch(),2),"changed aid receipt or pay");
    }
    private void report(ServerPlayer p,SandFront f,long now){
        var stamp=f.dressing();
        if(stamp==null||injured>=0)return;
        int i=stamp.patient();
        var unit=f.scene.fighter(i);
        check(stamp.batch().equals(batch)&&stamp.helper().equals(player)&&!stamp.wool()&&
                stamp.at()==now&&stance==1&&SandFront.side(i)==1&&f.phase()==Phase.WAR&&
                unit!=null&&unit.isAlive()&&ids[i]==unit.getId()&&selected==unit.getId()&&
                p.hasLineOfSight(unit)&&p.isShiftKeyDown()&&p.distanceToSqr(unit)<=3.5*3.5&&
                wounded[i]>0&&stamp.before()>0&&stamp.before()<20&&stamp.after()==Math.min(20,stamp.before()+6)&&
                unit.getHealth()==stamp.after()&&f.hp(i)==stamp.after(),"unearned or invisible aid "+stamp);
        check(stamp.equals(SandFront.read(f.save(new CompoundTag())).dressing()),"live field round-trip");
        marks++;
        log("AID_WOUND batch="+batch+" slot="+i+" hits="+wounded[i]+" before="+stamp.before()+
                " after="+stamp.after()+" silver=5 actor="+unit.getId()+" at="+now);
        injured=i;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        if(level!=p.serverLevel()){
            check(step==Step.RETURN&&p.position().distanceToSqr(feet)<.04,"different lookout on return");
            level=p.serverLevel();clock=level.getGameTime()-1;restored=true;
        }
        var b=VoyageBook.get(level);var f=SandFront.get(level);long t=level.getGameTime();
        double stride=feet.subtract(p.position()).horizontalDistance();
        check(!b.locked()&&!f.locked()&&p.isAlive()&&player.equals(p.getUUID())&&p.getInventory().isEmpty()&&
                p.getArmorValue()==0&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&!p.isPassenger()&&!p.isInWall()&&
                stride<1.65&&level.getDayTime()==t&&level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                attacks==0&&b.escorts.live(player)==null,"gear, combat or unnatural travel "+p.position());
        walked+=stride;feet=p.position();crouched=p.isShiftKeyDown();stance=f.allegiance(player);
        if(f.phase()==Phase.PEACE){check(batch==null,"unexpected reset");clock=t;return;}
        if(batch==null){
            check(f.phase()==Phase.STANDOFF&&f.remaining(t)==SandFront.MUSTER,"missed muster");
            batch=f.batch();opening=t;
        }
        check(t==clock+1&&batch.equals(f.batch()),"wrong battle time or batch");
        if(!formed&&f.scene.active()){
            check(f.phase()==Phase.STANDOFF&&stance==0&&f.alive(1)==12&&f.alive(2)==12,"not 12 on 12");
            for(int i=0;i<LIMIT;i++){
                var unit=f.scene.fighter(i);
                check(unit!=null&&unit.getHealth()==20&&unit.gateSide()==2+SandFront.side(i),"bad roster");
                ids[i]=unit.getId();
            }
            formed=true;
        }
        report(p,f,t);
        check(b.coins(player)==(injured<0?6:5)&&!b.wages.earned(player,batch,1)&&!b.wages.earned(player,batch,2),
                "unconfirmed charge or paid for first aid");
        if(f.phase()==Phase.WAR){
            check(formed&&f.scene.active()&&stance==1,"not helping the original formation");
            if(phase==Phase.STANDOFF){
                check(t-opening==SandFront.MUSTER,"short muster");
                log("AID_RANK batch="+batch+" ally=1 units=24 silver=6 armed=false at="+t);
            }
        }else if(f.phase()==Phase.TRUCE){
            account(b,f,player,t);
            if(outcome==null){
                outcome=f.save(new CompoundTag());winner=f.owner();
            }
            check(outcome.equals(f.save(new CompoundTag())),"truce record changed");
        }
        if(injured>=0&&!SandField.inside(p.position())&&p.getX()<11730.5)away=true;
        phase=f.phase();clock=t;
    }

    private void go(Step next){clicked=false;age=0;step=next;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String key,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,PREFIX+key);
        return !writing;
    }
    private boolean walk(Minecraft mc,double x,double z,double reach,boolean sprint){
        boolean there=walk.go(mc,x,z,reach);
        if(mc.options.keyUp.isDown()){
            if(sprint)mc.options.keySprint.setDown(true);
            if(mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        }
        return there&&mc.player.onGround();
    }
    private void flag(Minecraft mc,BiPredicate<Minecraft,String> shot){
        boolean shift=step==Step.JOIN;
        mc.options.keyShift.setDown(shift);
        var pos=SandField.flag(1).above();
        boolean aim=walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        if(!clicked){
            if(!formed||!aim||shift!=crouched||mc.player.isShiftKeyDown()!=shift||
                    !(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(pos))return;
            clicked=true;
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
        }else if(shift){
            if(stance==1&&stood==1)go(Step.LINE);
        }else if(photo(mc,shot,"offer",looks==1&&stance==0))go(Step.JOIN);
    }
    private boolean friendly(RoadFighter ally){
        return ally!=null&&!ally.isRemoved()&&ally.isAlive()&&ally.gateSide()==3&&!ally.visibleEnemy();
    }
    private RoadFighter closest(Minecraft mc,boolean hurt){
        RoadFighter pick=null;double best=Double.MAX_VALUE;
        for(var e:mc.level.entitiesForRendering()){
            if(!(e instanceof RoadFighter a)||!friendly(a)||!mc.player.hasLineOfSight(a)||hurt&&a.getHealth()>=20)continue;
            double value=mc.player.distanceTo(a)+(a.getHealth()<4?4:0);
            if(value<best){best=value;pick=a;}
        }
        return pick;
    }
    private boolean reach(Minecraft mc){
        var p=mc.player;
        if(p.distanceToSqr(patient)>2.45*2.45){
            walk(mc,patient.getX(),patient.getZ(),1.5,false);return false;
        }
        return walk.face(mc,patient.getX(),patient.getY()+1.15,patient.getZ())&&
                mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==patient;
    }
    private void interact(Minecraft mc){
        check(mc.gameMode.interact(mc.player,patient,InteractionHand.MAIN_HAND).consumesAction(),"missed soldier");
    }
    private void seek(Minecraft mc){
        check(phase==Phase.WAR,"no living casualty in time");
        if(!friendly(patient)||patient.getHealth()>=20||age%14==0)patient=closest(mc,true);
        if(patient==null){
            // Let the western archer advance, then follow just off his shoulder.
            if(mc.level.getEntity(ids[2]) instanceof RoadFighter bow&&friendly(bow)){
                if(!walk(mc,bow.getX()-1.4,bow.getZ()-1.65,.5,false))return;
                walk.face(mc,bow.getX(),bow.getY()+1,bow.getZ());
            }else walk.face(mc,CENTER.x,CENTER.y+1.1,CENTER.z);
            return;
        }
        if(crouched||mc.player.isShiftKeyDown()||mc.player.hurtTime>0||!reach(mc))return;
        selected=patient.getId();
        lastPrice=prices;lastStart=started;lastStop=stops;
        interact(mc);go(Step.QUOTE);
    }
    private void attempt(Minecraft mc,BiPredicate<Minecraft,String> shot){
        var p=mc.player;
        boolean low=step!=Step.QUOTE;
        mc.options.keyShift.setDown(low);
        if(injured<0&&(!friendly(patient)||stops>lastStop||age>60)&&!writing){
            patient=null;go(Step.SEEK);return;
        }
        boolean poised=friendly(patient)&&reach(mc);
        if(step==Step.QUOTE){
            if(prices==lastPrice)return;
            if(!quoted)quoted=photo(mc,shot,"cost",true);
            if(quoted)go(Step.CONFIRM);
        }else if(step==Step.CONFIRM){
            if(!poised||!crouched||!p.isShiftKeyDown()||p.hurtTime>0)return;
            attempts++;
            interact(mc);go(Step.HOLD);
        }else{
            if(started==lastStart)return;
            if(!working)working=photo(mc,shot,"working",true);
            if(working&&done==1&&injured>=0)go(Step.PROOF);
        }
    }
    private void recheck(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(spent==0&&!clicked){
            patient=closest(mc,false);
            if(patient==null||!reach(mc)||crouched||mc.player.isShiftKeyDown())return;
            interact(mc);clicked=true;age=0;
        }
        if(spent==0&&age>12)clicked=false;
        if(photo(mc,shot,"spent",spent==1)){
            log("AID_TREATED prices="+prices+" attempts="+attempts+" started="+started+" interrupted="+stops+
                    " paid=1 spent=1 wage=false");
            go(Step.ESCAPE);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))go(Step.RETURN);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);
        if(++age%200==0)log("AID_WAIT step="+step+" at="+clock+" phase="+phase+" feet="+p.position()+
                " ally="+selected+" hp="+p.getHealth()+" attempts="+attempts+" stopped="+stops);
        check(age<2100,"field aid stalled at "+step+" "+p.position());
        switch(step){
            case SOUTH->{if(walk(mc,11721.5,WATCH.z,.32,false))go(Step.EAST);}
            case EAST->{if(walk(mc,WATCH.x,WATCH.z,.32,false))go(Step.ASK);}
            case ASK,JOIN->flag(mc,shot);
            case LINE->{
                var left=SandField.post(2);
                // Let the front and reserve pass the spot by the archer.
                if(clock-opening<SandMarch.RESUME+155){walk.face(mc,left.x,left.y+1.2,left.z);break;}
                if(!walk(mc,left.x-1.4,left.z-1.65,.45,false)&&!writing)break;
                boolean aim=walk.face(mc,left.x,left.y+1.2,left.z);
                if(photo(mc,shot,"line",aim&&stance==1&&phase==Phase.STANDOFF))go(Step.SEEK);
            }
            case SEEK->{
                if(phase==Phase.WAR)seek(mc);
                else check(phase==Phase.STANDOFF,"missed combat");
            }
            case QUOTE,CONFIRM,HOLD->attempt(mc,shot);
            case PROOF->{
                if(friendly(patient))walk.face(mc,patient.getX(),patient.getY()+1,patient.getZ());
                if(photo(mc,shot,"healed",age>=3&&done==1))go(Step.RETRY);
            }
            case RETRY->recheck(mc,shot);
            case ESCAPE->{if(walk(mc,WATCH.x+3,WATCH.z,.5,true))go(Step.ROAD);}
            case ROAD->{if(walk(mc,11728.5,WATCH.z,.5,true))go(Step.RESULT);}
            case RESULT->{
                boolean aim=walk.face(mc,CENTER.x,CENTER.y+1.3,CENTER.z);
                if(photo(mc,shot,"result",age>20&&aim&&away&&phase==Phase.TRUCE)){
                    reload=AtlasSmokeFreeMarchSave.dressing(mc,save,scratch,seed);
                    go(Step.SAVE);
                }
            }
            case RETURN->{
                boolean aim=walk.face(mc,CENTER.x,CENTER.y+1.3,CENTER.z);
                if(photo(mc,shot,"return",aim&&restored&&age>20))go(Step.DONE);
            }
            case DONE->{return age>=10;}
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var f=SandFront.get(level);
        account(VoyageBook.get(level),f,player,clock);
        check(step==Step.DONE&&restored&&reload.done()&&outcome.equals(f.save(new CompoundTag()))&&
                away&&spent==1&&done==1&&prices>0&&started>0&&hints==1&&marks==1&&attacks==0&&walked>150&&
                stance==0&&winner==f.owner()&&p.getInventory().isEmpty(),"incomplete field aid");
        log("REGIONAL_SAND_AID_OK batch="+batch+" slot="+injured+" winner="+winner+
                " silver=5 hands=empty attacks=0 neutral=true saved=true natural=true walked="+walked);
    }
}
