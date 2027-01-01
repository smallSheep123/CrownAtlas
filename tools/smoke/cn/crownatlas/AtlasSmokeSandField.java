package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.LIMIT;

/** Stand between the two standards, leave the volunteers and watch the
 * entire first engagement. No clock, position, allegiance or combat writes. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSandField implements AtlasSmokeRegional {
    private enum Step { SOUTH,EAST,RANKS,FLAGS,VOLLEY,CLASH,RETIRE,LEAVE,SAVE,RETURN,DONE }
    private static volatile AtlasSmokeSandField active;
    private static final Vec3 CENTER=SandField.center(),WATCH=SandField.watch();
    private static final AABB YARD=new AABB(CENTER,CENTER).inflate(60);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID player;
    private ServerLevel level;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final RoadFighter[] units=new RoadFighter[LIMIT];
    private final Vec3[] start=new Vec3[LIMIT],last=new Vec3[LIMIT],exit=new Vec3[LIMIT];
    private final float[] hp=new float[LIMIT],loss=new float[LIMIT];
    private final int[] spent=new int[LIMIT];
    private final boolean[] settled=new boolean[LIMIT],left=new boolean[LIMIT];
    private record Blow(RoadFighter target,RoadFighter source,float health,float amount){}
    private final ArrayList<Blow> hits=new ArrayList<>();
    private volatile Step step=Step.SOUTH;
    private volatile Phase phase=Phase.PEACE;
    private volatile long clock,retired;
    private volatile int formed,stance,shots,visible,leaving,owner,drawn,melee;
    private volatile boolean crouching,restored;
    private volatile AtlasSmokeFreeMarchSave reload;
    private UUID batch;
    private Vec3 feet;
    private double metres;
    private long opening,battle,closed;
    private int blows,hitSides,archers;
    private CompoundTag result;
    private static final String[] RESPONSES={"choose","stand","leave","neutral","locked"};
    private int age,clicks,announced,go;
    private String response;
    private boolean writing,pending,mediator;
    private volatile int departing;
    // The pact survey shares the complete entity, strike, clock and retreat
    // witness. Hand the camera over before the first volunteer interaction.
    static AtlasSmokeSandField neutral(ServerPlayer p,Path save,String scratch,long seed){
        var observer=new AtlasSmokeSandField(p,save,scratch,seed);
        observer.mediator=true;
        return observer;
    }
    boolean betweenFlags(){return step==Step.FLAGS;}
    boolean exchanged(){return phase==Phase.WAR&&shots>0&&melee>0;}
    boolean retreatBoth(){return retired>=24&&departing==3;}
    void endObservation(){if(active==this)active=null;}
    private long clicked;

    AtlasSmokeSandField(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        level=p.serverLevel();player=p.getUUID();feet=p.position();
        Arrays.fill(hp,20);active=this;
    }
    @Override public List<String> frames(){
        return List.of("regional_sand_ranks","regional_sand_wheat","regional_sand_copper",
                "regional_sand_volley","regional_sand_clash","regional_sand_retire","regional_sand_return");
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var test=active;
        if(test==null||!(e.getMessage().getContents() instanceof TranslatableContents msg)||
                !msg.getKey().startsWith("journey.crownatlas.sand."))return;
        if(test.pending)test.response=msg.getKey();
        switch(msg.getKey()){
            case "journey.crownatlas.sand.go"->test.go++;
            case "journey.crownatlas.sand.outcome"->{
                for(int side=1;side<=2;side++)if(e.getMessage().getString().equals(SandColors.result(side).getString()))
                    test.announced=side;
            }
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var test=active;
        if(test==null||test.level!=e.getEntity().level()||e.getAmount()<=0||
                !(e.getEntity() instanceof RoadFighter f)||f.sandIndex()<0)return;
        var attacker=e.getSource().getEntity();
        test.hits.add(new Blow(f,attacker instanceof RoadFighter a?a:null,f.getHealth(),e.getAmount()));
    }
    private void impacts(long now){
        for(var hit:hits){
            var a=hit.source();var b=hit.target();
            float lost=Math.min(hit.amount(),hit.health()-b.getHealth());
            if(lost<=0)continue;
            int i=a==null?-1:a.sandIndex(),j=b.sandIndex();
            check(i>=0&&units[i]==a&&units[j]==b&&SandFront.side(i)!=SandFront.side(j),
                    "foreign or friendly damage "+i+" -> "+j);
            hitSides|=SandFront.side(i);loss[j]+=lost;
            if(!SandFront.bow(i))melee++;
            log("SAND_HIT batch="+batch+" n="+(++blows)+" at="+now+" from="+i+" to="+j+
                    " loss="+lost+" hp="+b.getHealth());
        }
        hits.clear();
    }
    private void count(int total){
        int actual=0;
        for(var a:level.getEntitiesOfClass(RoadFighter.class,YARD,f->f.isAlive()&&f.gateSide()>=3)){
            check(a.sandIndex()>=0&&units[a.sandIndex()]==a,"unregistered field unit");
            actual++;
        }
        check(actual==total,"field bodies "+actual+" expected "+total);
    }
    private void track(int i){
        var next=units[i].position();
        if(last[i]!=null)check(next.subtract(last[i]).horizontalDistance()<2,"jumping fighter "+i);
        last[i]=next;
    }
    private void muster(ServerPlayer p,SandFront f,long now){
        check(f.alive(1)==12&&f.alive(2)==12&&f.arrows(1)==32&&f.arrows(2)==32&&hits.isEmpty(),
                "injury before battle");
        boolean deploy=units[0]==null;
        if(!f.scene.active()){
            check(deploy&&now<opening+SandFront.MUSTER-100,"partial deployment");
            return;
        }
        var groups=deploy?new HashSet<UUID>():null;
        for(int i=0;i<LIMIT;i++){
            var a=f.scene.fighter(i);
            int side=SandFront.side(i);
            if(deploy){
                var id=SandFront.group(batch,i);
                check(a!=null&&a.run().equals(id)&&a.owner().equals(player)&&a.slot()==i%6&&a.sandIndex()==i&&
                        a.gateSide()==side+2&&a.getUUID().equals(RoadFighter.id(level,id,i%6))&&
                        a.gear()==(i%6==0||i%6==3?1:0)&&a.getMainHandItem().is(Items.BOW)==SandFront.bow(i)&&
                        a.position().distanceToSqr(SandMarch.arrive(i,now-opening,null))<2.5,"wrong arriving soldier "+i);
                units[i]=a;start[i]=a.position();groups.add(id);
            }
            check(a==units[i]&&a.isAlive()&&a.getHealth()==20&&f.hp(i)==20&&
                    !a.gateHostile(p)&&!a.visibleEnemy(),"lost or hostile standing fighter "+i);
            track(i);
            if(!settled[i]&&start[i].distanceToSqr(last[i])>=9&&last[i].distanceToSqr(SandField.post(i))<=1.5){
                settled[i]=true;formed++;
            }
            if(visible!=3&&now%10==0&&p.distanceToSqr(WATCH)<2&&p.hasLineOfSight(a))visible|=side;
        }
        if(deploy||now%20==0)count(24);
        if(deploy){
            check(groups.size()==4,"missing field companies");
            log("SAND_OPEN batch="+batch+" at="+opening+" units=24 groups=4 bows=8");
        }
    }
    private void fares(SandFront f,long now,int winner){
        for(int side=1;side<=2;side++){
            int dest=side==1?123:135;
            int regular=Waystation.fare(134,dest);
            check(regular==(side==1?3:4)&&Waystation.sandQuote(134,dest,f,now)==regular-(side==winner?1:0)&&
                    Waystation.sandQuote(dest,134,f,now)==regular,"wrong directional fare "+dest);
        }
    }
    private void battle(ServerPlayer p,SandFront f,long now){
        if(battle==0){
            check(f.phase()==Phase.WAR&&now==opening+SandFront.MUSTER&&f.alive(1)==12&&f.alive(2)==12&&
                    formed==24&&visible==3&&stance==(mediator?0:-1)&&f.sideOf(player)==0&&p.distanceToSqr(WATCH)<1,
                    "battle before formation or withdrawal");
            battle=now;fares(f,now,0);
            log("SAND_START batch="+batch+" at="+now+" formed=24 neutral=true");
        }
        check(f.scene.active()==(f.phase()==Phase.WAR)&&f.sideOf(player)==0,"changed battle authority");
        impacts(now);
        int total=0;
        for(int i=0;i<LIMIT;i++){
            var a=units[i];
            float life=f.hp(i);
            check(life<=hp[i]&&Math.abs(20-life-loss[i])<.01&&f.spent(i)>=spent[i]&&f.spent(i)<=8&&
                    a.arrowsSpent()==f.spent(i),"unexplained injury or quiver "+i+" hp="+life+" loss="+loss[i]);
            hp[i]=life;spent[i]=f.spent(i);total+=spent[i];
            if(spent[i]>0)archers|=SandFront.side(i);
            if(a.isAlive()&&a.isUsingItem()&&a.getUseItem().is(Items.BOW))drawn|=SandFront.side(i);
            if(life<=0){check(!a.isAlive(),"returned casualty "+i);continue;}
            boolean gone=f.phase()==Phase.TRUCE&&a.isRemoved()&&!StreetLifeGround.visible(level,a.position());
            check((gone||a.isAlive()&&f.scene.fighter(i)==a&&level.getEntity(a.getUUID())==a)&&
                    a.getHealth()==life&&!a.gateHostile(p)&&!a.visibleEnemy(),"changed live fighter "+i);
            if(!gone)track(i);
        }
        shots=total;
        if(f.phase()==Phase.WAR){
            if(now%20==0)count(f.alive(1)+f.alive(2));
            return;
        }
        owner=f.owner();closed=now;
        int deaths=LIMIT-f.alive(1)-f.alive(2);
        check(f.phase()==Phase.TRUCE&&now>battle&&now-battle<=SandFront.BATTLE&&
                (mediator?owner==0&&f.agreed():owner==1||owner==2)&&archers==3&&hitSides==3&&deaths>0&&melee>0&&f.allegiance(player)==0,
                "incomplete fighting or no victor "+owner+" deaths="+deaths+" archers="+archers+" struck="+hitSides);
        result=f.save(new CompoundTag());
        if(!mediator)fares(f,now,owner);
        System.arraycopy(last,0,exit,0,LIMIT);
        log("SAND_END batch="+batch+" ticks="+(now-battle)+" owner="+owner+" wheat="+f.alive(1)+
                " copper="+f.alive(2)+" blows="+blows+" shots="+shots+" deaths="+deaths);
    }
    private void retire(ServerPlayer p,SandFront f,long now){
        check(f.phase()==Phase.TRUCE&&!f.scene.active()&&owner==f.owner()&&hits.isEmpty()&&
                f.allegiance(player)==0,"renewed fighting");
        for(int i=0;i<LIMIT;i++){
            var a=units[i];
            check(f.hp(i)==hp[i]&&f.spent(i)==spent[i],"changed truce roster "+i);
            if(!a.isAlive())continue;
            check(hp[i]>0&&a.getHealth()==hp[i]&&!a.visibleEnemy()&&!a.gateHostile(p),"hostile survivor "+i);
            track(i);
            double away=(a.getZ()-exit[i].z)*(SandFront.side(i)==1?-1:1);
            if(!left[i]&&a.retreating()&&away>1.5){left[i]=true;leaving++;departing|=SandFront.side(i);}
        }
        retired=now-closed;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||reload!=null&&(!reload.done()||p.isRemoved()))return;
        if(reload!=null&&!restored){
            check(level!=p.serverLevel()&&p.position().distanceToSqr(feet)<.04,"different returning civilian");
            level=p.serverLevel();
            check(result.equals(SandFront.get(level).save(new CompoundTag())),"battle changed on return");
            count(0);restored=true;
        }
        var f=SandFront.get(level);
        var book=VoyageBook.get(level);
        long now=level.getGameTime();
        double stepLength=p.position().subtract(feet).horizontalDistance();
        check(p.serverLevel()==level&&p.getUUID().equals(player)&&!book.locked()&&!f.locked()&&
                p.isAlive()&&p.getHealth()==20&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&!p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getInventory().isEmpty()&&book.coins(player)==6&&book.contract(player)==null&&
                book.escorts.live(player)==null&&book.mounts.owned(player)==null&&stepLength<1.3&&
                now==level.getDayTime(),"civilian, purse or clock changed at "+p.position());
        metres+=stepLength;feet=p.position();
        stance=f.allegiance(player);crouching=p.isShiftKeyDown();
        if(f.phase()==Phase.PEACE){
            check(batch==null&&!f.scene.active(),"lost fight");clock=now;return;
        }
        if(batch==null){
            check(f.phase()==Phase.STANDOFF&&f.remaining(now)==SandFront.MUSTER,"missed opening");
            batch=f.batch();opening=now;fares(f,now,0);
        }
        check(batch.equals(f.batch())&&(restored||clock+1==now),"changed battle or clock "+clock+" -> "+now);
        if(f.phase()==Phase.STANDOFF)muster(p,f,now);
        else if(closed==0)battle(p,f,now);
        else if(!restored)retire(p,f,now);
        else check(f.phase()==Phase.TRUCE&&!f.scene.active()&&f.owner()==owner&&stance==0,"second encounter");
        phase=f.phase();clock=now;
    }
    private void move(Step next){step=next;age=0;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String name,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,"regional_sand_"+name);
        return !writing;
    }
    private void flag(Minecraft mc,BiPredicate<Minecraft,String> shot){
        int n=clicks+1,side=n==5?2:1;
        boolean shift=n==2||n==4;
        mc.options.keyShift.setDown(shift);
        var pos=SandField.flag(side).above();
        boolean face=walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        if(!pending){
            if(!face||crouching!=shift||mc.player.isShiftKeyDown()!=shift||clock-clicked<8||
                    !(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(pos))return;
            clicked=clock;response=null;pending=true;
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
            return;
        }
        int expect=n==1?0:n<=3?1:-1;
        if(clock-clicked<8||stance!=expect||!("journey.crownatlas.sand."+RESPONSES[n-1]).equals(response))return;
        if(n==2&&!photo(mc,shot,"wheat",face)||n==5&&!photo(mc,shot,"copper",face))return;
        log("SAND_FLAG n="+n+" side="+side+" shift="+shift+" stance="+stance);
        pending=false;clicks++;
        if(n==5)move(Step.VOLLEY);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))move(Step.RETURN);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(step!=Step.FLAGS)mc.options.keyShift.setDown(false);
        if(++age%300==0)log("SAND_WAIT step="+step+" phase="+phase+" clock="+clock+" feet="+mc.player.position()+
                " formed="+formed+" visible="+visible+" clicks="+clicks+" reply="+response+" stance="+stance+" shots="+shots);
        check(age<2200,"field timeout "+step+" at "+mc.player.position());
        switch(step){
            case SOUTH->{if(go(mc,11721.5,WATCH.z))move(Step.EAST);}
            case EAST->{if(go(mc,WATCH.x,WATCH.z))move(Step.RANKS);}
            case FLAGS->flag(mc,shot);
            case RANKS,VOLLEY,CLASH,RETIRE,LEAVE,RETURN->{
                boolean aim=walk.face(mc,CENTER.x,CENTER.y+1.4,CENTER.z);
                switch(step){
                    case RANKS->{
                        boolean all=aim&&age>=20&&formed==24&&visible==3&&mc.level.getEntitiesOfClass(
                                RoadFighter.class,YARD,a->a.isAlive()&&a.gateSide()>=3).size()==24;
                        if(photo(mc,shot,"ranks",all))move(Step.FLAGS);
                    }
                    case VOLLEY->{if(photo(mc,shot,"volley",aim&&go==1&&phase==Phase.WAR&&
                            (drawn==3||shots>0)))move(Step.CLASH);}
                    case CLASH->{if(photo(mc,shot,"clash",aim&&phase==Phase.WAR&&melee>0&&shots>0))move(Step.RETIRE);}
                    case RETIRE->{if(photo(mc,shot,"retire",aim&&phase==Phase.TRUCE&&owner==announced&&
                            retired>=18&&leaving>0))move(Step.LEAVE);}
                    case LEAVE->{
                        if(retired>=120&&leaving>0){
                            log("SAND_LEAVE moved="+leaving+" ticks="+retired);
                            reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.SAND);
                            move(Step.SAVE);
                        }
                    }
                    case RETURN->{if(photo(mc,shot,"return",aim&&restored&&age>=24))move(Step.DONE);}
                    default->throw new AssertionError(step);
                }
            }
            case DONE->{return mc.screen==null&&age>=10;}
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var f=SandFront.get(p.serverLevel());
        check(step==Step.DONE&&restored&&reload.done()&&phase==Phase.TRUCE&&owner==announced&&go==1&&
                clicks==5&&leaving>0&&metres>103&&result.equals(f.save(new CompoundTag()))&&
                f.allegiance(player)==0&&p.getHealth()==20&&p.getInventory().isEmpty(),"incomplete field visit");
        count(0);fares(f,clock,owner);
        log("REGIONAL_SAND_FIELD_OK batch="+batch+" owner="+owner+" wheat="+f.alive(1)+" copper="+f.alive(2)+
                " fare123="+Waystation.sandQuote(134,123,f,clock)+" fare135="+Waystation.sandQuote(134,135,f,clock)+
                " neutral=true silver=6 hp=20 saved=true natural=true walked="+metres);
    }
}
