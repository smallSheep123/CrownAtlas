package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

/** Both volunteers follow the same flank. The original combat-only check
 * uses one worn sword. The hire check instead buys one with starting cash. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSandJoin implements AtlasSmokeRegional {
    private enum Step { SOUTH,SHOP,EAST,LOOK,PLEDGE,ARM,LINE,FRIEND,FLANK,FIGHT,FALL_BACK,WATCH,PAY,DONE }
    private static volatile AtlasSmokeSandJoin active;
    private static final Vec3 CENTER=SandField.center(),WATCH=SandField.watch();
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID player;
    private ServerLevel level;
    private final AtlasSmokeSandHire hire;
    private final int initialWear,swordSlot;
    private final int[] actors=new int[LIMIT];
    private record Blow(RoadFighter victim,float before,float amount,boolean direct){}
    private final ArrayList<Blow> blows=new ArrayList<>();
    private UUID batch;
    private Vec3 feet;
    private double walked;
    private float low=20;
    private int incoming,clashes,attacks;
    private long opening,war,directAt;
    private RoadFighter target;
    private String fault;
    private volatile Step step=Step.SOUTH;
    private volatile Phase phase=Phase.PEACE;
    private volatile long clock;
    private volatile int stance,owner,allies,landed;
    private volatile boolean crouch,armed,deployed,hostile,out;
    private int age,looks,stands,go,announced=-1,swings;
    private long click=-1,swing=-1;
    private boolean writing;

    AtlasSmokeSandJoin(ServerPlayer p){this(p,null);}
    AtlasSmokeSandJoin(ServerPlayer p,Path save,String scratch,long seed){
        this(p,new AtlasSmokeSandHire(save,scratch,seed));
    }
    private AtlasSmokeSandJoin(ServerPlayer p,AtlasSmokeSandHire hire){
        this.hire=hire;
        swordSlot=hire==null?1:0;
        level=p.serverLevel();player=p.getUUID();feet=p.position();
        var bag=p.getInventory();
        check(Boolean.getBoolean("atlas.smoke")&&active==null&&level.getServer().isSingleplayerOwner(p.getGameProfile())&&
                level.getServer().getPlayerCount()==1&&level==level.getServer().overworld()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getHealth()==20&&bag.isEmpty()&&bag.selected==0&&
                p.distanceToSqr(11721.5,71,8124.5)<.01,"expected the empty Sandford QA start");
        if(hire==null){
            var sword=new ItemStack(Items.IRON_SWORD);
            initialWear=sword.getMaxDamage()-30;
            sword.setDamageValue(initialWear);
            bag.setItem(1,sword);bag.setChanged();p.inventoryMenu.broadcastChanges();
            log("SAND_JOIN_KIT qa=true iron_sword=1 remaining=30 slot=1 armour=0 other=0 silver=6");
        }else initialWear=0;
        active=this;
    }
    @Override public List<String> frames(){
        if(hire!=null)return hire.frames();
        return List.of("regional_sand_join_offer","regional_sand_join_rank","regional_sand_join_flank",
                "regional_sand_join_strike","regional_sand_join_result");
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents msg))return;
        if(a.hire!=null)a.hire.message(msg.getKey());
        switch(msg.getKey()){
            case "journey.crownatlas.sand.choose"->a.looks++;
            case "journey.crownatlas.sand.stand"->a.stands++;
            case "journey.crownatlas.sand.go"->a.go++;
            case "journey.crownatlas.sand.tie"->a.announced=0;
            case "journey.crownatlas.sand.outcome"->{
                for(int side=1;side<=2;side++)
                    if(e.getMessage().getString().equals(SandColors.result(side).getString()))a.announced=side;
            }
        }
    }

    // Server evidence. A client swing by itself proves neither range nor damage.
    @SubscribeEvent(priority=EventPriority.HIGHEST,receiveCanceled=true)
    public static void attack(AttackEntityEvent e){
        var a=active;
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||p.serverLevel()!=a.level||!p.getUUID().equals(a.player))return;
        if(!(e.getTarget() instanceof RoadFighter unit)||unit.sandIndex()<0||!unit.isAlive()||
                !p.getMainHandItem().is(Items.IRON_SWORD)||a.phase!=Phase.WAR||a.stance!=1||
                !p.hasLineOfSight(unit)||p.distanceToSqr(unit)>3.65*3.65){
            a.fault="invalid sword target "+e.getTarget();
            return;
        }
        if(unit.gateSide()==3){
            if(a.step!=Step.FRIEND||unit.gateHostile(p)||unit.visibleEnemy())a.fault="friendly marked hostile";
            a.allies++;
            log("SAND_JOIN_FRIEND slot="+unit.sandIndex()+" hp="+unit.getHealth()+" hostile="+unit.gateHostile(p));
        }else{
            if(unit.gateSide()!=4||!unit.gateHostile(p)||!unit.visibleEnemy())a.fault="enemy misidentified";
            a.attacks++;a.target=unit;a.directAt=a.level.getGameTime();
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent e){
        var a=active;
        if(a==null||e.getEntity().level()!=a.level||!(e.getAmount()>0))return;
        var attacker=e.getSource().getEntity();
        if(e.getEntity() instanceof ServerPlayer p&&p.getUUID().equals(a.player)){
            if(attacker instanceof RoadFighter from){
                if(from.gateSide()!=4||a.phase!=Phase.WAR||a.stance!=1)a.fault="attacked by wrong faction";
                a.incoming++;
            }
            return;
        }
        if(!(e.getEntity() instanceof RoadFighter unit)||unit.sandIndex()<0)return;
        if(attacker instanceof ServerPlayer p&&p.getUUID().equals(a.player)){
            if(unit.gateSide()!=4||!unit.gateHostile(p))a.fault="friendly fire by player";
            boolean direct=a.directAt==a.level.getGameTime()&&a.target==unit&&e.getSource().getDirectEntity()==p;
            a.blows.add(new Blow(unit,unit.getHealth(),e.getAmount(),direct));
        }else if(attacker instanceof RoadFighter from){
            if(from.gateSide()==unit.gateSide())a.fault="friendly fire in ranks";
            a.clashes++;
        }
    }
    private void impacts(SandFront f,long now){
        for(var blow:blows){
            var unit=blow.victim();
            int i=unit.sandIndex();
            float loss=Math.min(blow.amount(),blow.before()-unit.getHealth());
            if(!(loss>0))continue;
            check(actors[i]==unit.getId()&&SandFront.side(i)==2&&unit.getHealth()==f.hp(i),
                    "wound disagrees with field ledger "+i);
            if(blow.direct())landed++;
            log("SAND_JOIN_HIT at="+now+" slot="+i+" direct="+blow.direct()+" before="+blow.before()+
                    " loss="+loss+" hp="+f.hp(i)+" confirmed="+landed);
        }
        blows.clear();
    }
    private void fares(SandFront f,long now,int winner){
        for(int side=1;side<=2;side++){
            int dest=side==1?123:135,usual=side==1?3:4;
            check(Waystation.fare(134,dest)==usual&&Waystation.sandQuote(134,dest,f,now)==usual-(side==winner?1:0)&&
                    Waystation.sandQuote(dest,134,f,now)==usual,"wrong coach concession "+dest);
        }
    }
    private void civilian(){
        var east=ReedFront.get(level);
        var record=east.service(player,1);
        check(!east.locked()&&east.allegiance(player)==0&&record.banner()==0&&record.rank()==ReedService.Rank.CIVILIAN&&
                record.merit()==0&&!record.pending(),"volunteering altered eastern registration");
    }
    private void relation(ServerPlayer p,SandFront f){
        boolean fighting=f.phase()==Phase.WAR;
        if(!f.scene.active()){
            check(!deployed&&!fighting,"lost local battle");
            return;
        }
        int foes=0;
        for(int i=0;i<LIMIT;i++){
            if(f.hp(i)<=0)continue;
            var unit=f.scene.fighter(i);
            boolean enemy=fighting&&SandFront.side(i)==2;
            check(unit!=null&&unit.isAlive()&&unit.sandIndex()==i&&unit.gateSide()==2+SandFront.side(i)&&
                    unit.getHealth()==f.hp(i)&&unit.visibleEnemy()==enemy&&unit.gateHostile(p)==
                    (enemy&&SandField.inside(p.position())&&SandField.inside(unit.position())),"wrong allegiance "+i);
            if(!deployed)actors[i]=unit.getId();
            check(actors[i]==unit.getId(),"fighter replaced "+i);
            if(enemy)foes++;
        }
        if(!deployed){
            check(!fighting&&stance==0&&foes==0&&f.alive(1)==12&&f.alive(2)==12,"not initially neutral");
            deployed=true;
        }
        if(fighting&&!hostile){
            check(foes==12&&f.alive(1)==12&&SandField.inside(p.position()),"expected twelve marked opponents");
            hostile=true;
            log("SAND_JOIN_RANK batch="+batch+" side=1 friends=12 foes="+foes+" at="+war);
        }
    }
    @Override public void sample(ServerPlayer p){
        if(hire!=null&&hire.loading())return;
        if(hire!=null&&hire.loaded()&&level!=p.serverLevel()){
            check(step==Step.PAY&&phase==Phase.TRUCE&&p.position().distanceToSqr(feet)<.04,"wrong returning volunteer");
            level=p.serverLevel();
            clock=level.getGameTime()-1;
        }
        check(fault==null,"field attack failed "+fault);
        var book=VoyageBook.get(level);
        var f=SandFront.get(level);
        long now=level.getGameTime();
        var bag=p.getInventory();
        var blade=bag.getItem(swordSlot);
        double distance=feet.subtract(p.position()).horizontalDistance();
        check(p.serverLevel()==level&&p.getUUID().equals(player)&&!f.locked()&&!book.locked()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().invulnerable&&
                !p.getAbilities().mayfly&&p.isAlive()&&!p.isInWall()&&!p.isPassenger()&&!p.isInWaterOrBubble()&&
                p.getArmorValue()==0&&p.getOffhandItem().isEmpty()&&p.getHealth()>0&&p.getHealth()<=20&&
                book.contract(player)==null&&book.escorts.live(player)==null&&
                book.mounts.owned(player)==null&&now==level.getDayTime()&&distance<1.6,"unexpected player state "+p.position());
        if(hire==null)check(blade.is(Items.IRON_SWORD)&&blade.getDamageValue()>=initialWear&&
                bag.countItem(Items.IRON_SWORD)==1&&book.coins(player)==6,"unexpected combat fixture");
        else hire.inventory(p,book);
        low=Math.min(low,p.getHealth());walked+=distance;feet=p.position();
        crouch=p.isShiftKeyDown();armed=p.getMainHandItem().is(Items.IRON_SWORD);
        stance=f.allegiance(player);
        if(f.phase()==Phase.PEACE){check(batch==null,"reset battle");clock=now;return;}
        if(batch==null){
            check(f.phase()==Phase.STANDOFF&&f.remaining(now)==SandFront.MUSTER,"missed first standoff");
            batch=f.batch();opening=now;fares(f,now,0);civilian();
        }
        check(batch.equals(f.batch())&&now==clock+1,"different battle clock "+clock+" to "+now);
        impacts(f,now);
        if(hire!=null)hire.ledger(p,book,f,landed,now);
        if(f.phase()==Phase.STANDOFF){
            check((stance==0||stance==1)&&!out&&f.alive(1)==12&&f.alive(2)==12,"early battle");
            relation(p,f);
        }else if(f.phase()==Phase.WAR){
            if(war==0){
                check(deployed&&stance==1&&armed&&now==opening+SandFront.MUSTER,"missed the muster");
                war=now;
            }
            check(stance==1,"changed sides in action");
            relation(p,f);
            if(!out&&landed>0&&!SandField.inside(p.position())){
                check(p.distanceToSqr(CENTER)<60*60,"discarded armies during retreat");
                out=true;
                log("SAND_JOIN_RETREAT at="+now+" feet="+p.position()+" hp="+p.getHealth()+" alive="+
                        f.alive(1)+"/"+f.alive(2));
            }
        }else{
            check(stance==0&&!f.scene.active()&&out&&war>0&&now-war<=SandFront.BATTLE+(hire==null?400:1400),
                    "early end or continuing allegiance");
            if(phase!=Phase.TRUCE){
                owner=f.owner();
                check((owner==1||owner==2||hire!=null&&owner==0)&&clashes>0&&landed>0&&allies==1&&now-war<=SandFront.BATTLE,
                        "no verdict, friendly check or verified strike");
                fares(f,now,owner);civilian();
                log("SAND_JOIN_END owner="+owner+" wheat="+f.alive(1)+" copper="+f.alive(2)+
                        " hits="+landed+" clashes="+clashes+" received="+incoming+" low="+low);
            }
            check(owner==f.owner(),"changed winner");
        }
        phase=f.phase();clock=now;
    }

    private void move(Step next){step=next;age=0;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String frame,boolean ready){
        if(!ready&&!writing)return false;
        writing=!shot.test(mc,(hire==null?"regional_sand_join_":AtlasSmokeSandHire.PREFIX)+frame);
        return !writing;
    }
    private boolean go(Minecraft mc,double x,double z,double within,boolean run){
        boolean there=walk.go(mc,x,z,within);
        if(mc.options.keyUp.isDown()){
            if(run)mc.options.keySprint.setDown(true);
            if(mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        }
        return there&&mc.player.onGround();
    }
    private void flag(Minecraft mc,BiPredicate<Minecraft,String> shot){
        boolean shift=step==Step.PLEDGE;
        mc.options.keyShift.setDown(shift);
        var pos=SandField.flag(1).above();
        boolean aim=walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        if(click<0){
            if(!deployed||!aim||shift!=crouch||shift!=mc.player.isShiftKeyDown()||!mc.player.getMainHandItem().isEmpty()||
                    !(mc.hitResult instanceof BlockHitResult hit)||!pos.equals(hit.getBlockPos()))return;
            click=clock;
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
            return;
        }
        if(clock-click<7)return;
        if(shift){
            if(stance!=1||stands!=1)return;
        }else if(!photo(mc,shot,"offer",aim&&stance==0&&looks==1))return;
        log("SAND_JOIN_FLAG shift="+shift+" stance="+stance+" batch="+batch);
        click=-1;move(shift?Step.ARM:Step.PLEDGE);
    }
    private RoadFighter body(Minecraft mc,int i){
        return mc.level.getEntity(actors[i]) instanceof RoadFighter f&&f.isAlive()?f:null;
    }
    private RoadFighter enemy(Minecraft mc){
        var p=mc.player;
        RoadFighter best=null;
        double score=Double.MAX_VALUE;
        for(int i=0;i<LIMIT;i++)if(SandFront.side(i)==2){
            var f=body(mc,i);
            if(f==null||!f.visibleEnemy()||!p.hasLineOfSight(f))continue;
            double d=p.distanceToSqr(f)+(f.isBlocking()?4:0)+(f.hurtTime>0?2:0);
            if(d<score){best=f;score=d;}
        }
        return best;
    }
    private void attack(Minecraft mc,RoadFighter unit,boolean friend){
        var p=mc.player;
        double distance=p.distanceToSqr(unit);
        if(distance>2.75*2.75){
            go(mc,unit.getX(),unit.getZ(),1.85,false);
            return;
        }
        boolean aim=walk.face(mc,unit.getX(),unit.getY()+1.2,unit.getZ());
        if(!aim||!armed||clock-swing<12||unit.hurtTime>0||p.getAttackStrengthScale(.5f)<.97||
                !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=unit)return;
        check(unit.visibleEnemy()!=friend&&unit.gateSide()==(friend?3:4),"wrong target under cursor");
        swing=clock;
        if(!friend)swings++;
        mc.gameMode.attack(p,unit);
        p.swing(InteractionHand.MAIN_HAND);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(hire!=null&&hire.loading()){hire.rejoin(mc);return false;}
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keyDown.setDown(false);mc.options.keySprint.setDown(false);
        var p=mc.player;
        if(++age%200==0)log("SAND_JOIN_WAIT step="+step+" phase="+phase+" at="+clock+" feet="+p.position()+
                " stance="+stance+" friendly="+allies+" swings="+swings+" confirmed="+landed+" hp="+p.getHealth());
        check(age<2000,"sand volunteer timeout "+step+" at "+p.position());
        switch(step){
            case SOUTH->{if(go(mc,11721.5,WATCH.z,.32,false))move(hire==null?Step.EAST:Step.SHOP);}
            case SHOP,PAY->{
                double x=step==Step.SHOP?SandArms.FORGE.getX()+.5:WATCH.x;
                if(go(mc,x,WATCH.z,.32,false)&&hire.drive(mc,shot,walk,clock,crouch,armed,batch,owner))
                    move(step==Step.SHOP?Step.EAST:Step.DONE);
            }
            case EAST->{if(go(mc,WATCH.x,WATCH.z,.32,false))move(Step.LOOK);}
            case LOOK,PLEDGE->flag(mc,shot);
            case ARM->{
                if(!p.getMainHandItem().is(Items.IRON_SWORD)){
                    if(age%12==1&&p.getInventory().getItem(swordSlot).is(Items.IRON_SWORD))
                        KeyMapping.click(mc.options.keyHotbarSlots[swordSlot].getKey());
                }else if(armed&&!crouch)move(Step.LINE);
            }
            case LINE->{
                var left=SandField.post(0);
                if(!go(mc,left.x-2.2,left.z,.32,false)&&!writing)break;
                boolean aim=walk.face(mc,left.x,left.y+1.25,left.z);
                var shield=body(mc,0);
                if(photo(mc,shot,"rank",aim&&stance==1&&phase==Phase.STANDOFF&&shield!=null&&
                        shield.distanceToSqr(left)<1.5))move(Step.FRIEND);
            }
            case FRIEND->{
                if(allies>0){move(Step.FLANK);break;}
                var ally=body(mc,0);var copper=body(mc,3);
                check(ally!=null,"lost the wheat shield before friendly-fire check");
                if(phase!=Phase.WAR||!hostile||copper==null||!copper.visibleEnemy()){
                    walk.face(mc,ally.getX(),ally.getY()+1.2,ally.getZ());break;
                }
                attack(mc,ally,true);
            }
            case FLANK->{
                if(!go(mc,CENTER.x-10.7,CENTER.z-.8,.4,false)&&!writing)break;
                boolean aim=walk.face(mc,CENTER.x,CENTER.y+1.2,CENTER.z);
                if(photo(mc,shot,"flank",aim&&go==1&&phase==Phase.WAR&&enemy(mc)!=null))move(Step.FIGHT);
            }
            case FIGHT->{
                if(landed>0){
                    // Leave immediately. Back up while the first impact frame is being written.
                    mc.options.keyDown.setDown(true);
                    if(photo(mc,shot,"strike",true))move(Step.FALL_BACK);
                    break;
                }
                check(phase==Phase.WAR,"no personal hit");
                var target=enemy(mc);
                if(target==null)go(mc,CENTER.x-6,CENTER.z,.5,false);
                else attack(mc,target,false);
            }
            case FALL_BACK->{
                // Cross the gap between standards and stop on the road, outside
                // the field but still close enough to witness the living troops.
                if(p.getX()>WATCH.x+4)go(mc,WATCH.x+3,WATCH.z,.45,true);
                else if(go(mc,11728.5,WATCH.z,.55,true))move(Step.WATCH);
            }
            case WATCH->{
                boolean aim=walk.face(mc,CENTER.x,CENTER.y+1.35,CENTER.z);
                if(photo(mc,shot,"result",aim&&out&&phase==Phase.TRUCE&&(hire!=null||owner!=0)&&announced==owner))
                    move(hire==null?Step.DONE:Step.PAY);
            }
            case DONE->{return age>=12&&mc.screen==null&&p.onGround();}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var f=SandFront.get(level);
        int wear=p.getInventory().getItem(swordSlot).getDamageValue()-initialWear;
        check(step==Step.DONE&&fault==null&&looks==1&&stands==1&&go==1&&deployed&&hostile&&allies==1&&
                attacks>0&&swings>=attacks&&landed>0&&wear>0&&owner==announced&&owner==f.owner()&&
                out&&(hire==null?!SandField.inside(p.position()):p.distanceToSqr(WATCH)<1)&&p.distanceToSqr(CENTER)<60*60&&p.isAlive()&&
                f.phase()==Phase.TRUCE&&f.allegiance(player)==0&&walked>150,"missing field evidence");
        civilian();fares(f,clock,owner);
        if(hire!=null){hire.verify(p,f,landed,wear,walked);return;}
        log("REGIONAL_SAND_JOIN_OK batch="+batch+" side=1 hits="+landed+" wear="+wear+" friendlyDamage=0"+
                " wheat="+f.alive(1)+" copper="+f.alive(2)+" owner="+owner+" fare123="+
                Waystation.sandQuote(134,123,f,clock)+" fare135="+Waystation.sandQuote(134,135,f,clock)+
                " silver=6 civilian=true hp="+p.getHealth()+" low="+low+" natural=true walked="+walked);
    }
}
