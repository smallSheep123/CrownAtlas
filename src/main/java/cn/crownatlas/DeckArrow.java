package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The two moving targets are mounted above the inboard rails. A bolt
 * crosses a face in the *moving ship's* coordinates, not a 20 m wide
 * trigger area in the water. Both the renderer and the check use this box. */
final class DeckArrow {
    private DeckArrow(){}
    static final String KEY="crownatlas:cape_marks";
    static final double CENTRE=4.29,FORWARD=0,HEIGHT=2.43,HALF=1.26,THICK=.20;
    static final int BOTH=3;
    static int bit(int lane){return lane==1?1:lane==2?2:0;}
    static int side(int lane){
        if(bit(lane)==0)throw new IllegalArgumentException("far escort");
        return lane==1?1:-1;
    }
    static AABB local(int lane){
        double x=side(lane)*CENTRE;
        return new AABB(x-THICK/2,HEIGHT-HALF,FORWARD-HALF,x+THICK/2,HEIGHT+HALF,FORWARD+HALF);
    }
    static Vec3 bull(ShipFrame hull,int lane){
        var u=side(lane)*(CENTRE+THICK/2);
        return new Vec3(hull.wx(u,FORWARD),LakeCourse.DECK_Y+HEIGHT,hull.wz(u,FORWARD));
    }
    private static Vec3 local(ShipFrame f,Vec3 point){
        return new Vec3(f.u(point.x,point.z),point.y-LakeCourse.DECK_Y,f.v(point.x,point.z));
    }
    static Vec3 cross(int lane,ShipFrame before,ShipFrame now,Vec3 from,Vec3 to){
        if(bit(lane)==0||from==null||to==null||before==null||now==null||
                !RoadFooting.finite(from)||!RoadFooting.finite(to))return null;
        var a=local(before,from);
        var b=local(now,to);
        var box=local(lane);
        // Only shots coming from the side of the packet. Deck-side and
        // lengthwise shots cannot score, even if they graze the rear rim.
        var dx=side(lane)*(a.x-b.x);
        if(!(dx>1e-7))return null;
        double fraction=(side(lane)*a.x-CENTRE-THICK/2)/dx;
        if(!(fraction>=0&&fraction<=1))return null;
        var hit=a.lerp(b,fraction);
        if(hit.y<box.minY||hit.y>box.maxY||hit.z<box.minZ||hit.z>box.maxZ)return null;
        return from.lerp(to,fraction);
    }
    static boolean validFlight(int fired,int previous,int tick,long age,boolean sailing){
        return sailing&&fired>=CapeConvoy.FORM&&fired<CapeConvoy.BREAK&&previous>=fired&&
                tick>=previous&&tick<=previous+1&&tick<CapeConvoy.BREAK&&age>=0&&age<=18&&
                Math.abs((tick-fired)-age)<=1;
    }

    private static CompoundTag row(UUID player,int flags){
        var t=new CompoundTag();
        t.putInt("v",1);t.putUUID("who",player);t.putInt("marks",flags);
        return t;
    }
    /** An invalid or future entry is never replaced by a partial result. */
    static int marks(CompoundTag book,UUID owner){
        if(book==null||!Freight.carrier(owner))return -1;
        if(!book.contains(KEY))return 0;
        if(!book.contains(KEY,Tag.TAG_COMPOUND))return -1;
        var t=book.getCompound(KEY);
        int n=t.getInt("marks");
        return n>0&&n<=BOTH&&row(owner,n).equals(t)?n:-1;
    }
    static boolean credit(CompoundTag book,UUID owner,int lane){
        int old=marks(book,owner),bit=bit(lane);
        if(old<0||bit==0||(old&bit)!=0)return false;
        book.put(KEY,row(owner,old|bit));return true;
    }
}
