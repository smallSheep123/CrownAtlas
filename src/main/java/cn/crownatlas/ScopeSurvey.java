package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.world.level.block.Blocks.*;

/** One reading per deliberate use of a vanilla spyglass. The ordinary
 * chart carries surface pins. A soldier is never a map target. */
final class ScopeSurvey {
    static final BlockPos FLAG=new BlockPos(526,74,FenWatch.GATE);
    static final String KEY="journey.crownatlas.scope.";
    static final int HOLD=20,PERIOD=4;
    // Either a fixed block or a particular live body, never the entity
    // itself. Following its movement does not reset a steady observation.
    private Object focus;
    private Vec3 start;
    private long since;
    private int duration;
    private boolean reported;

    private void reset(){
        focus=null;start=null;duration=0;reported=false;
    }
    // A release, interrupted use or a different first surface starts over.
    boolean waiting(int used){
        if(used<=0||used<duration)reset();
        duration=used;
        return used>0&&!reported;
    }
    boolean steady(Object hit,long tick){
        if(reported||duration<=0)return false;
        if(hit==null||!hit.equals(focus)){
            focus=hit;since=tick;
            return false;
        }
        if(duration<HOLD||tick-since<HOLD)return false;
        reported=true;
        return true;
    }

    boolean observe(ServerPlayer p,SurveyMap map,long tick,int radius){
        if(!waiting(p.isScoping()&&!p.isSpectator()?p.getTicksUsingItem():0)||tick%PERIOD!=0)return false;
        var level=p.serverLevel();
        var eye=p.getEyePosition();
        int view=Math.max(0,level.getServer().getPlayerList().getViewDistance()-1)*16;
        int reach=Math.min(radius,view);
        var soldier=SandLens.sight(p,eye,reach);
        if(soldier!=null){
            var face=soldier.face();
            if(!face.equals(focus))start=soldier.soldier().position();
            if(steady(face,tick)){
                p.displayClientMessage(soldier.reading(eye,start),true);
                SurveyWalk.learn(p,SandIntel.glass(soldier.phase(),tick));
            }
            return false;
        }
        var west=WestScout.sight(p,eye,reach,tick);
        if(west!=null){
            if(steady(west.face(),tick))p.displayClientMessage(west.reading(p,eye),true);
            return false;
        }
        var hit=firstSurface(p,map,eye,reach);
        if(!steady(hit,tick))return false;
        double dx=hit.getX()+.5-eye.x,dz=hit.getZ()+.5-eye.z;
        var heading=Component.translatable("journey.crownatlas.tracks.dir."+CompanionBearing.octant(dx,dz));
        long metres=Math.round(Math.hypot(dx,dz));
        if(p.isShiftKeyDown()){
            boolean added=mark(map,hit);
            p.displayClientMessage(added?Component.translatable(KEY+"marked",heading,metres,
                    Component.keybind("chart.crownatlas.key")):Component.translatable(KEY+"kept"),true);
            return added;
        }
        if(hit.equals(FLAG)&&level.getBlockState(hit).is(YELLOW_WOOL)&&
                level.getBlockState(hit.below()).is(MOSSY_STONE_BRICKS)&&level.getBlockState(hit.above()).is(LANTERN)){
            String passage=arches((x,z)->visible(p,map,eye,x,z,reach)&&open(level,x,z));
            p.displayClientMessage(Component.translatable(KEY+"gate",heading,metres,Component.translatable(KEY+passage)),true);
        }else p.displayClientMessage(Component.translatable(KEY+"measure",heading,metres),true);
        return false;
    }
    static boolean mark(SurveyMap map,BlockPos hit){
        return hit!=null&&map.pin()==null&&map.mark(hit.atY(0));
    }
    private static BlockPos firstSurface(ServerPlayer p,SurveyMap map,Vec3 eye,int reach){
        if(reach<8)return null;
        // Normalize the float view vector and keep the endpoint inside
        // ChartSight's strict 64 m bound even on an exactly level sight.
        var end=eye.add(p.getLookAngle().normalize().scale(reach-1.e-6));
        var level=p.serverLevel();
        if(!loaded(level,eye,end))return null;
        var trace=level.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,p));
        if(trace.getType()!=HitResult.Type.BLOCK)return null;
        var hit=trace.getBlockPos();
        return inRange(eye,Vec3.atCenterOf(hit),reach)&&map.sheet.known(hit.getX(),hit.getZ())?hit:null;
    }
    static boolean inRange(Vec3 eye,Vec3 target,int radius){
        double dx=target.x-eye.x,dz=target.z-eye.z;
        return dx*dx+dz*dz>=64&&radius>=8&&radius<=64&&eye.distanceToSqr(target)<=radius*radius;
    }
    private static boolean loaded(ServerLevel l,Vec3 a,Vec3 b){
        return ChartSight.loaded((cx,cz)->l.getChunkSource().getChunkNow(cx,cz)!=null,a.x,a.z,b.x,b.z);
    }
    private static boolean visible(ServerPlayer p,SurveyMap map,Vec3 eye,int x,int z,int reach){
        var at=new Vec3(x+.5,64.6,z+.5);
        if(!map.sheet.known(x,z)||!inRange(eye,at,reach)||!loaded(p.serverLevel(),eye,at))return false;
        return p.serverLevel().clip(new ClipContext(eye,at,ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,p))
                .getType()==HitResult.Type.MISS;
    }
    // Certify just a three-wide shallow skiff line under each opening.
    // A hidden row is unknown, never a claim about an obstruction behind it.
    private static boolean open(ServerLevel l,int x,int z){
        var at=new BlockPos(x,63,z);
        var water=l.getFluidState(at);
        return water.isSourceOfType(Fluids.WATER)&&l.getBlockState(at).is(WATER)&&
                l.isEmptyBlock(at.above())&&l.isEmptyBlock(at.above(2))&&l.isEmptyBlock(at.above(3));
    }
    interface Passage {boolean clear(int x,int z);}
    private static boolean through(Passage passage,int centre){
        for(int x=centre-1;x<=centre+1;x++)for(int z=FenWatch.GATE-1;z<=FenWatch.GATE+1;z++)
            if(!passage.clear(x,z))return false;
        return true;
    }
    static String arches(Passage passage){
        boolean west=through(passage,520),east=through(passage,531);
        return west?east?"both":"west":east?"east":"unknown";
    }
}
