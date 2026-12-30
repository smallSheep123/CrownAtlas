package cn.crownatlas;

import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;

/** Start with a full stomach. The journey on foot provides the hunger.
 * Each blaze has to be in actual line of sight before we walk towards it.
 * Both interactions are vanilla right-clicks. The original route remains
 * an adventure start, the hunter route also covers standard survival. */
final class AtlasSmokeWild implements AtlasSmokeRegional {
    private static final List<String> PHOTOS=List.of("regional_wild_turn","regional_wild_trail",
            "regional_wild_shelter","regional_wild_bench","regional_wild_meal");
    private static final List<Routes.Point> ROAD=RegionalRoads.at(0,Routes.N).line().stream()
            .takeWhile(p->p.z()>-481).toList();
    private static final BlockPos BENCH=new BlockPos(72,101,-571),CAKE=new BlockPos(72,102,-570);
    record Blaze(BlockPos cloth,double x,double z){}
    static List<Blaze> blazes(){return MARKS;}
    // Stand beside a mark, never inside the post. Trees in the real world
    // block several of the apparent straight paths on the elevation map.
    private static final List<Blaze> MARKS=List.of(
            new Blaze(new BlockPos( 2, 94,-484), 2.5,-485.5),
            new Blaze(new BlockPos( 7, 97,-495), 6.5,-491.5),
            new Blaze(new BlockPos(17, 99,-506),18.5,-503.5),
            new Blaze(new BlockPos(27,100,-516),26.5,-517.5),
            new Blaze(new BlockPos(38,100,-527),36.5,-527.5),
            new Blaze(new BlockPos(46,103,-539),44.5,-540.5),
            new Blaze(new BlockPos(56,105,-549),53.5,-546.5),
            new Blaze(new BlockPos(61,105,-557),59.5,-557.5));
    @Override public List<String> frames(){return PHOTOS;}

    private Vec3 previous;
    private double walked;
    private int ticks,hungry;
    private boolean inside;
    private volatile int viewing=-1,seen;
    private volatile boolean opened,eaten;
    AtlasSmokeWild(ServerPlayer p){this(p,GameType.ADVENTURE);}
    AtlasSmokeWild(ServerPlayer p,GameType required){
        previous=p.position();
        check(p.serverLevel().getDifficulty()==Difficulty.NORMAL&&p.getFoodData().getFoodLevel()==20&&
                p.gameMode.getGameModeForPlayer()==required,"expected "+required+" on normal");
    }
    private void observe(ServerPlayer p){
        if(seen>=MARKS.size()||viewing!=seen||!p.onGround())return;
        var pos=MARKS.get(seen).cloth();
        var eye=p.getEyePosition();
        var aim=Vec3.atCenterOf(pos);
        var view=aim.subtract(eye);
        if(p.getLookAngle().dot(view.normalize())<.995)return;
        var level=p.serverLevel();
        var hit=level.clip(new ClipContext(eye,aim,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        check(view.length()<19&&level.getBlockState(pos).is(Blocks.ORANGE_WOOL)&&
                level.getBlockState(pos.below()).is(Blocks.MOSSY_COBBLESTONE)&&
                hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos),
                "hidden blaze "+seen+" at "+pos+" from "+eye+" hit="+hit);
        var cell=Atlas.at(p.getBlockX(),p.getBlockZ());
        check(seen==0?cell.road()&&cell.route()==Routes.KING:!cell.road(),"wrong approach to mark "+seen);
        if(seen==0||seen==4||seen==7){
            var lamp=(seen==0?pos.west():pos.east()).above();
            check(level.getBlockState(lamp).is(Blocks.LANTERN),"lost lamp");
            if(seen==0){
                var light=level.clip(new ClipContext(eye,Vec3.atCenterOf(lamp),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
                check(light.getType()==HitResult.Type.BLOCK&&light.getBlockPos().equals(lamp),"roadside lantern hidden");
            }
        }
        log("WILD_SIGHT mark="+(seen+1)+" from="+p.position()+" to="+pos+" distance="+view.length());
        seen++;
    }
    @Override public void sample(ServerPlayer p){
        ticks++;
        check(p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.getAbilities().flying&&
                !p.isInWater()&&!p.isInWall(),"unsafe traveller "+p.position());
        double stride=p.position().subtract(previous).horizontalDistance();
        check(stride<5,"discontinuous walk "+stride);
        previous=p.position();
        walked+=stride;
        observe(p);
        if(p.getBlockZ()>-568||p.getBlockX()!=71)return;
        var world=p.serverLevel();
        if(!inside){
            check(seen==MARKS.size()&&world.getBlockState(new BlockPos(71,103,-566)).is(Blocks.LANTERN)&&
                    world.getBlockState(new BlockPos(70,101,-570)).is(Blocks.ORANGE_BED)&&
                    world.getBlockState(new BlockPos(70,101,-571)).is(Blocks.ORANGE_BED)&&
                    world.getBlockState(BENCH).is(Blocks.CRAFTING_TABLE),"missing shelter");
            inside=true;
            log("WILD_ENTRY feet="+p.position()+" walked="+walked+" hunger="+p.getFoodData().getFoodLevel());
        }
        int uses=p.getStats().getValue(Stats.CUSTOM.get(Stats.INTERACT_WITH_CRAFTING_TABLE));
        int food=p.getFoodData().getFoodLevel();
        if(p.containerMenu instanceof CraftingMenu){
            check(uses==1&&food<=18,"no hunger or unexpected bench count "+uses+" food="+food);
            hungry=food;
            opened=true;
        }
        var cake=world.getBlockState(CAKE);
        check(cake.is(Blocks.CAKE),"missing provisions");
        int bites=cake.getValue(CakeBlock.BITES);
        int meals=p.getStats().getValue(Stats.CUSTOM.get(Stats.EAT_CAKE_SLICE));
        check(uses<=1&&meals==bites&&bites<=1,"repeated or missing interaction");
        if(bites==1){
            check(opened&&uses==1&&food==hungry+2,"meal not credited "+food+" from "+hungry);
            eaten=true;
        }else check(!eaten,"cake restocked");
    }
    @Override public void verify(ServerPlayer p){
        int sprint=p.getStats().getValue(Stats.CUSTOM.get(Stats.SPRINT_ONE_CM));
        check(seen==8&&inside&&opened&&eaten&&p.containerMenu==p.inventoryMenu&&p.onGround()&&
                p.getBlockX()==71&&p.getBlockZ()<=-570&&walked>650&&sprint>25000,"incomplete forest walk");
        log("REGIONAL_WILD_OK marks="+seen+" lamps=3 bed=1 bench=1 bites=1 hunger="+hungry+
                "->"+p.getFoodData().getFoodLevel()+" sprintCm="+sprint+" walked="+walked+" ticks="+ticks);
    }

    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int step,age,index,mark;
    private void next(){step++;age=0;}
    private boolean go(Minecraft mc,double x,double z,boolean run){
        boolean reached=walk.go(mc,x,z,run?.52:.28);
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(run);
            mc.options.keyJump.setDown(mc.player.onGround()&&mc.player.horizontalCollision);
        }
        return reached&&mc.player.onGround();
    }
    private boolean use(Minecraft mc,BlockPos pos,double above){
        if(mc.screen!=null||!walk.face(mc,pos.getX()+.5,pos.getY()+above,pos.getZ()+.5)||
                !(mc.hitResult instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK||
                !hit.getBlockPos().equals(pos))return false;
        KeyMapping.click(mc.options.keyUse.getKey());
        return true;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
        if(++age>(step==0?3800:340))
            throw new IllegalStateException("wild step="+step+" road="+index+" mark="+mark+" seen="+seen+
                    " feet="+p.position()+" hit="+mc.hitResult+" menu="+mc.screen);
        switch(step){
            case 0->{
                if(age%240==0)log("WILD_ROAD node="+index+" feet="+p.position()+" food="+p.getFoodData().getFoodLevel());
                if(index<ROAD.size()){
                    var node=ROAD.get(index);
                    if(go(mc,node.x()+.5,node.z()+.5,true))index++;
                }else if(go(mc,-4.5,-480.5,true))next();
            }
            case 1->{
                var a=MARKS.get(mark).cloth();
                if(!walk.face(mc,a.getX()+.5,a.getY()+.5,a.getZ()+.5))break;
                viewing=mark;
                if(seen>mark&&(mark==0?photo.test(mc,PHOTOS.get(0)):mark!=4||photo.test(mc,PHOTOS.get(1))))next();
            }
            case 2->{
                var b=MARKS.get(mark);
                if(go(mc,b.x(),b.z(),false)){
                    if(++mark==MARKS.size())next();
                    else{step=1;age=0;}
                }else if(age%100==0)log("WILD_WALK mark="+mark+" feet="+p.position());
            }
            case 3->{if(go(mc,68.5,-558.5,false))next();}
            case 4->{if(go(mc,71.5,-562.5,false))next();}
            case 5->{if(walk.face(mc,71.5,103,-566)&&age>12&&photo.test(mc,PHOTOS.get(2)))next();}
            case 6->{if(go(mc,71.5,-570.5,false))next();}
            case 7->{if(age>6&&use(mc,BENCH,.55))next();}
            case 8->{
                if(opened&&mc.screen instanceof CraftingScreen&&age>10&&photo.test(mc,PHOTOS.get(3))){
                    mc.screen.onClose();next();
                }
            }
            case 9->{if(age>10&&use(mc,CAKE,.24))next();}
            case 10->{if(eaten&&age>10&&mc.level.getBlockState(CAKE).getValue(CakeBlock.BITES)==1&&
                    photo.test(mc,PHOTOS.get(4)))return true;}
        }
        return false;
    }
}
