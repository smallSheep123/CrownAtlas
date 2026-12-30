package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import static cn.crownatlas.StreetLifeRoutes.*;
import static java.lang.Math.*;

/** The night round follows the actual top of the T pier, never a ship,
 * barrel, ladder or boarding ramp. The first stop is under a crane roof.
 * Local +v is seaward. At a working stop (du,dv) points to the lantern. */
final class PierWatch {
    private PierWatch(){}
    static int port(String id){
        if(id.length()!=10||!id.startsWith("pierlamp/"))return 0;
        int n=id.charAt(9)-'0';
        return n>=4&&n<=8?n:0;
    }
    static boolean duty(long time,boolean wet){
        long t=floorMod(time,24000);
        return t>=(wet?11200:11900)&&t<23000;
    }
    static double pace(boolean wet){return wet?.87:.69;}
    static int pause(int node,boolean wet){
        return node==0?(wet?164:51):(wet?89:108);
    }
    private static float ease(float n){
        float f=max(0,min(1,n));
        return f*f*(3-2*f);
    }
    static float lift(float t){return ease((t-6)/17)*ease((52-t)/16);}
    static float bend(float t){return ease((t-47)/15)*ease((84-t)/13);}

    record Point(int u,int v,int du,int dv,int parent){
        boolean inspect(){return du!=0||dv!=0;}
    }
    private static Point pass(int u,int v){return new Point(u,v,0,0,-1);}
    private static Point light(int u,int v,int du,int dv){return new Point(u,v,du,dv,-1);}
    record Round(int port,Point... path){
        String id(){return "pierlamp/"+port;}
        int next(int current){
            for(int i=current+1;i<path.length;i++)if(path[i].inspect())return i;
            return 0;
        }
        BlockPos lamp(int stop){
            var h=HarbourPlan.ALL[port];
            var p=path[stop];
            int u=p.u+p.du,v=p.v+p.dv;
            return new BlockPos(h.x(u,v),69,h.z(u,v));
        }
        boolean lit(ServerLevel level,int stop){
            if(stop<=0||!path[stop].inspect())return false;
            var p=lamp(stop);
            var section=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
            return section!=null&&section.getBlockState(p).is(Blocks.LANTERN);
        }
        Route route(){
            var h=HarbourPlan.ALL[port];
            var stops=new Stop[path.length];
            for(int i=0;i<path.length;i++){
                var p=path[i];
                int u=i==0?(port==7?1:-1):p.du,v=i==0||p.inspect()?p.dv:1;
                int parent=p.parent<0?max(0,i-1):p.parent;
                float yaw=(float)toDegrees(atan2(-u*h.ux-v*h.vx,u*h.uz+v*h.vz));
                stops[i]=new Stop(h.x(p.u,p.v),66,h.z(p.u,p.v),parent,yaw);
            }
            return new Route(id(),Wayfarer.Role.TRAVELLER,stops,0,path.length-1);
        }
    }
    // Keep the berth queue at -27 clear; the ship's opening starts at -23.
    // The amber round has a fork. Return through the gap, not over water.
    static final Round[] ROUNDS={
        new Round(4,pass(-24,178),pass(-28,178),pass(-28,171),
                light(-18,171,0,1),pass(-11,169),light(0,171,0,1)),
        new Round(5,pass(-24,178),pass(-28,178),pass(-28,167),
                light(-18,167,0,-1),pass(-8,168),pass(-3,166),light(-3,158,-1,0)),
        new Round(6,pass(-24,178),pass(-28,178),pass(-28,187),
                light(-29,192,-1,0),pass(-28,198),pass(-28,204),light(-29,204,-1,0),
                new Point(-27,210,0,0,5),pass(-27,214),light(-25,216,1,0)),
        new Round(7,pass(26,191),pass(30,191),light(31,186,1,0),
                pass(30,182),pass(30,175),light(27,174,-1,0),
                pass(27,171),light(18,171,0,1)),
        new Round(8,pass(-24,178),pass(-28,178),pass(-28,167),
                light(-18,167,0,-1),new Point(-28,188,0,0,1),light(-29,192,-1,0),
                pass(-27,200),pass(-27,210),pass(-27,214),light(-29,216,-1,0))
    };
    static Round round(String id){
        int port=port(id);
        return port==0?null:ROUNDS[port-4];
    }
}
