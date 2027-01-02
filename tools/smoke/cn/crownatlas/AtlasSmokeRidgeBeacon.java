package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.RidgeBeacon.*;
import static java.lang.Math.*;

/** Sandford to the red cut, on foot. No travel fixture, horse, paid guide,
 * altered clock, block edit or opening any unmarked container. */
final class AtlasSmokeRidgeBeacon implements AtlasSmokeRegional {
    private enum Step { NORTH,POST,ROAD,MAST,TURN,FIRE,PATH,BELOW,UP,VIEW,SEAT,STORE,OPEN,TAKE,
                        AGAIN,EMPTY,DOWN,BACK,END }
    private static final List<String> SHOTS=List.of("distant","smoke","stairs","lookout","stores",
            "bread","empty","return").stream().map(k->"regional_ridge_beacon_"+k).toList();
    private static final BlockPos POLE=new BlockPos(X+5,176,Z+7),HEARTH=new BlockPos(X+3,170,Z+11);
    private static final double[][] ROUTE={
            {10684,153,8569.5},{10684,155,8560.5},{10684,158,8554},
            {10676,161.5,8554},{10676,163.5,8549},{10681,165.5,8549},
            {10681,168,8554.3},{10678.7,168,8554.3}};
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line line=CoachMotion.route(134,123);
    private final UUID owner;
    private final long start;
    private Vec3 last;
    private double walked;
    private long tick;
    private int gates,shot,age,node;
    private double seek=4;
    private boolean writing;
    private volatile Step step=Step.NORTH;
    private volatile boolean mast,fire,ready,taken,closed,empty,returned;
    private boolean post;
    private BarrelBlockEntity box;

    AtlasSmokeRidgeBeacon(ServerPlayer p){
        owner=p.getUUID();start=p.serverLevel().getGameTime();last=p.position();
        check(p.distanceToSqr(11721.5,71,8124.5)<.01&&start<400&&p.getInventory().isEmpty(),"fresh Sandford only");
    }
    @Override public List<String> frames(){return SHOTS;}
    private static boolean sees(ServerPlayer p,BlockPos pos,double h){
        if(p.serverLevel().getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null)return false;
        // The low fire grate is viewed from below. Check its near lip;
        // a ray to the middle of the fire would strike its pedestal first.
        double offset=pos.equals(HEARTH)?.83:.5;
        var end=new Vec3(pos.getX()+offset,pos.getY()+h,pos.getZ()+offset);
        var hit=p.serverLevel().clip(new ClipContext(p.getEyePosition(),end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos);
    }
    private static boolean near(Vec3 p,int i){
        var a=ROUTE[i];
        return hypot(a[0]-p.x,a[2]-p.z)<.72&&abs(a[1]-p.y)<=.56;
    }
    private boolean stocked(){
        var food=box.getItem(0);
        for(int i=1;i<box.getContainerSize();i++)if(!box.getItem(i).isEmpty())return false;
        return food.is(Items.BREAD)&&food.getCount()==2&&!food.hasTag();
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var feet=p.position();
        var d=feet.subtract(last);long now=l.getGameTime();
        check((tick==0||now==tick+1)&&l.getDayTime()==now&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                p.getUUID().equals(owner)&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&!p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                !b.locked()&&b.coins(owner)==6&&d.horizontalDistance()<1.8&&abs(d.y)<1.5,
                "clock, movement or money "+last+" -> "+feet);
        tick=now;last=feet;walked+=d.horizontalDistance();
        if(!post&&p.distanceToSqr(11601.5,71.5,7996.5)<2)post=true;
        var stage=step;
        if(stage==Step.MAST&&!mast&&p.onGround()&&sees(p,POLE,.5)){
            check(post&&walked>1300&&p.distanceToSqr(Vec3.atCenterOf(POLE))>60*60&&
                    l.getBlockState(POLE).is(Blocks.STRIPPED_DARK_OAK_LOG),"missed mast");
            log("RIDGE_MAST walked="+round(walked)+" at="+now+" feet="+feet);mast=true;
        }
        if(stage==Step.FIRE&&!fire&&p.onGround()&&sees(p,HEARTH,.34)){
            box=barrel(l);
            check(mast&&l.getBlockState(HEARTH).is(Blocks.CAMPFIRE)&&box!=null&&stocked()&&
                    p.getInventory().isEmpty()&&Atlas.at(p.getBlockX(),p.getBlockZ()).road(),"not at the signal");
            log("RIDGE_FIRE road=true seal=true bread=2 at="+now+" feet="+feet);fire=true;
        }
        if(!fire)return;
        check(box==barrel(l),"original sealed barrel changed");
        if(gates<15&&near(feet,gates<8?gates:14-gates))gates++;
        if(stage==Step.STORE&&!ready&&p.onGround()&&gates==8&&near(feet,7)&&sees(p,CASK,.5)){
            check(p.containerMenu==p.inventoryMenu&&p.getInventory().isEmpty()&&stocked(),"invalid arrival");
            log("RIDGE_TOP gates=8 bread=2 at="+now+" feet="+feet);ready=true;
        }
        if(p.containerMenu!=p.inventoryMenu)
            check(ready&&p.containerMenu instanceof ChestMenu m&&m.getContainer()==box,"wrong open container");
        if(!taken&&stage==Step.TAKE&&box.isEmpty()){
            check(ready&&near(feet,7)&&p.getInventory().countItem(Items.BREAD)==2,"not a real transfer");
            log("RIDGE_TAKE bread=2 stock=0 silver=6 at="+now);taken=true;
        }
        if(taken){
            check(box.isEmpty()&&p.getInventory().countItem(Items.BREAD)==2,"duplicate stock");
            if(stage==Step.AGAIN&&p.containerMenu==p.inventoryMenu)closed=true;
            if(!empty&&closed&&stage==Step.EMPTY&&p.containerMenu!=p.inventoryMenu){
                log("RIDGE_REOPEN original=true bread=2 stock=0 at="+now);empty=true;
            }
            if(!returned&&empty&&gates==15&&stage==Step.END&&p.onGround()&&
                    p.distanceToSqr(10690.78,153.47,8569.67)<1&&Atlas.at(p.getBlockX(),p.getBlockZ()).road())
                returned=true;
        }else check(stocked()&&p.getInventory().countItem(Items.BREAD)==0,"premature transfer");
    }
    private void next(Step s){age=0;step=s;}
    private boolean go(Minecraft mc,double x,double z){return walk.go(mc,x,z,.255)&&mc.player.onGround();}
    private boolean route(Minecraft mc){return go(mc,ROUTE[node][0],ROUTE[node][2]);}
    private boolean road(Minecraft mc,double stop){
        var a=line.at(134,seek);
        while(seek<stop&&hypot(a.x()-mc.player.getX(),a.z()-mc.player.getZ())<4.8){
            seek=min(stop,seek+.5);a=line.at(134,seek);
        }
        return go(mc,a.x(),a.z())&&seek==stop;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shoot,boolean can){
        if(!writing&&!can)return false;
        writing=!shoot.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean aim(Minecraft mc){
        return walk.face(mc,CASK.getX()+.5,CASK.getY()+.5,CASK.getZ()+.5)&&
                mc.hitResult instanceof BlockHitResult hit&&hit.getType()==HitResult.Type.BLOCK&&
                hit.getBlockPos().equals(CASK);
    }
    private void open(Minecraft mc,Step menu){
        check(ready&&aim(mc)&&mc.player.getMainHandItem().isEmpty()&&mc.player.onGround(),"lost marked cask");
        next(menu);
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shoot){
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        check(++age<(step==Step.ROAD?7600:1250),"timeout "+step+" node="+node+" seek="+seek+" feet="+p.position());
        if(age%520==0)log("RIDGE_PROGRESS step="+step+" node="+node+" seek="+seek+" feet="+p.position());
        switch(step){
            case NORTH->{if(go(mc,11721.5,7996.5))next(Step.POST);}
            case POST->{if(go(mc,11601.5,7996.5))next(Step.ROAD);}
            case ROAD->{if(road(mc,1074))next(Step.MAST);}
            case MAST->{if(photo(mc,shoot,walk.face(mc,10678,169,8551)&&mast&&age>24))next(Step.TURN);}
            case TURN->{if(road(mc,1145))next(Step.FIRE);}
            case FIRE->{if(photo(mc,shoot,walk.face(mc,10679,165,8553)&&fire&&age>20))next(Step.PATH);}
            case PATH->{if(route(mc)&&++node==2)next(Step.BELOW);}
            case BELOW->{if(photo(mc,shoot,walk.face(mc,10682,161,8553)&&age>14))next(Step.UP);}
            case UP->{if(route(mc)&&++node==7)next(Step.VIEW);}
            case VIEW->{if(photo(mc,shoot,walk.face(mc,10664,149.7,8592)&&age>20))next(Step.SEAT);}
            case SEAT->{if(route(mc))next(Step.STORE);}
            case STORE->{if(photo(mc,shoot,aim(mc)&&ready&&age>15))open(mc,Step.OPEN);}
            case OPEN,EMPTY->{
                if(!(mc.screen instanceof ContainerScreen screen)||age<12)break;
                var menu=screen.getMenu();
                check(menu.getRowCount()==3&&menu.getCarried().isEmpty(),"bad barrel");
                for(int i=step==Step.OPEN?1:0;i<27;i++)check(!menu.getSlot(i).hasItem(),"unexpected supplies");
                if(step==Step.OPEN){
                    var slot=menu.getSlot(0).getItem();
                    check(slot.is(Items.BREAD)&&slot.getCount()==2,"bread missing");
                    if(photo(mc,shoot,true)){
                        next(Step.TAKE);
                        mc.gameMode.handleInventoryMouseClick(menu.containerId,0,(p.getInventory().selected+1)%9,ClickType.SWAP,p);
                    }
                }else if(photo(mc,shoot,empty)){
                    screen.onClose();node=6;next(Step.DOWN);
                }
            }
            case TAKE->{
                if(taken&&mc.screen instanceof ContainerScreen screen&&age>9){
                    check(p.getInventory().countItem(Items.BREAD)==2&&p.getMainHandItem().isEmpty(),"lost provisions");
                    screen.onClose();next(Step.AGAIN);
                }
            }
            case AGAIN->{if(aim(mc)&&closed&&age>16)open(mc,Step.EMPTY);}
            case DOWN->{if(route(mc)&&--node<0)next(Step.BACK);}
            case BACK->{if(go(mc,10690.78,8569.67))next(Step.END);}
            case END->{return photo(mc,shoot,walk.face(mc,10679,165,8553)&&returned&&age>12);}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(mast&&fire&&ready&&taken&&empty&&returned&&p.onGround()&&box==barrel(p.serverLevel())&&
                box.isEmpty()&&p.containerMenu==p.inventoryMenu&&p.getInventory().countItem(Items.BREAD)==2&&
                shot==SHOTS.size()&&gates==15&&walked>1460&&walked<1510&&tick-start>5800,
                "incomplete ridge walk "+walked+" "+gates);
        log("REGIONAL_RIDGE_BEACON_OK gates=15 walked="+round(walked)+" ticks="+(tick-start)+
                " bread=2 stock=0 silver=6 same=true road=true natural=true fixture=false");
    }
}
