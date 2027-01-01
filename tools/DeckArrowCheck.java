package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.CapeConvoy.*;
import static cn.crownatlas.DeckArrow.*;
import static java.lang.Math.*;

/** A fast moving arrow can skip the entire target between game ticks.
 * Check swept hits against the real escort positions, not endpoints. */
public final class DeckArrowCheck {
    private static int checks,readbacks;
    private static void require(boolean b){if(!b)throw new AssertionError("deck arrow "+checks);checks++;}
    private static CompoundTag store(CompoundTag tag)throws IOException{
        var w=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,w);readbacks++;
        return NbtIo.readCompressed(new ByteArrayInputStream(w.toByteArray()));
    }
    private static void book(int first)throws IOException{
        var who=new UUID(102,first);
        var t=new CompoundTag();
        t.putString("earlier","unrelated");
        require(marks(t,who)==0&&!credit(t,who,0)&&!credit(t,who,5));
        require(credit(t,who,first)&&!credit(t,who,first));
        t=store(t);
        require(marks(t,who)==bit(first)&&"unrelated".equals(t.getString("earlier")));
        var other=new UUID(111,first);
        require(!credit(t,other,3-first)&&marks(t,other)==-1&&marks(t,who)==bit(first));
        for(int bad:new int[]{-1,0,4,255}){
            var u=t.copy();u.getCompound(KEY).putInt("marks",bad);
            var old=store(u);
            require(marks(u,who)<0&&!credit(u,who,3-first)&&old.equals(u));
        }
        var later=t.copy();later.getCompound(KEY).putInt("v",2);
        require(marks(later,who)<0&&!credit(later,who,3-first));
        var wrong=t.copy();wrong.putInt(KEY,0);
        require(marks(wrong,who)<0&&!credit(wrong,who,3-first));
        require(credit(t,who,3-first)&&marks(store(t),who)==BOTH);
        var complete=t.copy();
        require(!credit(t,who,first)&&!credit(t,who,3-first)&&t.equals(complete));
    }
    public static void main(String[] args)throws Exception{
        for(int lane=1;lane<=2;lane++){
            book(lane);
            for(int time=FORM;time<BREAK;time++){
                var before=wing(time,lane).frame();
                var after=wing(time+1,lane).frame();
                var a=bull(before,lane);
                var b=bull(after,lane);
                var shifted=a.lerp(b,.5);
                int side=side(lane);
                require(abs(hypot(before.x()-at(time).x(),before.z()-at(time).z())-20)<1e-6);
                for(double height:new double[]{-1.15,0,1.15}){
                    var x=a.add(side*1.46,height,1.18);
                    var y=b.add(-side*1.46,height,1.18);
                    var hit=cross(lane,before,after,x,y);
                    require(hit!=null&&hit.distanceToSqr(shifted.add(0,height,1.18))<1e-12);
                    require(cross(lane,before,after,y,x)==null);
                    require(cross(lane,before,after,x.add(0,0,.1),y.add(0,0,.1))==null);
                    require(cross(lane,before,after,x.add(0,3,0),y.add(0,3,0))==null);
                    require(cross(lane,before,after,x,x)==null);
                    require(cross(0,before,after,x,y)==null);
                    require(cross(3-lane,before,after,x,y)==null);
                    require(cross(lane,before,after,new Vec3(1,2,Double.NaN),y)==null);
                }
                require(validFlight(time,time,time+1,1,true)==(time+1<BREAK));
                require(!validFlight(time,time,time+1,1,false));
                require(!validFlight(time,time,time-1,1,true));
                require(!validFlight(time,time,time+2,2,true));
                require(!validFlight(time,time,time+1,20,true));
            }
        }
        require(!validFlight(FORM-1,FORM-1,FORM,1,true));
        require(!validFlight(BREAK,BREAK,BREAK,0,true));
        System.out.println("DECK_ARROW_OK checks="+checks+" movingTicks="+(BREAK-FORM)+" wings=2 compressed="+readbacks);
    }
}
