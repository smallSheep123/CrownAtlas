package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.*;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;

import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** Route survey for #103. The command line checks the road plan. The optional
 * server-thread probe reads the first available block shapes, never moves
 * a player and does not request chunks. A partial survey is not a pass. */
public final class CoachRoadCheck {
    private CoachRoadCheck(){}
    private static final double EPS=1e-7;
    private record Column(int x,int z){}
    private record Stop(String name,int x,int z){}
    private record Mark(double metres,double x,double z){}
    private record Section(String name,List<Point> nodes,double expected){}
    private record Body(String name,double radius,double height){}
    private static final Body FOOT=new Body("foot",.3,1.8);
    private static final Body BOX=new Body("box",1,3);
    private static final Body PAD=new Body("pad",.5,3);
    // Block indices, not entity coordinates. Each patch is three by five.
    private static final List<Stop> STOPS=List.of(
        new Stop("green_e",2,-101),new Stop("green_w",-2,-104),
        new Stop("birch_s_w",-90,-665),new Stop("birch_s_e",-86,-658),
        new Stop("birch_n_w",-90,-870),new Stop("birch_n_e",-86,-873),
        new Stop("red_e",-69,-1350),new Stop("red_w",-73,-1341));

    private static void check(boolean ok,String note){
        if(!ok)throw new AssertionError(note);
    }
    private static void log(String format,Object... args){
        System.out.printf(Locale.ROOT,format+"%n",args);
    }

    // Follow the external polylines from the actual gates. A city gate() is
    // the old survey transition, not the wall. Keep the final approach.
    private static List<Point> trunk(int id){
        var graph=Atlas.graph;
        var here=graph.towns.get(id).gate(N);
        var next=graph.towns.get(id+1);
        var end=next.gate(S);
        var path=new ArrayList<Point>();
        path.add(here);
        for(var leg:graph.legs){
            if(leg.type()!=KING||!leg.a().equals(here))continue;
            here=leg.b();
            path.add(here);
            if(here.equals(end)){
                if(next.kind()==4){
                    check(graph.gateOpen(next,S),"closed south gate");
                    check(end.dist(next.entrance(S))==next.approach(S),"south approach");
                    path.add(next.entrance(S));
                }
                return List.copyOf(path);
            }
        }
        throw new AssertionError("missing KING connection to "+next.name());
    }
    private static List<Section> sections(){
        var inn=Atlas.graph.towns.get(1);
        return List.of(new Section("KING1",trunk(0),638.125932),
                new Section("INN",List.of(inn.gate(S),inn.gate(N)),208),
                new Section("KING2",trunk(1),612.071824));
    }
    private static List<Mark> marks(Section s,double step){
        var samples=new ArrayList<Mark>();
        double before=0;
        for(int i=1;i<s.nodes.size();i++){
            var a=s.nodes.get(i-1);var b=s.nodes.get(i);
            double len=a.dist(b);
            check(Double.isFinite(len)&&len>0,"degenerate leg "+s.name);
            int n=(int)ceil(len/step);
            for(int j=i==1?0:1;j<=n;j++){
                var p=a.at(b,(double)j/n);
                samples.add(new Mark(before+len*j/n,p.x()+.5,p.z()+.5));
            }
            before+=len;
        }
        check(abs(before-s.expected)<1e-5,"changed route "+s.name+" length "+before);
        return samples;
    }
    private static double planned(Atlas.Cell c){return c.y()+1+(c.step()?.5:0);}
    private static Column centre(Mark m){return new Column((int)floor(m.x),(int)floor(m.z));}
    private static int lo(double x,double r){return (int)floor(x-r+EPS);}
    private static int hi(double x,double r){return (int)floor(x+r-EPS);}
    private static void patch(Stop stop,java.util.function.Consumer<Column> f){
        for(int x=stop.x-1;x<=stop.x+1;x++)for(int z=stop.z-2;z<=stop.z+2;z++)
            f.accept(new Column(x,z));
    }
    private static void plan(Section s){
        var cache=new HashMap<Column,Atlas.Cell>();
        double last=Double.NaN,peak=0,side=0,lowest=512,highest=-64,offset=0;
        int seams=0,bridges=0,wet=0,outside=0;
        Column previous=null;
        var samples=marks(s,.125);
        for(var m:samples){
            var col=centre(m);
            var c=cache.computeIfAbsent(col,p->Atlas.at(p.x,p.z));
            if(previous!=null&&((col.x>>4)!=(previous.x>>4)||(col.z>>4)!=(previous.z>>4)))seams++;
            previous=col;
            double y=planned(c);
            if(Double.isFinite(last))peak=max(peak,abs(last-y));
            last=y;
            lowest=min(y,lowest);highest=max(y,highest);
            for(int x=lo(m.x,BOX.radius);x<=hi(m.x,BOX.radius);x++)
                for(int z=lo(m.z,BOX.radius);z<=hi(m.z,BOX.radius);z++){
                    var v=cache.computeIfAbsent(new Column(x,z),p->Atlas.at(p.x,p.z));
                    side=max(side,abs(planned(v)-y));
                }
        }
        for(var c:cache.values()){
            if(c.water())wet++;
            if(c.span())bridges++;
            if(!c.road()||c.route()!=KING)outside++;
            offset=max(offset,c.dist());
        }
        log("COACH_PLAN %s metres=%.6f nodes=%d samples=%d seams=%d columns=%d planMin=%.2f planMax=%.2f step=%.2f cross=%.2f roadOffset=%.3f span=%d wet=%d outside=%d",
                s.name,s.expected,s.nodes.size(),samples.size(),seams,cache.size(),lowest,highest,peak,side,offset,bridges,wet,outside);
        check(outside==0&&bridges==0&&wet==0&&peak<=.5&&side<=.5&&seams>0,"road field "+s.name);
    }
    public static void main(String[] args){
        if(Arrays.equals(args,new String[]{"--path"})){
            log("section\tmetres\tx\tz\tplanY");
            for(var s:sections())for(var m:marks(s,3)){
                Column c=centre(m);
                log("%s\t%.6f\t%.6f\t%.6f\t%.3f",s.name,m.metres,m.x,m.z,planned(Atlas.at(c.x,c.z)));
            }
            return;
        }
        if(args.length!=0)throw new IllegalArgumentException("usage: CoachRoadCheck [--path]");
        examples();
        for(var s:sections())plan(s);
        for(var t:STOPS){
            double h=planned(Atlas.at(t.x,t.z));
            patch(t,p->{
                var c=Atlas.at(p.x,p.z);
                check(c.road()&&c.route()==KING&&!c.water()&&!c.span()&&!c.spur()&&!c.reserved()&&planned(c)==h,
                        "stop plan "+t+" at "+p);
            });
            log("COACH_CANDIDATE %s centre=(%.1f,%.1f) planY=%.2f",t.name,t.x+.5,t.z+.5,h);
        }
        log("COACH_PLAN_OK stops=%d liveShapes=not_checked",STOPS.size());
    }

    // World-space boxes. The footprint rests on the highest overlapping
    // support within the road's half-block band. Merely touching a face
    // is legal. Do not treat a wall, branch or lintel as walkable ground.
    private record Box(double x0,double y0,double z0,double x1,double y1,double z1,
                       String name,boolean leaves){
        boolean touches(Mark m,double r){
            return x0<m.x+r-EPS&&x1>m.x-r+EPS&&z0<m.z+r-EPS&&z1>m.z-r+EPS;
        }
    }
    private record Stack(double plan,List<Box> boxes){}
    private record Reading(double floor,double headroom,String obstacle,boolean canopy){}
    private static Reading read(Map<Column,Stack> columns,Mark m,Body body){
        Stack middle=columns.get(centre(m));
        if(middle==null)return null;
        double r=body.radius,ground=Double.NEGATIVE_INFINITY;
        double ceiling=Double.POSITIVE_INFINITY;
        Box roof=null;
        boolean supported=false,canopy=false;
        for(int x=lo(m.x,r);x<=hi(m.x,r);x++)for(int z=lo(m.z,r);z<=hi(m.z,r);z++){
            var stack=columns.get(new Column(x,z));
            if(stack==null)return null;
            for(var b:stack.boxes)if(b.touches(m,r)){
                if(b.y1<=middle.plan+.5+EPS){
                    ground=max(ground,b.y1);
                    if(b.y1>=middle.plan-.5-EPS&&b.touches(m,2*EPS))supported=true;
                }else{
                    if(b.leaves)canopy=true;
                    if(b.y0<ceiling){ceiling=b.y0;roof=b;}
                }
            }
        }
        if(!supported)return new Reading(Double.NaN,0,"no_centre_support",canopy);
        double room=ceiling-ground;
        return new Reading(ground,room,room<body.height-EPS?roof.name:null,canopy);
    }
    private static void examples(){
        // Centred in a negative chunk, next to an unloaded neighbour.
        var data=new HashMap<Column,Stack>();
        var m=new Mark(0,-16.5,-.5);
        var floor=new Box(-17,79,-1,-16,80,0,"ground",false);
        var roof=new Box(-17,83,-1,-16,84,0,"roof",false);
        data.put(new Column(-17,-1),new Stack(80,List.of(floor,roof)));
        check(read(data,m,BOX)==null,"unloaded edge");
        check(read(data,m,PAD).obstacle==null,"touching ceiling or side");
        var branch=new Box(-17,82.99,-1,-16,84,0,"branch",true);
        data.put(centre(m),new Stack(80,List.of(floor,branch)));
        var hit=read(data,m,PAD);
        check("branch".equals(hit.obstacle)&&hit.canopy,"low canopy");
        check(read(data,m,FOOT).obstacle==null,"pedestrian clearance");
        var pillar=new Box(-16.12,80,-1,-16,84,0,"pillar",false);
        data.put(centre(m),new Stack(80,List.of(floor,pillar)));
        check(read(data,m,FOOT).obstacle==null&&"pillar".equals(read(data,m,PAD).obstacle),"narrow passage");
        data.put(centre(m),new Stack(80,List.of(roof)));
        check("no_centre_support".equals(read(data,m,FOOT).obstacle),"gap");
    }

    private static final class Detector {
        final Section section;
        final List<Mark> points;
        Detector(Section section){
            this.section=section;points=marks(section,.125);
        }
        boolean report(Map<Column,Stack> columns,Body body){
            int missing=0,hits=0,leaves=0;
            double last=Double.NaN,peak=0,room=Double.POSITIVE_INFINITY;
            for(var m:points){
                var r=read(columns,m,body);
                if(r==null){
                    if(missing++==0)log("COACH_MISSING %s %s first=%.3f x=%.3f z=%.3f",
                            section.name,body.name,m.metres,m.x,m.z);
                    last=Double.NaN;
                    continue;
                }
                double step=Double.isFinite(last)&&Double.isFinite(r.floor)?abs(r.floor-last):0;
                last=r.floor;
                peak=max(peak,step);room=min(room,r.headroom);
                if(r.canopy)leaves++;
                if(r.obstacle!=null||step>.5+EPS){
                    if(hits++<4)log("COACH_HIT %s %s at=%.3f xyz=(%.3f,%.3f,%.3f) step=%.3f cause=%s",
                            section.name,body.name,m.metres,m.x,r.floor,m.z,step,r.obstacle==null?"step":r.obstacle);
                }
            }
            log("COACH_SURVEY %s %s samples=%d missing=%d hits=%d step=%.3f headroom=%.3f leafSamples=%d",
                    section.name,body.name,points.size(),missing,hits,peak,room,leaves);
            return missing==0&&hits==0;
        }
    }
    private static boolean stop(Map<Column,Stack> columns,Stop t){
        double low=512,high=-64,minRoom=Double.POSITIVE_INFINITY;
        int missing=0,hits=0;
        for(int x=t.x-1;x<=t.x+1;x++)for(int z=t.z-2;z<=t.z+2;z++){
            var r=read(columns,new Mark(0,x+.5,z+.5),PAD);
            if(r==null){missing++;continue;}
            if(r.obstacle!=null)hits++;
            low=min(low,r.floor);high=max(high,r.floor);minRoom=min(minRoom,r.headroom);
        }
        boolean clear=missing==0&&hits==0&&high-low<=.5+EPS;
        log("COACH_STOP %s centre=(%.1f,%.1f) floor=%.3f..%.3f headroom=%.3f missing=%d hits=%d clear=%b",
                t.name,t.x+.5,t.z+.5,missing==15?Double.NaN:low,missing==15?Double.NaN:high,minRoom,missing,hits,clear);
        return clear;
    }

    // Shapes can query neighbours. As in PassageClearance, even a neighbour
    // read uses getChunkNow, and an incomplete column will be retried.
    private static final class Loaded implements BlockGetter {
        final ServerLevel level;
        final LevelChunk chunk;
        boolean missing;
        Loaded(ServerLevel level,LevelChunk chunk){this.level=level;this.chunk=chunk;}
        @Override public int getHeight(){return level.getHeight();}
        @Override public int getMinBuildHeight(){return level.getMinBuildHeight();}
        private LevelChunk loaded(BlockPos p){
            int x=p.getX()>>4,z=p.getZ()>>4;
            if(chunk.getPos().x==x&&chunk.getPos().z==z)return chunk;
            var found=level.getChunkSource().getChunkNow(x,z);
            if(found==null)missing=true;
            return found;
        }
        @Override public BlockState getBlockState(BlockPos pos){
            var c=loaded(pos);
            return c==null?Blocks.AIR.defaultBlockState():c.getBlockState(pos);
        }
        @Override public FluidState getFluidState(BlockPos pos){return getBlockState(pos).getFluidState();}
        @Override public BlockEntity getBlockEntity(BlockPos pos){
            var c=loaded(pos);
            return c==null?null:c.getBlockEntity(pos,LevelChunk.EntityCreationType.CHECK);
        }
        Stack capture(Column col){
            missing=false;
            int x=col.x,z=col.z;
            var cell=Atlas.at(x,z);
            var boxes=new ArrayList<Box>();
            for(int y=cell.y()-1;y<=cell.y()+9;y++){
                var pos=new BlockPos(x,y,z);
                var state=chunk.getBlockState(pos);
                if(state.isAir())continue;
                var shape=state.getCollisionShape(this,pos);
                if(missing)return null;
                if(shape.isEmpty())continue;
                String name=state.getBlock().getDescriptionId()+"@"+x+","+y+","+z;
                boolean leaves=state.getBlock() instanceof LeavesBlock;
                for(var b:shape.toAabbs())
                    boxes.add(new Box(b.minX+x,b.minY+y,b.minZ+z,b.maxX+x,b.maxY+y,b.maxZ+z,name,leaves));
            }
            return new Stack(planned(cell),boxes);
        }
    }

    private record Chunk(int x,int z){}
    private static final class Run {
        final WeakReference<ServerLevel> owner;
        final List<Detector> paths=sections().stream().map(Detector::new).toList();
        final Map<Chunk,Set<Column>> pending=new LinkedHashMap<>();
        final Map<Column,Stack> shapes=new HashMap<>();
        long prepNs,totalNs,peakNs;
        int calls;
        Run(ServerLevel level){
            owner=new WeakReference<>(level);
            int left=0,right=0,near=0,far=0;
            for(var path:paths)for(var m:path.points){
                int l=lo(m.x,BOX.radius),r=hi(m.x,BOX.radius),n=lo(m.z,BOX.radius),f=hi(m.z,BOX.radius);
                if(l==left&&r==right&&n==near&&f==far)continue;
                for(int x=l;x<=r;x++)for(int z=n;z<=f;z++)need(new Column(x,z));
                left=l;right=r;near=n;far=f;
            }
            STOPS.forEach(t->patch(t,this::need));
        }
        private void need(Column p){
            pending.computeIfAbsent(new Chunk(p.x>>4,p.z>>4),k->new LinkedHashSet<>()).add(p);
        }
        void collect(ServerLevel world){
            long start=System.nanoTime();
            int budget=96;
            for(var it=pending.entrySet().iterator();it.hasNext();){
                var entry=it.next();
                var k=entry.getKey();
                var c=world.getChunkSource().getChunkNow(k.x,k.z);
                if(c==null)continue;
                var view=new Loaded(world,c);
                var cells=entry.getValue().iterator();
                while(cells.hasNext()){
                    var col=cells.next();
                    var result=view.capture(col);
                    if(result!=null){shapes.put(col,result);cells.remove();}
                    if(--budget==0||budget%8==0&&System.nanoTime()-start>=2_000_000L)break;
                }
                if(entry.getValue().isEmpty())it.remove();
                if(budget==0||System.nanoTime()-start>=2_000_000L)break;
            }
        }
        void report(){
            log("COACH_COST calls=%d prepMs=%.3f avgReadMs=%.3f peakReadMs=%.3f",calls,
                    prepNs/1e6,totalNs/1e6/max(calls,1),peakNs/1e6);
            boolean clear=true;
            for(var path:paths)for(var body:List.of(FOOT,BOX))clear&=path.report(shapes,body);
            int stops=0;
            for(var t:STOPS)if(stop(shapes,t))stops++;
            log("COACH_COMPLETE columns=%d pendingChunks=%d routeClear=%b candidatePads=%d/%d",
                    shapes.size(),pending.size(),clear,stops,STOPS.size());
        }
    }
    private static Run active;
    /** Call on the server thread every 20 ticks in one isolated test world. */
    public static void observe(ServerLevel level){
        if(!Boolean.getBoolean("atlas.smoke")||level.dimension()!=Level.OVERWORLD||
                !(level.getChunkSource().getGenerator() instanceof MapGenerator))return;
        check(level.getServer().isSameThread(),"observer requires the server thread");
        if(active!=null&&active.owner.get()!=level)finish();
        if(active==null){
            long begin=System.nanoTime();
            active=new Run(level);
            active.prepNs=System.nanoTime()-begin;
        }
        if(active.pending.isEmpty())return;
        long start=System.nanoTime();
        active.collect(level);
        long elapsed=System.nanoTime()-start;
        active.peakNs=max(active.peakNs,elapsed);
        active.totalNs+=elapsed;
        active.calls++;
    }
    /** Report and forget even an incomplete run. Never combine two saves. */
    public static void finish(){
        if(active==null){log("COACH_MISSING no observations");return;}
        var ended=active;
        active=null;
        ended.report();
    }
}
