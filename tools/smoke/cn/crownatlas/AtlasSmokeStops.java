package cn.crownatlas;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import static cn.crownatlas.AtlasSmoke.log;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.*;

/** Walk real generated geometry, including multiple floors on one X/Z.
 * A goal uses local coordinates of the supporting block. A node instead
 * stores local X/Z and the exact world-space sole height of the player. */
final class AtlasSmokeStops {
    private record Goal(int x,int y,int z){}
    private record Node(int x,double y,int z){}
    private static final double R=.299,HEIGHT=1.798,STEP=.601;
    private static final int RANGE=18;
    private final ServerLevel level;
    private final Place site;
    private final int base,c,s;
    private final Set<Node> seen=new HashSet<>();
    private final ArrayDeque<Node> queue=new ArrayDeque<>();
    private int samples;

    static void visit(ServerLevel level,String name){
        if(name.equals("fall_426")){
            var site=Atlas.graph.places.get(426);
            int pillars=0,voids=0,joints=0,spans=0,posts=0;
            for(int x=site.footX()-28;x<=site.footX()+28;x++)
                for(int z=site.footZ()-7;z<=site.footZ()+7;z++){
                    var c=Atlas.at(x,z);
                    if(!c.road()||!c.span()||c.y()-c.bed()<51||Outflow.distance(x,z)<=Outflow.FAIRWAY+2)continue;
                    int gaps=0,rock=0;
                    boolean connected=true;
                    for(int y=c.bed()+1;y<c.y()-1;y++){
                        var b=level.getBlockState(new BlockPos(x,y,z));
                        if(b.is(Blocks.SPRUCE_LOG))posts++;
                        if(b.isAir()||b.is(Blocks.WATER)){
                            gaps++;
                            connected=false;
                        }else rock++;
                    }
                    if(connected)pillars++;
                    if(gaps>6)voids++;
                    if(!connected&&rock>=6)joints++;
                    spans++;
                }
            boolean ok=pillars>0&&voids>0&&joints>0&&posts==0;
            log("VIADUCT columns="+spans+" pillars="+pillars+" openings="+voids+" ties="+joints+" posts="+posts+" pass="+ok);
            if(!ok)throw new IllegalStateException("Broken arch or freestanding piles");
        }
        if(name.startsWith("trestle_")){
            if(Gully.loadedProfiles()!=206)throw new IllegalStateException("Incomplete bank survey "+Gully.loadedProfiles());
            log("BANKS loaded="+Gully.loadedProfiles());
            int i=Integer.parseInt(name.substring(8));
            var site=Atlas.graph.places.get(i);
            var post=SpurSurvey.of(site);
            if(post.mark()!=SpurSurvey.Mark.PIER)throw new IllegalStateException("Missing lamp at "+i);
            var p=new BlockPos(post.x(),post.top(),post.z());
            int d=site.turn();
            for(int dir:new int[]{1,-1}){
                var light=p.offset(dir*DX[d],4,dir*DZ[d]);
                if(!level.getBlockState(light).is(Blocks.LANTERN)||!level.getBlockState(light.above()).is(Blocks.STRIPPED_SPRUCE_WOOD))
                    throw new IllegalStateException("Bad lamp "+light);
            }
            int timber=0;
            for(int k=0;k<4;k++){
                int x=p.getX()+DX[k],z=p.getZ()+DZ[k];
                var c=Atlas.at(x,z);
                if(!c.road()&&c.spur()&&c.span()){
                    var surface=new BlockPos(x,c.y(),z);
                    if(!level.getBlockState(surface).is(Blocks.SPRUCE_PLANKS)||level.getBlockState(surface.below()).isAir())
                        throw new IllegalStateException("Missing timber span "+surface);
                    timber++;
                }
            }
            if(timber==0)throw new IllegalStateException("Lamp away from trestle "+i);
            log("TRESTLE index="+i+" lamps=2 beams="+timber+" pass=true");
            return;
        }
        if(name.startsWith("audit_")){
            // A short group per client mark. This gives the server time
            // between groups to release transient chunk tickets. The player
            // remains at the inn in this separate diagnostic world.
            int group=Integer.parseInt(name.substring(6));
            // Spread all 1,326 branch points over this run. Check the
            // actual final lantern and the block tying it into the deck.
            for(int i=group;i<Atlas.graph.places.size();i+=127){
                var site=Atlas.graph.places.get(i);
                var s=SpurSurvey.of(site);
                if(s.mark()!=SpurSurvey.Mark.BRACKET)continue;
                var post=new BlockPos(s.x(),s.top(),s.z());
                boolean linked=false;
                for(int j=0;j<4;j++){
                    var onDeck=Atlas.at(s.x()+DX[j],s.z()+DZ[j]);
                    if(!onDeck.road()&&onDeck.spur()&&abs(onDeck.y()-s.top())<=1){
                        var floor=new BlockPos(s.x()+DX[j],onDeck.y(),s.z()+DZ[j]);
                        linked|=!level.getBlockState(floor).getCollisionShape(level,floor).isEmpty();
                    }
                }
                boolean intact=level.getBlockState(post).is(Blocks.STRIPPED_SPRUCE_WOOD)
                        &&level.getBlockState(post.above()).is(Blocks.DARK_OAK_FENCE)
                        &&level.getBlockState(post.above(3)).is(Blocks.LANTERN);
                log("BRACKET index="+i+" pass="+(intact&&linked)+" linked="+linked+" intact="+intact);
                if(!intact||!linked)throw new IllegalStateException("Broken lamp at "+post);
            }
            int order=0;
            for(int k=0;k<Atlas.graph.places.size();k++){
                var site=Atlas.graph.places.get(k);
                if(WaysidePlan.kind(site)==WaysidePlan.Kind.ORIGINAL)continue;
                if(order++/6==group)visit(level,"stop_"+k);
            }
            return;
        }
        if(!name.startsWith("stop_"))return;
        int index=Integer.parseInt(name.substring(5));
        Place site=Atlas.graph.places.get(index);
        var kind=WaysidePlan.kind(site);
        List<Goal> goals=switch(kind){
            case TOLL -> List.of(new Goal(0,0,-5));
            case CAMP -> List.of(new Goal(0,0,-6));
            case RUINS -> List.of(new Goal(0,0,-7));
            case POST -> List.of(new Goal(0,6,-8));
            case CHAPEL -> List.of(new Goal(0,1,-6));
            case SAWMILL -> List.of(new Goal(0,0,-5));
            case ARCADE -> List.of(new Goal(-14,8,2),new Goal(13,16,-4));
            case ABBEY -> List.of(new Goal(0,0,-7),new Goal(9,-8,-10));
            case FORT -> List.of(new Goal(9,5,-2),new Goal(-10,0,5),new Goal(-7,16,-9));
            case CRYPT -> List.of(new Goal(0,-14,-10));
            case WELL -> List.of(new Goal(0,-22,-10),new Goal(-12,-22,-10));
            case FLOOD -> List.of(new Goal(0,-12,-10),new Goal(-12,0,-6));
            case CAIRN -> List.of(new Goal(0,-20,-10),new Goal(11,-12,9));
            default -> List.of();
        };
        String key="index="+index+" kind="+kind.name();
        if(goals.isEmpty()){
            log("STOP_SKIP "+key+" reason=no_targets");
            return;
        }
        new AtlasSmokeStops(level,site).run(key,goals);
    }

    private AtlasSmokeStops(ServerLevel level,Place site){
        this.level=level;this.site=site;
        c=DX[site.turn()];s=DZ[site.turn()];
        base=Atlas.at(site.x(),site.z()).y();
        // The collision iterator silently skips unloaded columns.
        for(int i=(site.x()-RANGE-1)>>4;i<=(site.x()+RANGE+1)>>4;i++)
            for(int j=(site.z()-RANGE-1)>>4;j<=(site.z()+RANGE+1)>>4;j++)
                if(!level.hasChunk(i,j))level.getChunk(i,j);
    }
    private int wx(int x,int z){return site.x()+x*c-z*s;}
    private int wz(int x,int z){return site.z()+z*c+x*s;}

    private void run(String key,List<Goal> goals){
        int x=wx(0,14),z=wz(0,14);
        int grade=Atlas.at(x,z).y();
        // Allow the designed approach to cut or raise the original slope.
        double start=surface(x+.5,grade+1,z+.5,2.01);
        if(Double.isFinite(start)&&clear(x+.5,z+.5,x+.5,z+.5,start,start))
            add(new Node(0,start,14));
        while(!queue.isEmpty()){
            Node a=queue.remove();
            for(int d=0;d<4;d++)walk(a,a.x+DX[d],a.z+DZ[d]);
            climb(a);
        }
        int reached=0;
        for(Goal g:goals){
            Node closest=null;
            double best=Double.POSITIVE_INFINITY;
            for(Node n:seen){
                double score=abs(g.x-n.x)+abs(g.z-n.z)+abs(base+g.y+1-n.y);
                if(score<best){best=score;closest=n;}
            }
            // Carpets are thin, but a stair or slab at a wrong destination
            // is a genuine elevation error.
            if(best<.13){reached++;continue;}
            String near=closest==null?"entry="+describe(0,grade+1,14):
                "nearest="+describe(closest.x,closest.y,closest.z);
            log("STOP_BLOCKED "+key+" goal="+describe(g.x,base+g.y+1,g.z)+" "+near);
        }
        log("STOP "+key+" visited="+seen.size()+" samples="+samples+" targets="+reached+"/"+goals.size()+
                " pass="+(reached==goals.size()));
    }
    private String describe(int x,double y,int z){
        BlockPos at=BlockPos.containing(wx(x,z),y,wz(x,z));
        return "local("+x+","+(y-base-1)+","+z+") world("+at.getX()+","+y+","+at.getZ()+") "+
            level.getBlockState(at.below())+"/"+level.getBlockState(at)+"/"+level.getBlockState(at.above());
    }
    private void add(Node n){
        if(seen.add(n))queue.add(n);
    }
    private double surface(double x,double y,double z,double step){
        samples++;
        AABB feet=new AABB(x-R,y-step,z-R,x+R,y+step,z+R);
        double top=Double.NEGATIVE_INFINITY;
        for(var collision:level.getBlockCollisions(null,feet))
            for(var part:collision.toAabbs())
                if(part.intersects(feet)&&part.maxY<=y+step)top=max(top,part.maxY);
        return top;
    }
    private boolean clear(double x,double z,double tx,double tz,double y,double ty){
        // Sweep the horizontal segment at the higher of the two surfaces.
        // This rejects an edge through a fence, a solid riser or a low lintel.
        double high=max(y,ty);
        AABB body=new AABB(min(x,tx)-R,high+.001,min(z,tz)-R,max(x,tx)+R,high+HEIGHT,max(z,tz)+R);
        return !level.getBlockCollisions(null,body).iterator().hasNext()&&!level.containsAnyLiquid(body);
    }
    private void walk(Node a,int x,int z){
        if(abs(x)>RANGE||abs(z)>RANGE||seen.contains(new Node(x,a.y,z)))return;
        double ax=wx(a.x,a.z)+.5,az=wz(a.x,a.z)+.5,bx=wx(x,z)+.5,bz=wz(x,z)+.5;
        // The block boundary is the first tread and the centre is the
        // second. A backwards stair exposes a full vertical face at entry.
        double mx=(ax+bx)*.5,mz=(az+bz)*.5;
        double mid=surface(mx,a.y,mz,STEP);
        if(!Double.isFinite(mid)||!clear(ax,az,mx,mz,a.y,mid))return;
        double end=surface(bx,mid,bz,STEP);
        if(Double.isFinite(end)&&clear(mx,mz,bx,bz,mid,end))add(new Node(x,end,z));
    }
    private void climb(Node a){
        int x=wx(a.x,a.z),z=wz(a.x,a.z);
        BlockPos pos=BlockPos.containing(x,a.y,z);
        var block=level.getBlockState(pos);
        if(!block.is(Blocks.LADDER)||!block.canSurvive(level,pos))return;
        if(clear(x+.5,z+.5,x+.5,z+.5,a.y,a.y+1))add(new Node(a.x,a.y+1,a.z));
    }
}
