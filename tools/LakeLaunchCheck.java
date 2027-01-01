package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.LakeCourse.*;
import static cn.crownatlas.LakeLaunch.State.*;

/** Real course samples and compressed SavedData, with neither a level nor a trading account. */
public final class LakeLaunchCheck {
    private static final UUID A=new UUID(60,1),B=new UUID(60,2),ZERO=new UUID(0,0);
    private static int checks,reads,corrupt;
    private static void check(boolean ok,String failure){
        if(!ok)throw new AssertionError(failure);
        checks++;
    }
    private static CompoundTag save(LakeLaunch launch){return launch.save(new CompoundTag());}
    private static CompoundTag zip(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static LakeLaunch reload(LakeLaunch before)throws IOException{
        var raw=zip(save(before));
        var after=LakeLaunch.read(raw);
        check(!after.locked()&&after.ship().equals(before.ship())&&after.tick()==before.tick()&&
                after.pose().equals(before.pose())&&!after.sailing(),"lost or moving hull after reload");
        if(before.sailing())raw.putString("state","STOPPED");
        check(save(after).equals(raw),"load changed more than the sailing latch");
        return after;
    }
    private static void reject(LakeLaunch launch,Consumer<CompoundTag> change)throws IOException{
        var raw=save(launch);
        change.accept(raw);
        raw=zip(raw);
        var broken=LakeLaunch.read(raw);
        check(broken.locked()&&!broken.docked()&&!broken.sailing()&&broken.ship()==null&&
                !broken.start(A)&&!broken.advance(A)&&!broken.resume(A)&&!broken.pause(A)&&!broken.stop(A)&&
                !broken.abandon(A)&&!broken.recall()&&!broken.clear(A)&&
                !broken.remember(A,at(0).x(),DECK_Y,at(0).z())&&
                broken.rejoin(A,at(0).x(),DECK_Y,at(0).z())==null&&save(broken).equals(raw),
                "damaged data spawned, advanced or rewrote the boat");
        corrupt++;
    }
    private static void foot(LakeLaunch l,double u,double v){
        var frame=l.pose().frame();
        double x=frame.wx(u,v),z=frame.wz(u,v);
        check(l.remember(A,x,DECK_Y,z)&&l.hasFoot(),"valid deck position");
        check(!l.remember(A,x,DECK_Y-1,z)&&!l.remember(A,x,DECK_Y+3,z)&&
                !l.remember(A,Double.NaN,DECK_Y,z)&&!l.remember(A,frame.wx(4,12),DECK_Y,frame.wz(4,12)),
                "water, air or outside the tapered bow");
    }
    private static void near(LakeLaunch l,double u,double v){
        var frame=l.pose().frame();
        double x=frame.wx(u,v),z=frame.wz(u,v);
        var spot=l.rejoin(A,x+.015,DECK_Y,z);
        check(spot!=null&&Math.abs(x-spot.x())<1e-7&&Math.abs(z-spot.z())<1e-7&&spot.y()==DECK_Y,
                "lost the relative deck position");
        check(l.rejoin(B,x,DECK_Y,z)==null&&l.rejoin(A,x+1.1,DECK_Y,z)==null&&
                l.rejoin(A,x,DECK_Y+.1,z)==null&&l.rejoin(A,x,Double.NaN,z)==null&&
                l.rejoin(A,PIER_X+.5,DECK_Y,PIER_Z+.5)==null,"pulled a visitor back from shore");
    }
    private static void voyage()throws IOException{
        var l=LakeLaunch.fresh();var id=l.ship();
        check(l.isDirty()&&id!=null&&!id.equals(LakeLaunch.fresh().ship())&&l.state()==BERTH&&
                l.docked()&&l.tick()==0&&l.visitor()==null&&!l.hasFoot(),"first berth");
        check(!l.start(null)&&!l.start(id)&&!l.start(ZERO)&&!l.advance(A)&&!l.recall(),"phantom launch");
        foot(l,1,-3);
        l=reload(l);near(l,1,-3);
        check(!l.clear(B)&&l.clear(A)&&!l.hasFoot()&&l.docked(),"ordinary disembarkation");
        // The open boarding gap is smaller than the join tolerance. A player
        // already on the pier is still ashore, even at the same elevation.
        foot(l,-4.49,0);
        check(l.rejoin(A,PIER_X+.5,DECK_Y,PIER_Z+.01)==null,"grabbed the pier edge");
        check(l.clear(A),"disembark at pier");
        foot(l,-2,6);
        check(l.start(A)&&l.owns(A)&&l.sailing()&&!l.docked()&&!l.start(A)&&!l.start(B)&&
                !l.advance(B)&&!l.stop(B)&&!l.abandon(A)&&!l.recall(),"another passenger or duplicated sailing");
        check(!l.remember(B,l.pose().x(),DECK_Y,l.pose().z()),"wrong person on deck");
        double u=-2,v=6;
        for(int tick=0;tick<LAST;tick++){
            if(tick==0||tick==LIGHTS||tick==TURN||tick==BACKING||tick==LAST-1){
                // A live autosave at sea and an orderly sign-out both need
                // the same explicit passenger action before moving again.
                if(tick==LIGHTS||tick==BACKING)check(l.pause(A)&&!l.pause(A),"pause on logout");
                l=reload(l);
                check(l.state()==STOPPED&&l.owns(A)&&!l.advance(A)&&!l.start(B)&&!l.abandon(A)&&
                        !l.resume(B)&&!l.recall(),"unattended restart or replacement hull");
                near(l,u,v);
                check(l.resume(A)&&!l.resume(A)&&l.sailing(),"manual restart");
                u=-u;v=-v;foot(l,u,v);
            }
            check(l.state()==SAILING&&l.tick()==tick&&l.pose().equals(at(tick))&&l.advance(A)&&
                    l.tick()==tick+1&&l.ship().equals(id),"skipped a physical tick "+tick);
        }
        check(l.tick()==LAST&&l.docked()&&l.visitor()==null&&!l.advance(A)&&!l.resume(A)&&
                l.pose().equals(at(0)),"arrival failed");
        l=reload(l);near(l,u,v);
        check(l.clear(A)&&l.start(B)&&l.tick()==0&&l.owns(B)&&l.ship().equals(id),"second trip changed hull");
    }
    private static LakeLaunch underway(){
        var l=LakeLaunch.fresh();
        check(l.start(A),"start");
        for(int step=0;step<TURN;step++)check(l.advance(A),"approach outer light");
        foot(l,2.5,-1.75);
        return l;
    }
    private static void overboard()throws IOException{
        var l=underway();var id=l.ship();
        check(l.stop(A)&&!l.hasFoot()&&l.state()==STOPPED&&l.tick()==TURN&&
                !l.advance(A)&&!l.recall()&&!l.start(B)&&!l.resume(B),"swimmer drift");
        l=reload(l);
        check(l.owns(A)&&l.rejoin(A,l.pose().x(),DECK_Y,l.pose().z())==null,"swimmer pulled aboard");
        foot(l,.5,2);
        check(!l.abandon(A)&&l.resume(A)&&l.advance(A)&&l.tick()==TURN+1,"could not swim back");
        check(l.stop(A)&&!l.abandon(B)&&l.abandon(A)&&!l.hasFoot()&&l.visitor()==null,
                "empty hull after loss");
        l=reload(l);
        check(!l.resume(A)&&!l.start(A)&&!l.remember(A,l.pose().x(),DECK_Y,l.pose().z())&&
                l.recall()&&l.docked()&&l.tick()==0&&l.ship().equals(id)&&!l.recall(),"unsafe recall");
        check(reload(l).start(A),"port permanently lost");
    }
    private static void damaged()throws IOException{
        var l=underway();
        check(LakeLaunch.read(null).locked()&&LakeLaunch.read(new CompoundTag()).locked(),"unreadable file");
        reject(l,t->t.putInt("course",VERSION+1));
        reject(l,t->t.putInt("v",2));
        reject(l,t->t.putLong("tick",TURN));
        reject(l,t->t.putInt("tick",-1));
        reject(l,t->t.putInt("tick",LAST));
        reject(l,t->t.putInt("tick",LAST+1));
        reject(l,t->t.putString("state","BERTH"));
        reject(l,t->t.putString("state","DRIFT"));
        reject(l,t->t.putUUID("ship",ZERO));
        reject(l,t->t.putUUID("visitor",l.ship()));
        reject(l,t->t.putUUID("visitor",ZERO));
        reject(l,t->t.remove("visitor"));
        reject(l,t->t.getCompound("deck").putUUID("who",B));
        reject(l,t->t.getCompound("deck").putDouble("v",Double.NaN));
        reject(l,t->t.getCompound("deck").putDouble("u",12));
        reject(l,t->t.getCompound("deck").remove("y"));
        reject(l,t->t.getCompound("deck").putDouble("y",DECK_Y-2));
        reject(l,t->t.putUUID("second",B));
        var dock=LakeLaunch.fresh();
        reject(dock,t->t.putInt("tick",TURN));
        reject(dock,t->t.putUUID("visitor",A));
        reject(dock,t->t.putString("state","SAILING"));
    }
    private static void convoy()throws IOException{
        var l=reload(LakeLaunch.fresh());
        var original=save(l);
        var root=l.ship();
        var ships=new java.util.HashSet<UUID>();ships.add(root);
        for(int i=0;i<3;i++){
            var id=LakeWings.identity(root,i);
            check(ships.add(id)&&!id.equals(LakeWings.identity(A,i)),"escort identities");
        }
        check(!l.convoy()&&l.length()==LAST&&l.start(A,true)&&l.convoy()&&
                l.length()==LakeConvoy.LAST&&!l.start(B)&&!l.start(A),"exclusive extended trip");
        check(original.getInt("v")==1&&save(l).getInt("v")==2&&save(l).getInt("course")==2,"ledger separation");
        reject(l,t->t.putInt("course",1));
        reject(l,t->t.putInt("v",1));
        reject(l,t->t.putInt("tick",LakeConvoy.LAST));
        for(int i=0;i<LakeConvoy.LAST;i++){
            if(i==LakeConvoy.FORM-1||i==LakeConvoy.FORM+40||i==LakeConvoy.BREAK||
                    i==LAST+1||i==LakeConvoy.BACKING||i==LakeConvoy.LAST-1){
                var loc=l.pose();
                foot(l,.5,1);
                check(!l.pause(B)&&!l.resume(B)&&!l.advance(B),"wrong pilot");
                if(i%2==0)check(l.pause(A)&&!l.advance(A),"hold group");
                l=reload(l);
                check(l.tick()==i&&l.convoy()&&l.pose().equals(loc)&&l.length()==LakeConvoy.LAST,"restore group");
                for(int j=0;j<3;j++)check(ships.contains(LakeWings.identity(l.ship(),j)),"same escort");
                near(l,.5,1);
                check(l.resume(A)&&!l.resume(A)&&!l.start(A,false),"resume group");
            }
            check(l.advance(A)&&l.tick()==i+1&&l.pose().equals(LakeConvoy.at(i+1)),"single formation clock");
        }
        check(l.docked()&&l.visitor()==null&&!l.advance(A),"berth");
        l=reload(l);
        check(l.docked()&&l.convoy()&&l.start(A)&&!l.convoy()&&l.length()==LAST&&l.tick()==0,"switch back");
        check(save(l).getInt("v")==1&&save(l).getInt("course")==VERSION,"ordinary trip still canonical");
        var lost=LakeLaunch.fresh();
        check(lost.start(A,true)&&lost.advance(A)&&lost.stop(A)&&lost.abandon(A),"abandon");
        lost=reload(lost);
        check(lost.convoy()&&lost.recall()&&lost.docked()&&!lost.convoy()&&lost.tick()==0,"recall");
    }
    public static void main(String...args)throws IOException{
        voyage();overboard();damaged();convoy();
        System.out.println("LAKE_LAUNCH_OK checks="+checks+" reads="+reads+" rejected="+corrupt+" course="+VERSION+" ticks="+LAST);
    }
}
