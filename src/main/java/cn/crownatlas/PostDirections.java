package cn.crownatlas;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** A local, temporary bearing to a public destination. No chart
 * samples, world access, entity IDs, saved markers or transport orders. */
final class PostDirections {
    enum Place {
        STABLE(3,79,-115),POST(133,84,-3),SMITH(-109,114,-783),ALLEY(739,70,96),HOME(-13,83,47),
        GRAIN(4,83,45),INN(-23,82,17),SEED,PAD,REEDINN(818,69,29);
        private final BlockPos pos;
        private final String key;
        Place(){pos=null;key=name().toLowerCase(Locale.ROOT);}
        Place(int x,int y,int z){
            pos=new BlockPos(x,y,z);
            key=name().toLowerCase(Locale.ROOT);
        }
        String key(){return key;}
        // No lookup or loading of a remote NPC. Use the generated public
        // work post even when the merchant has gone home for the night.
        private static final class Counters {
            static final BlockPos SEED=at(MarchDelivery.Kind.SEED),PAD=at(MarchDelivery.Kind.PAD);
            static BlockPos at(MarchDelivery.Kind kind){
                var seller=CounterFolk.member(kind.stall);
                var stop=CounterRoute.at(seller).stops()[seller.counter()];
                return new BlockPos(stop.x(),stop.y(),stop.z());
            }
        }
        BlockPos pos(){return this==SEED?Counters.SEED:this==PAD?Counters.PAD:pos;}
        double square(Vec3 feet){
            var p=pos();
            return feet.distanceToSqr(p.getX()+.5,p.getY(),p.getZ()+.5);
        }
        int metres(Vec3 feet){return (int)Math.round(Math.sqrt(square(feet)));}
    }
    enum Reply { IGNORE,POINT,CANCEL,ARRIVE }
    private static final int LIMIT=1200,NEAR=6;
    private Place current;
    Place current(){return current;}
    void clear(){current=null;}
    Reply choose(Place next,Vec3 feet){
        if(next==null||feet==null)return Reply.IGNORE;
        if(next==current){clear();return Reply.CANCEL;}
        var d=next.square(feet);
        if(!(d<=LIMIT*LIMIT))return Reply.IGNORE;
        if(d<=NEAR*NEAR){clear();return Reply.ARRIVE;}
        current=next;
        return Reply.POINT;
    }
    /** Return a destination only once, on physical arrival. A ride, death
     * or out-of-range trip silently releases the direction instead. */
    Place tick(Vec3 feet,boolean interrupted){
        if(current==null)return null;
        if(interrupted||feet==null){clear();return null;}
        var d=current.square(feet);
        if(!(d<=LIMIT*LIMIT)){clear();return null;}
        if(d>NEAR*NEAR)return null;
        var arrived=current;
        clear();
        return arrived;
    }

    record Offset(int x,int y){}
    // This is always a bearing on the rim, even when the destination
    // happens to lie inside the current minimap. Leave the north tab clear.
    static Offset edge(int span,double dx,double dz){
        double longest=Math.max(Math.abs(dx),Math.abs(dz));
        if(!(longest>0)||!Double.isFinite(longest)||span<64)return null;
        double scale=(span/2.-6)/longest;
        if(dz<0&&Math.abs(dx*scale)<13)scale=Math.min(scale,(span/2.-16)/-dz);
        return new Offset((int)Math.round(dx*scale),(int)Math.round(dz*scale));
    }
}
