package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;

/** No kit, position edit, marker, actor or time fixture. The same infantryman
 * is hidden by a solid standard, then followed from the side as he moves.
 * Look at a real archer under Shift before previewing the choice to join. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSandScope implements AtlasSmokeRegional {
    private enum Step { ROAD, EAST, PRICE, BUY, POST, BLOCKED, SIDE, MARCH, NORTH, RANK, SOUTH, STOW, OFFER, DONE }
    private static final String PREFIX="regional_sand_scope_",KEY="journey.crownatlas.sand.";
    private static final Vec3 WATCH=SandField.watch();
    private static final BlockPos POLE=SandField.flag(1).above();
    private static volatile WeakReference<AtlasSmokeSandScope> active=new WeakReference<>(null);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID who;
    private UUID batch;
    private Vec3 last,first;
    private double walked;
    private long opening;
    private volatile long now,elapsed;
    private volatile Step step=Step.ROAD;
    private volatile boolean bought,low,empty,posted;
    private volatile int north,south,blocked,moving,lined;
    private volatile double stride;
    private int age,clicks,tip,offer,receipt,how,foot,bow,terms,choose,unexpected;
    private boolean writing;
    private volatile long click=-1;

    AtlasSmokeSandScope(ServerPlayer p){
        who=p.getUUID();last=p.position();
        check(Boolean.getBoolean("atlas.smoke")&&p.serverLevel().getServer().isSingleplayerOwner(p.getGameProfile())&&
                p.distanceToSqr(11721.5,71,8124.5)<.01&&p.getInventory().isEmpty()&&
                VoyageBook.get(p.serverLevel()).coins(who)==6,"wrong glass start");
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){
        return List.of(PREFIX+"price",PREFIX+"buy",PREFIX+"post",PREFIX+"march",PREFIX+"bow",PREFIX+"choice");
    }
    @SubscribeEvent public static void onChat(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a!=null&&e.getMessage().getContents() instanceof TranslatableContents text)a.notice(text);
    }
    private static boolean key(Object o,String suffix){
        return o instanceof Component c&&c.getContents() instanceof TranslatableContents t&&t.getKey().equals(KEY+suffix);
    }
    private void notice(TranslatableContents t){
        if(t.getKey().startsWith(ScopeSurvey.KEY))unexpected++;
        if(!t.getKey().startsWith(KEY))return;
        var args=t.getArgs();
        switch(t.getKey().substring(KEY.length())){
            case "glass.rack"->tip++;
            case "glass.offer"->{
                if(step==Step.PRICE&&args.length==2&&"2".equals(""+args[0])&&"6".equals(""+args[1]))offer++;
                else unexpected++;
            }
            case "bought"->{
                if(step==Step.BUY&&args.length==2&&"2".equals(""+args[0])&&"4".equals(""+args[1]))receipt++;
                else unexpected++;
            }
            case "glass.use"->how++;
            case "glass.report"->{
                int metres=args.length==3?Integer.parseInt(String.valueOf(args[1])):0;
                if(step==Step.NORTH&&metres>=20&&metres<=50&&key(args[0],"wheatFoot")&&key(args[2],"glass.marching"))foot++;
                else if(step==Step.SOUTH&&metres>=26&&metres<=29&&key(args[0],"copperBow")&&key(args[2],"glass.line"))bow++;
                else unexpected++;
            }
            case "glass.wounded"->unexpected++;
            case "terms"->terms++;
            case "choose"->choose++;
            default->{return;}
        }
        log("GLASS_NOTE step="+step+" key="+t.getKey()+" valid="+(unexpected==0));
    }

    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var f=SandFront.get(l);
        long clock=l.getGameTime();
        double shift=p.position().subtract(last).horizontalDistance();
        check(p.getUUID().equals(who)&&p.isAlive()&&p.getHealth()==20&&!p.isPassenger()&&!p.isInWall()&&
                !p.isInWaterOrBubble()&&!p.getAbilities().mayfly&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                shift<1.3&&clock==l.getDayTime()&&(now==0||clock==now+1)&&!b.locked()&&b.contract(who)==null&&
                b.escorts.live(who)==null&&!f.locked()&&f.allegiance(who)==0&&SurveyMap.pin(p)==null,"observer changed");
        last=p.position();walked+=shift;low=p.isShiftKeyDown();empty=p.getMainHandItem().isEmpty();
        var bag=p.getInventory();
        if(!bought&&!bag.isEmpty()){
            check(step==Step.BUY&&low&&click>=0&&b.coins(who)==4,"free glass");
            bought=true;
        }
        if(bought){
            var glass=bag.getItem(0);
            check(glass.is(Items.SPYGLASS)&&!glass.hasTag()&&glass.getCount()==1&&b.coins(who)==4,"lost or doubled glass");
            for(int i=1;i<bag.getContainerSize();i++)check(bag.getItem(i).isEmpty(),"foreign cargo");
        }else check(b.coins(who)==6,"preview charged");
        now=clock;
        if(f.phase()==Phase.PEACE){check(batch==null,"missing muster");return;}
        if(batch==null){batch=f.batch();opening=f.opened();}
        elapsed=clock-opening;
        check(f.phase()==Phase.STANDOFF&&batch.equals(f.batch())&&f.alive(1)==12&&f.alive(2)==12,"late or altered field");
        if(!f.scene.active()){check(north==0,"lost scene");return;}
        var a=f.scene.fighter(0);var c=f.scene.fighter(4);
        check(a!=null&&c!=null&&a.gateSide()==3&&c.gateSide()==4&&a.getHealth()==20&&c.getHealth()==20&&
                a.getMainHandItem().is(Items.IRON_SWORD)&&c.getMainHandItem().is(Items.BOW)&&
                !a.gateHostile(p)&&!c.gateHostile(p),"changed pair");
        if(north==0){north=a.getId();south=c.getId();}
        check(a.getId()==north&&c.getId()==south,"replaced pair");
        posted=elapsed>SandMarch.RESUME&&c.onGround()&&c.distanceToSqr(SandField.post(4))<1.5;
        if(!p.isScoping())return;
        var eye=p.getEyePosition();
        var sight=SandLens.sight(p,eye,SurveyWalk.actorRadius(p));
        if(step==Step.BLOCKED){
            var hit=l.clip(new ClipContext(eye,eye.add(p.getLookAngle().scale(8)),ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.ANY,p));
            check(sight==null&&!p.hasLineOfSight(a)&&POLE.equals(hit.getBlockPos()),"saw through flag");
            blocked++;
        }else if(step==Step.NORTH&&sight!=null){
            check(sight.soldier()==a&&p.hasLineOfSight(a)&&!low&&p.distanceToSqr(WATCH)<1,"wrong file");
            if(first==null)first=a.position();
            stride=Math.max(stride,a.position().subtract(first).horizontalDistance());
            moving++;
        }else if(step==Step.SOUTH&&sight!=null){
            check(sight.soldier()==c&&p.hasLineOfSight(c)&&low&&posted&&p.distanceToSqr(WATCH)<1,"wrong bow rank");
            lined++;
        }
    }

    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.22)&&mc.player.onGround())return true;
        var p=mc.player;
        if(mc.options.keyUp.isDown()){
            if(p.onGround()&&p.horizontalCollision)mc.options.keyJump.setDown(true);
            if(Math.abs(x-p.getX())+Math.abs(z-p.getZ())>5)mc.options.keySprint.setDown(true);
        }
        return false;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String name,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,PREFIX+name);
        return !writing;
    }
    private void next(Step to){step=to;age=0;click=-1;}
    private boolean touch(Minecraft mc,BlockPos pos,boolean crouch){
        var p=mc.player;mc.options.keyShift.setDown(crouch);
        boolean face=walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
        if(click>=0)return face&&now-click>=6;
        if(!face||p.isShiftKeyDown()!=crouch||low!=crouch||!empty||!p.getMainHandItem().isEmpty()||
                !(mc.hitResult instanceof BlockHitResult hit)||!pos.equals(hit.getBlockPos()))return false;
        click=now;clicks++;
        mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
        return false;
    }
    private boolean aim(Minecraft mc,int id){
        if(id==0||!(mc.level.getEntity(id) instanceof RoadFighter unit)||!unit.isAlive())return false;
        return walk.face(mc,unit.getX(),unit.getY()+1.15,unit.getZ());
    }
    private void raise(Minecraft mc,Step to){
        var p=mc.player;
        check(!p.isUsingItem()&&p.getMainHandItem().is(Items.SPYGLASS),"cannot raise glass");
        next(to);mc.options.keyUse.setDown(true);
        mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);
    }
    private void lower(Minecraft mc,Step to){
        mc.options.keyUse.setDown(false);mc.gameMode.releaseUsingItem(mc.player);
        mc.options.keyShift.setDown(false);next(to);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(mc.level==null||mc.getOverlay()!=null||mc.player==null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(step==Step.BUY||step==Step.SOUTH||step==Step.RANK&&posted);
        if(++age%160==0)log("GLASS_WAIT step="+step+" elapsed="+elapsed+" feet="+p.position()+" samples="+blocked+","+moving+","+lined);
        check(age<1400&&unexpected==0&&ChartClient.pin()==null&&foot<=1&&bow<=1&&offer<=1&&receipt<=1,
                "stalled glass, stale report or chart edit "+step+" elapsed="+elapsed);
        switch(step){
            case ROAD->{if(go(mc,11721.5,WATCH.z))next(Step.EAST);}
            case EAST->{if(go(mc,11740.5,8208.4))next(Step.PRICE);}
            case PRICE->{
                if(touch(mc,SandArms.RACK,false)&&photo(mc,shot,"price",tip==1&&offer==1&&!bought))next(Step.BUY);
            }
            case BUY->{
                if(touch(mc,SandArms.RACK,true)&&photo(mc,shot,"buy",receipt==1&&how==1&&bought&&p.getMainHandItem().is(Items.SPYGLASS))){
                    log("GLASS_BUY batch="+batch+" elapsed="+elapsed+" price=2 coins=4 count=1");
                    next(Step.POST);
                }
            }
            case POST->{
                if(go(mc,11740.8,8210.5)&&!low&&aim(mc,north))raise(mc,Step.BLOCKED);
            }
            case BLOCKED->{
                mc.options.keyUse.setDown(true);
                boolean centered=aim(mc,north);
                if(photo(mc,shot,"post",centered&&blocked>=28&&p.isScoping()&&foot==0&&bow==0)){
                    log("GLASS_BLOCK batch="+batch+" elapsed="+elapsed+" actor="+north+" blocked="+blocked+" reports=0");
                    lower(mc,Step.SIDE);
                }
            }
            case SIDE->{if(go(mc,WATCH.x,WATCH.z))next(Step.MARCH);}
            case MARCH->{
                long from=elapsed<SandMarch.STEP+65?SandMarch.STEP:SandMarch.RESUME;
                if(aim(mc,north)&&elapsed>=from+5)raise(mc,Step.NORTH);
            }
            case NORTH->{
                mc.options.keyUse.setDown(true);boolean centered=aim(mc,north);
                if(photo(mc,shot,"march",centered&&p.isScoping()&&foot==1&&moving>=32&&stride>.5)){
                    log("GLASS_NORTH batch="+batch+" elapsed="+elapsed+" actor="+north+" moving="+moving+" travelled="+stride+" reports=1");
                    lower(mc,Step.RANK);
                }
            }
            case RANK->{
                if(aim(mc,south)&&posted&&low&&p.isShiftKeyDown()&&elapsed>990)raise(mc,Step.SOUTH);
            }
            case SOUTH->{
                mc.options.keyUse.setDown(true);boolean centered=aim(mc,south);
                if(photo(mc,shot,"bow",centered&&p.isScoping()&&bow==1&&lined>=32)){
                    log("GLASS_SOUTH batch="+batch+" elapsed="+elapsed+" actor="+south+" lined="+lined+" reports=1 shift=true pin=false");
                    lower(mc,Step.STOW);
                }
            }
            case STOW->{
                if(age==3)KeyMapping.click(mc.options.keyHotbarSlots[1].getKey());
                if(age>5&&p.getInventory().selected==1&&empty&&!low)next(Step.OFFER);
            }
            case OFFER->{
                if(touch(mc,POLE,false)&&photo(mc,shot,"choice",terms==1&&choose==1))next(Step.DONE);
            }
            case DONE->{return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        check(step==Step.DONE&&clickedOnce()&&bought&&blocked>=28&&moving>=32&&stride>.5&&lined>=32&&
                foot==1&&bow==1&&unexpected==0&&terms==1&&choose==1&&walked>100&&
                SurveyMap.pin(p)==null&&p.distanceToSqr(WATCH)<1&&SandFront.get(p.serverLevel()).allegiance(who)==0&&
                p.getInventory().countItem(Items.SPYGLASS)==1&&VoyageBook.get(p.serverLevel()).coins(who)==4,"incomplete reconnaissance");
        log("REGIONAL_SAND_SCOPE_OK batch="+batch+" elapsed="+elapsed+" neutral=true choice=true coins=4 reports=2 natural=true walked="+walked);
    }
    private boolean clickedOnce(){return clicks==3&&tip==1&&offer==1&&receipt==1&&how==1;}
}
