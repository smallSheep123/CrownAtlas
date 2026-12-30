package cn.crownatlas;

import java.lang.reflect.Field;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SoundingWire.Step.*;
import static java.lang.Math.*;

/** Exercise the real hand / captain input. Reads replies only. Never
 * invokes a sounding order, sets velocity, turns the sun or edits water. */
final class AtlasSmokeSounding {
    static boolean matches(String name){
        return name.equals("sounding_line")||name.equals("sounding_helm")||name.equals("sounding_pay");
    }
    final String name;
    final boolean hand,full;
    private static final Field REPLY=field(SoundingClient.class,"reply"),LINE=field(SoundingWork.class,"line");
    private static Field field(Class<?> cls,String key){
        try{var f=cls.getDeclaredField(key);f.setAccessible(true);return f;}
        catch(ReflectiveOperationException error){throw new IllegalStateException(error);}
    }
    private static SoundingWire.Reply message(){
        try{return (SoundingWire.Reply)REPLY.get(null);}
        catch(IllegalAccessException error){throw new IllegalStateException(error);}
    }
    private int leg,t,marks,throwsSent,held;
    private volatile int cast,alive,paid;
    private volatile int depth;
    private volatile int soundingX,soundingZ,water;
    private boolean live;
    private long stamp;
    private int previous;
    AtlasSmokeSounding(String mode){name=mode;full=mode.equals("sounding_pay");hand=full||mode.equals("sounding_line");}

    void sample(ServerPlayer p,Windship ship,ShipRecord v,long money){
        check(v.onDuty()&&ship.aboard(p)&&v.load==1&&v.salvaged==0&&!v.training()&&
                v.job==(hand?ShipRecord.Job.HAND:ShipRecord.Job.CAPTAIN)&&
                VoyageBook.get(p.serverLevel()).coins(p.getUUID())==money&&v.wage()==0,"early wages");
        boolean on=v.sounding.active();
        check(!on||!v.assist.assigned(),"two hand jobs in progress");
        if(full&&on)check(v.assist.pay()==1,"work before sounding was lost");
        if(on&&!live){
            check(p.isShiftKeyDown()&&p.getMainHandItem().isEmpty()&&p.getOffhandItem().isEmpty()&&
                    Sounding.station(ship.frame(),p.getX(),p.getZ())==-1,"illegal cast");
            check(++cast<=2,"repeated cast");
            log("SOUND_CAST "+cast+" at="+v.course.progress()+" feet="+p.position());
        }
        if(on)alive++;
        if(on&&!live){
            try{
                var at=(Sounding.Lead)LINE.get(v.sounding);
                int x=(int)floor(at.x()),z=(int)floor(at.z());
                var chunk=p.serverLevel().getChunkSource().getChunkNow(x>>4,z>>4);
                check(chunk!=null,"unloaded sounding column");
                int metres=0;
                while(metres<Sounding.MAX_DEPTH&&chunk.getFluidState(
                        new net.minecraft.core.BlockPos(x,Relief.SEA-metres,z)).isSource())metres++;
                soundingX=x;soundingZ=z;water=metres;
            }catch(IllegalAccessException error){throw new IllegalStateException(error);}
        }
        live=on;
        paid=v.sounding.pay();
        check(paid>=previous&&paid<=1&&(!hand?paid==0:true),"payment changed");
        previous=paid;
    }
    private void next(int n){leg=n;t=0;}
    private void input(Minecraft mc){
        KeyMapping.click(mc.options.keyUse.getKey());
        mc.options.keyUse.setDown(true);
    }
    static void release(Minecraft mc){
        mc.options.keyShift.setDown(false);mc.options.keyUse.setDown(false);
    }
    boolean drive(Minecraft mc,Windship ship,VesselCourse c,BiPredicate<Minecraft,String> photo){
        mc.options.hideGui=false;
        var p=mc.player;
        release(mc);
        var m=message();
        check(++t<1690&&ship.aboard(p),"sounding stance "+leg+" "+p.position());
        if(c.progress()<320)return false;
        check(t<200||leg==0,"sounding timeout "+leg+" "+m+" feet="+p.position());
        p.setYRot(ship.getYRot()+61);p.setYHeadRot(p.getYRot());p.setXRot(35);
        if(m!=null){
            check(m.step()!=ABORT,"unintended abort "+leg);
            if(m.step()==SINK||m.step()==READY){
                double x=m.x()-p.getX(),z=m.z()-p.getZ();
                p.setYRot((float)toDegrees(atan2(-x,z)));p.setYHeadRot(p.getYRot());
                p.setXRot((float)toDegrees(atan2(p.getEyeY()-64,hypot(x,z))));
            }
        }
        switch(leg){
            case 0 -> next(1);
            case 1 -> {
                if(t>9){
                    mc.options.keyShift.setDown(true);
                    if(t>18&&p.isShiftKeyDown()&&p.onGround()){
                        input(mc);throwsSent++;next(2);
                    }
                }
            }
            case 2 -> {
                // A held use button must not haul automatically on contact.
                mc.options.keyShift.setDown(true);mc.options.keyUse.setDown(true);
                if(m==null)break;
                check(m.step()==SINK||m.step()==READY,"held key hauled the line");
                if(throwsSent==1&&t>5&&marks==0){
                    if(photo.test(mc,"line"))marks++;
                    else break;
                }
                if(m.step()==SINK)break;
                if(++held>=10){
                    check(m.stamp()!=stamp&&m.side()==-1&&cast==throwsSent,"missing server cast");
                    // Screenshot.grab completes asynchronously. Commit this
                    // cast once when we actually advance to the release step.
                    if(throwsSent==2||photo.test(mc,"bottom")){
                        stamp=m.stamp();held=0;next(3);
                    }
                }
            }
            case 3 -> {
                if(t>=6){check(m!=null&&m.step()==READY,"early release");input(mc);next(4);}
            }
            case 4 -> {
                if(m==null||m.step()!=RESULT)break;
                check(m.stamp()==stamp&&m.depth()>=2&&m.depth()<Sounding.MAX_DEPTH&&m.depth()==water&&
                        m.paid()==(hand&&throwsSent==1)&&m.advice()==Sounding.Advice.DEEP,"wrong reading "+m);
                if(t>7&&photo.test(mc,throwsSent==1?"depth":"repeat")){
                    depth=m.depth();
                    log("SOUND_READING cast="+cast+" at="+c.progress()+" xz="+soundingX+","+soundingZ+" depth="+depth+" water="+water+" wage="+m.paid());
                    next(5);
                }
            }
            case 5 -> {
                if(throwsSent==1){if(m==null)next(1);}
                else if(t>10){release(mc);return true;}
            }
        }
        return false;
    }
    void beforePayment(ShipRecord v,long before,long pocket){
        var copy=new ShipRecord(v.write());
        check(full&&v.stage==ShipRecord.Stage.ARRIVAL&&v.port()==7&&v.delivered==1&&v.load==0&&
                v.work==9&&v.stations==3&&before==pocket&&v.wage()==18&&copy.wage()==18&&
                copy.assist.pay()==1&&copy.sounding.pay()==1&&!copy.sounding.active(),"work lost before pay");
        log("SOUND_DUE base=4 cargo=3 stations=9 extra=1 lead=1 salary="+copy.wage()+" purse="+before);
    }
    boolean verify(ShipRecord v){
        log("SOUND_END mode="+name+" casts="+cast+" alive="+alive+" depth="+depth+" earned="+paid);
        int due=full?0:paid;
        return cast==2&&throwsSent==2&&marks==1&&alive>=52&&paid==(hand?1:0)&&!v.sounding.active()&&
                v.sounding.pay()==due&&new ShipRecord(v.write()).sounding.pay()==due;
    }
}
