package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.Height;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;

/** Server-side measurements on real chunks of the brand-new QA overworld. */
final class AtlasSmokeField {
    private AtlasSmokeField(){}
    record Surface(double y,String block,boolean wet,boolean clear){}
    record Mark(View view,Vec3 position,Surface surface,boolean flying){}
    private static final double R=.299;
    private static AABB body(double x,double y,double z){
        return new AABB(x-R,y+.002,z-R,x+R,y+1.798,z+R);
    }
    // A heightmap reports an integral column top. A path, slab, stair
    // or fence can put a foot above or below it. Use the actual shapes.
    static Surface ground(ServerLevel level,double x,double z){
        double high=level.getMinBuildHeight()-1;
        String block="void";boolean wet=false;
        for(int bx=Mth.floor(x-R);bx<=Mth.floor(x+R);bx++)
            for(int bz=Mth.floor(z-R);bz<=Mth.floor(z+R);bz++){
                // A remote mark can be outside every player ticket. Vanilla
                // height queries return an empty column for an unloaded chunk.
                if(!level.hasChunk(bx>>4,bz>>4))level.getChunk(bx>>4,bz>>4);
                int top=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,bx,bz);
                for(int by=top-1;by>=Math.max(top-6,level.getMinBuildHeight());by--){
                    var pos=new BlockPos(bx,by,bz);
                    var state=level.getBlockState(pos);
                    double floor=Double.NEGATIVE_INFINITY;
                    for(var box:state.getCollisionShape(level,pos).toAabbs())
                        if(box.maxX+bx>x-R&&box.minX+bx<x+R&&box.maxZ+bz>z-R&&box.minZ+bz<z+R)
                            floor=Math.max(floor,box.maxY+by);
                    var fluid=state.getFluidState();
                    double water=fluid.isEmpty()?Double.NEGATIVE_INFINITY:by+fluid.getHeight(level,pos);
                    double lip=Math.max(water,floor);
                    if(!Double.isFinite(lip))continue;
                    if(lip>high){
                        high=lip;wet=water>floor;
                        block=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                    }
                    break;
                }
            }
        boolean free=high>=level.getMinBuildHeight()&&
                !level.getBlockCollisions(null,body(x,high,z)).iterator().hasNext();
        return new Surface(high,block,wet,free);
    }
    static void configure(ServerPlayer p){
        var level=p.serverLevel();
        var server=level.getServer();
        var rules=level.getGameRules();
        for(var rule:new GameRules.Key<?>[]{GameRules.RULE_DAYLIGHT,GameRules.RULE_WEATHER_CYCLE,
                GameRules.RULE_DOMOBSPAWNING,GameRules.RULE_DOFIRETICK,GameRules.RULE_MOBGRIEFING}){
            // Only the temporary level ever receives these rules.
            if(rules.getRule(rule) instanceof GameRules.BooleanValue value)value.set(false,server);
        }
        level.setWeatherParameters(1_000_000,0,false,false);
        var spawn=level.getSharedSpawnPos();
        var floor=ground(level,p.getX(),p.getZ());
        log("SPAWN world="+spawn+" actual="+p.position()+" surface="+floor+
                " height="+level.getMinBuildHeight()+".."+(level.getMaxBuildHeight()-1)+
                " playerClear="+!level.getBlockCollisions(p,p.getBoundingBox().deflate(.01)).iterator().hasNext());
    }
    private static final int[][] AXES={{0,1,0},{1,0,-90},{0,-1,180},{-1,0,90}};
    /** Untabled smoke runs need one honest walk even on a mountainous seed.
     * Probe a small cross at spawn, then prefer a passable road to open grass.
     * No blocks are created, removed or changed by the probe. */
    static View nearSpawn(ServerPlayer p,int ticks,String key){
        var level=p.serverLevel();
        double best=-1;
        int longest=0;
        View chosen=null;
        int target=(int)Math.ceil(.23*ticks)+2;
        for(int[] offset:new int[][]{{0,0},{-5,0},{5,0},{0,-5},{0,5}}){
            double x=p.getBlockX()+.5+offset[0],z=p.getBlockZ()+.5+offset[1];
            var at=ground(level,x,z);
            if(at.wet||!at.clear)continue;
            for(var direction:AXES){
                double y=at.y,bonus=0;
                int steps=0;
                for(int n=1;n<=target;n++){
                    var s=ground(level,x+n*direction[0],z+n*direction[1]);
                    if(!s.clear||s.wet||Math.abs(s.y-y)>1.001)break;
                    steps++;
                    if(s.block.endsWith("path")||s.block.contains("gravel")||s.block.contains("brick")||
                            s.block.contains("cobblestone"))bonus+=.10;
                    bonus-=Math.abs(s.y-y)*.03;
                    y=s.y;
                }
                longest=Math.max(longest,steps);
                double score=steps+bonus;
                if(chosen!=null&&score<=best)continue;
                best=score;
                chosen=new View(key,x,0,z,Height.GROUND,direction[2],6,1500,true,ticks,85);
            }
        }
        check(chosen!=null,"spawn and adjacent columns have no walkable starting point");
        log("PROBE selected="+chosen+" longestClear="+longest+" target="+target);
        return chosen;
    }
    private static Mark unavailable(View v,Surface surface,double y,String reason){
        log("INVALID view="+v.name()+" feet=("+v.x()+", "+y+", "+v.z()+") "+surface+" reason="+reason);
        return null;
    }
    /** Reject an impossible camera before changing time, mode or position.
     * The client records this row as failed and can test the remaining rows. */
    static Mark place(ServerPlayer p,View v){
        var level=p.serverLevel();
        AtlasSmokeFacilities.visit(level,v.name());
        AtlasSmokeSeats.visit(level,v.name());
        AtlasSmokeStreets.visit(level,v.name());
        AtlasSmokeReach.visit(level,v.name());
        AtlasSmokeMarkets.visit(level,v.name());
        AtlasSmokeStops.visit(level,v.name());
        AtlasSmokeSpan.audit(level,v.name());
        AtlasSmokeNets.visit(level,v.name());
        AtlasSmokeWindows.visit(level,v);
        AtlasSmokeLandfall.visit(level,v);
        AtlasSmokeShoals.visit(level,v);
        AtlasSmokeHarbour.visit(level,v.name());
        AtlasSmokeWoods.visit(level,v.name());
        AtlasSmokeRoadNotes.verify(level,v.name());
        var surface=ground(level,v.x(),v.z());
        double y=v.feet(surface.y);
        if(y<level.getMinBuildHeight()||y>level.getMaxBuildHeight()+384)
            return unavailable(v,surface,y,"impossible height");
        boolean free=!level.getBlockCollisions(null,body(v.x(),y,v.z())).iterator().hasNext();
        if(!free)return unavailable(v,surface,y,"camera intersects solid blocks");
        // Absolute coordinates can be on a tower floor below its roof.
        // Test the prescribed feet, since the heightmap reports the roof.
        boolean support=level.getBlockCollisions(null,body(v.x(),y-.04,v.z())).iterator().hasNext();
        boolean wet=level.containsAnyLiquid(body(v.x(),y,v.z()));
        if(v.boat()&&!level.getFluidState(BlockPos.containing(v.x(),y-1,v.z()))
                .is(net.minecraft.tags.FluidTags.WATER))return unavailable(v,surface,y,"launch needs open water");
        boolean flying=v.boat()||v.walk()==0&&(v.airborne()&&!support||surface.wet&&v.height()==Height.GROUND);
        if(!flying&&(wet||!support))return unavailable(v,surface,y,"no dry support");
        level.setDayTime(v.time());
        AtlasSmokeWeather.set(level,v);
        p.setGameMode(flying?GameType.CREATIVE:GameType.ADVENTURE);
        p.getAbilities().flying=flying;
        p.onUpdateAbilities();
        p.setDeltaMovement(Vec3.ZERO);
        p.teleportTo(level,v.x(),y,v.z(),v.yaw(),v.pitch());
        p.resetFallDistance();
        AtlasSmokeLife.visit(p,v);
        AtlasSmokePorts.visit(p,v);
        AtlasSmokePortWorkday.visit(p,v);
        AtlasSmokePierWatch.visit(p,v);
        AtlasSmokeGreen.visit(p,v);
        AtlasSmokeLamps.visit(p,v);
        AtlasSmokeCounters.visit(p,v);
        AtlasSmokeMarketLife.visit(p,v);
        AtlasSmokeFootTraffic.visit(p,v);
        AtlasSmokeRoadBudget.visit(p,v);
        var pos=new Vec3(v.x(),y,v.z());
        log("MARK name="+v.name()+" feet="+pos+" block="+surface.block+" floor="+surface.y+" wet="+surface.wet+
                " sky="+v.time()+" heading="+v.yaw()+" pitch="+v.pitch()+" flying="+flying+
                " viewDistance="+level.getServer().getPlayerList().getViewDistance());
        return new Mark(v,pos,surface,flying);
    }
    static final class Walk {
        final ServerPlayer walker;
        final View view;
        private Vec3 last;
        private final Vec3 first;
        private int ticks,air,inWater,blocked,lowSpeed,idleWorst;
        private double metres,minY,maxY,largest;
        private final int cm;
        private final double health;
        Walk(ServerPlayer p,Mark mark){
            walker=p;view=mark.view;
            first=last=p.position();
            check(first.distanceToSqr(mark.position)<.05&&p.onGround()&&!p.isPassenger()&&!p.getAbilities().flying,
                    "walk origin invalid "+first+" requested "+mark.position);
            cm=p.getStats().getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM));
            minY=maxY=first.y;health=p.getHealth();
        }
        void step(){
            ticks++;
            var p=walker;
            var at=p.position();
            var d=at.subtract(last);
            last=at;
            double span=d.horizontalDistance();
            metres+=span;
            if(span<.012)lowSpeed++;
            else{idleWorst=Math.max(idleWorst,lowSpeed);lowSpeed=0;}
            largest=Math.max(largest,span);
            minY=Math.min(minY,at.y);maxY=Math.max(maxY,at.y);
            if(!p.onGround())air++;
            if(p.isInWaterOrBubble())inWater++;
            if(p.level().getBlockCollisions(p,p.getBoundingBox().deflate(.015)).iterator().hasNext())blocked++;
            if(ticks%40==1)log("STEP name="+view.name()+" tick="+ticks+" xyz="+at+
                    " under="+BuiltInRegistries.BLOCK.getKey(p.getBlockStateOn().getBlock())+
                    " grounded="+p.onGround()+" metres="+metres+" collisions="+blocked);
        }
        boolean finish(){
            var p=walker;
            var d=p.position().subtract(first);
            double yaw=Math.toRadians(view.yaw());
            double forward=d.z*Math.cos(yaw)-d.x*Math.sin(yaw);
            int walked=p.getStats().getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM))-cm;
            int stalled=Math.max(idleWorst,Math.max(0,lowSpeed-15));
            boolean clean=forward>=view.walk()*.13&&walked>0&&stalled<32&&blocked==0&&inWater==0&&
                    p.isAlive()&&p.getHealth()>=health&&!p.getAbilities().flying&&!p.isPassenger();
            log("WALK name="+view.name()+" pass="+clean+" W="+view.walk()+" serverTicks="+ticks+
                    " distance="+metres+" forward="+forward+" walkCm="+walked+" y="+minY+".."+maxY+
                    " maxStep="+largest+" air="+air+" blocked="+blocked+" wet="+inWater+" stalled="+stalled+
                    " end="+p.position()+" hp="+p.getHealth());
            return clean;
        }
    }
}
