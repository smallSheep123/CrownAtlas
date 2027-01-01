package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ScopeSurvey.*;

/** No game or injected player. The same focus, range, visibility policy,
 * chart write and compressed readback used by the spyglass. */
public final class ScopeSurveyCheck {
    private static int checks;
    private static void check(boolean value,String label){
        if(!value)throw new AssertionError(label);
        checks++;
    }
    private static void hold(){
        for(int offset=0;offset<PERIOD;offset++){
            var s=new ScopeSurvey();
            int reports=0;
            for(int i=1;i<220;i++){
                boolean sample=s.waiting(i);
                if(sample&&(i+offset)%PERIOD==0&&s.steady(FLAG,i)){
                    reports++;
                    check(i>HOLD&&i<=HOLD+PERIOD,"early or late report");
                }
            }
            check(reports==1,"repeat while aiming");
            check(!s.waiting(0)&&s.waiting(1)&&!s.steady(FLAG,301),"fresh aim");
            check(s.waiting(17)&&!s.steady(FLAG,317),"short re-hold");
            check(s.waiting(21)&&s.steady(FLAG,321),"released and re-held");
            check(s.waiting(1)&&!s.steady(FLAG,361),"new use in same world tick");
            for(int i=2;i<=128;i++){
                check(s.waiting(i)&&!s.steady(i%8==0?null:i%4==0?FLAG.below():FLAG,360+i),
                        "lost or changing first surface");
            }
            check(s.waiting(129)&&!s.steady(FLAG,489)&&s.waiting(149)&&s.steady(FLAG,509),"reacquire");
        }
    }
    private static void range(){
        var eye=new Vec3(524.5,69.62,360.5);
        var flag=Vec3.atCenterOf(FLAG);
        check(inRange(eye,flag,64)&&!inRange(eye,flag,55),"gate range");
        check(!inRange(eye,eye.add(7.99,0,0),64)&&inRange(eye,eye.add(8,0,0),64),"near border");
        check(inRange(eye,eye.add(64,0,0),64)&&!inRange(eye,eye.add(64,.1,0),64),"far border");
        check(!inRange(eye,eye.add(65,0,0),112)&&!inRange(eye,eye.add(0,62,0),64),"beyond or overhead");
        check(!inRange(eye,new Vec3(Double.NaN,0,0),64),"not finite");
        check(CompanionBearing.octant(flag.x-eye.x,flag.z-eye.z).equals("n")&&
                Math.round(Math.hypot(flag.x-eye.x,flag.z-eye.z))==55,"bearing");
        var touched=new HashSet<BlockPos>();
        check(ChartSight.loaded((x,z)->touched.add(new BlockPos(x,0,z)),eye.x,eye.z,flag.x,flag.z),"actual ray");
        for(var miss:touched)check(!ChartSight.loaded((x,z)->x!=miss.getX()||z!=miss.getZ(),
                eye.x,eye.z,flag.x,flag.z),"unloaded chunk admitted");
    }
    private static void passage(){
        var cells=new HashSet<BlockPos>();
        check(arches((x,z)->cells.add(new BlockPos(x,0,z))).equals("both")&&cells.size()==18,"gate survey width");
        for(var c:cells){
            check(arches((x,z)->c.getX()!=x||c.getZ()!=z).equals(c.getX()<526?"east":"west"),
                    "one obstructed or unseen column "+c);
            check(arches((x,z)->z!=c.getZ()).equals("unknown"),"unseen row");
        }
        check(arches((x,z)->false).equals("unknown"),"obstruction classified as safe");
    }
    private static void map() throws Exception{
        var owner=UUID.randomUUID();
        String dim="minecraft:overworld";
        var m=new SurveyMap(owner,dim);
        check(!mark(m,FLAG)&&!m.isDirty()&&m.sheet.pages.isEmpty(),"unknown chart revealed");
        check(m.sheet.record(526,305,0x01010101)&&m.sheet.record(524,360,0x01010101),"survey");
        var before=m.sheet.revision;
        var pin=FLAG.atY(0);
        check(mark(m,FLAG)&&pin.equals(m.pin())&&m.sheet.revision==before&&!m.sheet.known(531,305),"pin changed fog");
        m.setDirty(false);
        check(!mark(m,FLAG)&&!mark(m,new BlockPos(524,68,360))&&pin.equals(m.pin())&&!m.isDirty(),"overwrote a mark");
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(m.save(new CompoundTag()),bytes);
        var t=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        var read=SurveyMap.read(t,owner,dim);
        check(!read.locked()&&read.pin().equals(pin)&&!read.sheet.known(531,305)&&
                read.save(new CompoundTag()).equals(t),"pin lost at reopen");
        check(read.mark(null)&&mark(read,new BlockPos(524,68,360))&&
                read.pin().equals(new BlockPos(524,0,360)),"clear and remark");
        var bad=SurveyMap.read(t,UUID.randomUUID(),dim);
        check(bad.locked()&&!mark(bad,FLAG)&&bad.save(new CompoundTag()).equals(t),"locked map changed");
    }
    public static void main(String... args)throws Exception{
        hold();range();passage();map();
        System.out.println("SCOPE_SURVEY_OK checks="+checks+" gate=north metres=55 passages=18 compressed=true");
    }
}
