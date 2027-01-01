package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Inserted only into regional_fen_signal, after the real tower reload.
 * Look through the post, step sideways, read the gate, then release and
 * raise twice while crouched. No direct edits to chart, camera or position. */
final class AtlasSmokeFenSignal {
    private static final BlockPos TOP=new BlockPos(526,74,305),PIN=TOP.atY(0),OTHER=new BlockPos(531,69,306);
    private static final String MASK="regional_signal_pillar",CHART="regional_signal_map";
    private enum Phase { WALL,OBSCURED,WINDOW,MEASURE,MARK,SECOND,OPEN,MAP,CLOSE,ROW }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Phase phase=Phase.WALL;
    private volatile int hiddenTicks,measuredTicks,marks,seen;
    private int age,gate,placed,kept,extra;

    List<String> frames(List<String> watch){
        var shots=new ArrayList<>(watch);
        shots.add(shots.indexOf("regional_watch_scope"),MASK);
        shots.add(shots.indexOf("regional_watch_empty"),CHART);
        return List.copyOf(shots);
    }
    private static boolean key(Object o,String name){
        return o instanceof Component c&&c.getContents() instanceof TranslatableContents t&&name.equals(t.getKey());
    }
    void message(TranslatableContents line){
        if(!line.getKey().startsWith(ScopeSurvey.KEY))return;
        var args=line.getArgs();
        boolean north=args.length==3&&key(args[0],"journey.crownatlas.tracks.dir.n")&&"55".equals(String.valueOf(args[1]));
        switch(line.getKey()){
            case "journey.crownatlas.scope.gate"->{
                if(phase==Phase.MEASURE&&north&&key(args[2],ScopeSurvey.KEY+"both"))gate++;
                else extra++;
            }
            case "journey.crownatlas.scope.marked"->{if(phase==Phase.MARK&&north)placed++;else extra++;}
            case "journey.crownatlas.scope.kept"->{if(phase==Phase.SECOND)kept++;else extra++;}
            default->extra++;
        }
        log("SIGNAL_NOTICE key="+line.getKey()+" phase="+phase+" valid="+(extra==0));
    }
    private void next(Phase phase){this.phase=phase;age=0;}
    private void start(Minecraft mc){
        var p=mc.player;
        check(!p.isUsingItem()&&p.getMainHandItem().is(Items.SPYGLASS),"scope was not released");
        mc.options.keyUse.setDown(true);
        mc.gameMode.useItem(p,InteractionHand.MAIN_HAND);
    }
    private void release(Minecraft mc){
        mc.options.keyUse.setDown(false);
        mc.gameMode.releaseUsingItem(mc.player);
    }
    private boolean aim(Minecraft mc,BlockPos target){
        return walk.face(mc,target.getX()+.5,target.getY()+.5,target.getZ()+.5);
    }
    void sample(ServerPlayer p){
        if(phase==Phase.WALL)return;
        var pin=SurveyMap.pin(p);
        check(!SurveyMap.known(p,1500,900),"unseen region revealed");
        if(phase==Phase.OBSCURED&&p.isScoping()){
            var hit=p.serverLevel().clip(new ClipContext(p.getEyePosition(),Vec3.atCenterOf(TOP),
                    ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,p));
            check(p.getLookAngle().dot(Vec3.atCenterOf(TOP).subtract(p.getEyePosition()).normalize())>.999&&
                    hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().getX()==523&&hit.getBlockPos().getZ()==355&&
                    !StoneFerry.reachable(p,TOP)&&pin==null,"invalid pillar angle "+hit+" from "+p.position());
            hiddenTicks=Math.max(hiddenTicks,p.getTicksUsingItem());
        }
        if(phase==Phase.MEASURE){
            check(pin==null,"standing scope set a pin");
            if(p.isScoping()&&!p.isShiftKeyDown()&&StoneFerry.reachable(p,TOP))
                measuredTicks=Math.max(measuredTicks,p.getTicksUsingItem());
        }
        if(pin!=null){
            check(PIN.equals(pin),"existing pin overwritten "+pin);
            if(phase==Phase.MARK&&p.isScoping()&&p.isShiftKeyDown()&&p.getTicksUsingItem()>=20)marks=1;
            if(phase==Phase.SECOND&&p.isScoping()&&p.isShiftKeyDown()&&p.getTicksUsingItem()>=20&&
                    StoneFerry.reachable(p,OTHER)&&p.getLookAngle().dot(Vec3.atCenterOf(OTHER).subtract(p.getEyePosition()).normalize())>.999)seen=1;
        }
    }
    boolean mask(Minecraft mc,BiPredicate<Minecraft,String> write){
        ++age;
        var p=mc.player;
        switch(phase){
            case WALL->{
                p.getInventory().selected=0;
                if(!walk.go(mc,523.36,360.5,.205)||!p.onGround()||age<16||!aim(mc,TOP))break;
                start(mc);next(Phase.OBSCURED);
            }
            case OBSCURED->{
                mc.options.keyUse.setDown(true);
                if(hiddenTicks<30||!p.isScoping())break;
                check(extra==0&&gate==0&&ChartClient.pin()==null,"saw through column");
                if(!write.test(mc,MASK))break;
                log("SIGNAL_BLOCKED pillar=true notices=0 ticks="+hiddenTicks);
                release(mc);next(Phase.WINDOW);
            }
            case WINDOW->{
                // Both outermost columns must clear the edge of the west
                // pillar, not just the yellow flag at the centre of the gate.
                if(age>8&&walk.go(mc,524.96,360.5,.235)&&p.onGround()&&!p.isUsingItem()){
                    next(Phase.MEASURE);return true;
                }
            }
        }
        return false;
    }
    boolean reading(Minecraft mc){
        check(extra==0&&gate<=1&&ChartClient.pin()==null,"wrong gate report");
        return measuredTicks>=38&&gate==1;
    }
    boolean pin(Minecraft mc,BiPredicate<Minecraft,String> write){
        ++age;
        var p=mc.player;
        check(extra==0&&gate==1&&placed<=1&&kept<=1,"wrong or repeated signal report");
        if(phase==Phase.MEASURE){
            log("SIGNAL_GATE north=55 both=true pin=false ticks="+measuredTicks);
            next(Phase.MARK);return false;
        }
        if(phase==Phase.MARK||phase==Phase.SECOND){
            boolean first=phase==Phase.MARK;
            mc.options.keyShift.setDown(true);
            if(!p.isUsingItem()){
                if(age>=14&&p.isCrouching()&&aim(mc,first?TOP:OTHER))start(mc);
                return false;
            }
            mc.options.keyUse.setDown(true);
            if(age<55||!p.isScoping()||!PIN.equals(ChartClient.pin()))return false;
            if(first?placed!=1||marks!=1:kept!=1||seen!=1)return false;
            release(mc);
            log("SIGNAL_MARK pass="+(first?1:2)+" preserved="+!first+" x=526 z=305");
            next(first?Phase.SECOND:Phase.OPEN);
        }else if(phase==Phase.OPEN){
            if(age>=12&&!p.isUsingItem()&&!p.isCrouching()&&mc.screen==null){
                AtlasSmokeMap.key(mc,GLFW_KEY_M);next(Phase.MAP);
            }
        }else if(phase==Phase.MAP){
            if(!(mc.screen instanceof ChartScreen chart)||chart.view()==null||age<10)return false;
            var view=chart.view();
            check(PIN.equals(chart.source.pin())&&chart.source.known(526,305)&&!chart.source.known(1500,900)&&
                    view.contains(view.screenX(526.5),view.screenY(305.5))&&ChartClient.pin().equals(PIN),"scope pin not drawn");
            if(!write.test(mc,CHART))return false;
            log("SIGNAL_MAP key=M x=526 z=305 known=true distant=false");
            AtlasSmokeMap.key(mc,GLFW_KEY_M);next(Phase.CLOSE);
        }else if(phase==Phase.CLOSE&&mc.screen==null&&age>7){
            next(Phase.ROW);return true;
        }
        return false;
    }
    void verify(ServerPlayer p){
        check(phase==Phase.ROW&&PIN.equals(SurveyMap.pin(p))&&extra==0&&gate==1&&placed==1&&kept==1&&
                p.position().distanceToSqr(610.5,64.5,284.5)<3,"lost scoped mark on arrival");
        log("REGIONAL_SIGNAL_OK blocked=true sight=true direction=n distance=55 pass=both pin=true preserved=true east=true");
    }
}
