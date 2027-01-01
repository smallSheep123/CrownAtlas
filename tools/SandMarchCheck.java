package cn.crownatlas;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import cn.crownatlas.conflict.Conflict.Phase;
import static cn.crownatlas.SandFront.*;
import static cn.crownatlas.SandMarch.*;
import static java.lang.Math.*;

/** No game or generated chunks. Optionally verifies an existing region
 * read-only, including the actual collision heights of the paving cuts. */
public final class SandMarchCheck {
    private static int checks;
    private static double highest,minGap=100;
    private static final long START=150;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static SandFront reopen(SandFront f){
        var tag=f.save(new CompoundTag());var copy=SandFront.read(tag);
        check(!copy.locked()&&tag.equals(copy.save(new CompoundTag())),"roster changed");
        return copy;
    }
    private static void terrain(SandFieldCheck c){
        for(int i=0;i<LIMIT;i++){
            var a=point(i,OUT);var b=SandField.post(i);
            check(!SandField.inside(a)&&SandMarch.lane(i,a)&&abs(a.z-b.z)==32&&
                    (side(i)==1?a.z<b.z:a.z>b.z),"wrong entry "+i);
            double prior=a.y;
            for(int q=OUT*8;q>=0;q--){
                int d=q/8;
                var p=point(i,d).lerp(point(i,min(OUT,d+1)),(q%8)/8.0);
                int x=(int)floor(p.x),z=(int)floor(p.z);
                double y=c.marchFeet(x,z);
                highest=max(highest,abs(y-prior));prior=y;
                check(highest<=.6,"cliff "+x+" "+z+" slot "+i);
                check(abs(y-p.y)<=1.01&&(d<TURN||q%8!=0||p.y==y),"footing "+p+" h="+y+" slot "+i);
                check(SandField.inside(p)||SandMarch.lane(i,p),"left deployment "+i+" "+p);
                for(int j=0;j<i;j++){
                    var v=point(j,d).lerp(point(j,min(OUT,d+1)),(q%8)/8.0);
                    minGap=min(minGap,hypot(p.x-v.x,p.z-v.z));
                }
            }
        }
        check(minGap>=1.99,"crossing files "+minGap);
    }
    private static void cycle(int age){
        var f=new SandFront();
        check(f.campaign(START,true,false,0)&&f.phase()==Phase.STANDOFF,"muster");
        var id=f.batch();
        for(int i=0;i<LIMIT;i++){
            var at=arrive(i,age,null);var bar=RoadReserve.gate(group(id,i),i%6);
            check(f.remember(id,i,at,bar)&&!f.remember(id,i,at,bar),"new file "+i);
            check(!f.remember(id,i,point((i+6)%LIMIT,OUT),bar)&&!f.remember(id,i,point(i,OUT).add(0,6,0),bar)
                    &&!f.remember(id,i,point(i,OUT).add(0,0,side(i)==1?-3:3),bar),"forged lane "+i);
            check(!f.wound(id,i,19)&&!f.shot(id,i,1),"combat while approaching");
        }
        f=reopen(f);
        check(f.alive(1)==12&&f.alive(2)==12&&f.arrows(1)==32&&f.arrows(2)==32,"formed");
        for(int i=0;i<LIMIT;i++){
            var saved=f.last(i);var legacy=SandField.approach(i);
            check(saved.equals(arrive(i,age,saved))&&saved.equals(arrive(i,age+4,saved)),"reload "+i);
            check(arrive(i,0,legacy).equals(legacy)&&order(i,0,legacy).equals(SandField.post(i)),"legacy "+i);
            if(remaining(age)>HALT+3)check(arrive(i,RESUME,saved).equals(point(i,HALT)),"late halt "+i);
        }
        if(age==0){
            var data=f.save(new CompoundTag());
            data.getList("army",Tag.TAG_COMPOUND).getCompound(0).putDouble("x",point(6,OUT).x);
            var bad=SandFront.read(data);
            check(bad.locked()&&bad.save(new CompoundTag()).equals(data),"accepted another file");
        }
        check(f.campaign(START+MUSTER,false,false,0)&&f.phase()==Phase.WAR&&id.equals(f.batch()),"declare");
        f=reopen(f);
        for(int i=0;i<LIMIT;i++)check(f.last(i).distanceToSqr(SandField.post(i))<.01&&
                !f.remember(id,i,point(i,OUT),f.effort(i)),"widened field "+i);
        check(f.campaign(START+MUSTER+BATTLE,false,false,0)&&f.phase()==Phase.TRUCE,"remote exchange");
        var end=reopen(f);
        check(!end.campaign(START+MUSTER+BATTLE,false,false,0)&&id.equals(end.batch()),"duplicate");
    }
    private static void previous(CompoundTag state){
        var f=SandFront.read(state);
        check(!f.locked()&&f.phase()==Phase.STANDOFF&&state.equals(f.save(new CompoundTag())),"old muster tag");
        var id=f.batch();
        for(int i=0;i<LIMIT;i++){
            var saved=f.last(i);var post=SandField.post(i);
            check(saved!=null&&saved.distanceToSqr(post)<=26&&saved.x==post.x&&f.hp(i)==20&&f.spent(i)==0,
                    "not an original short muster "+i);
            check(arrive(i,0,saved).equals(saved)&&order(i,0,saved).equals(post),"moved old company backwards "+i);
        }
        long war=f.opened()+MUSTER;
        check(f.campaign(war,false,false,0)&&f.phase()==Phase.WAR&&id.equals(f.batch()),"old clock changed");
        f=reopen(f);
        for(int i=0;i<LIMIT;i++)check(f.last(i).distanceToSqr(SandField.post(i))<=
                SandField.approach(i).distanceToSqr(SandField.post(i)),"old file retreated "+i);
    }
    private static void oldRanks(){
        for(int step=0;step<=2;step++){
            var f=new SandFront();f.campaign(START,true,false,0);
            check(f.join(new UUID(91,172),1),"volunteer");
            for(int i=0;i<LIMIT;i++)check(f.remember(f.batch(),i,
                    SandField.approach(i).lerp(SandField.post(i),step*.5),RoadReserve.gate(group(f.batch(),i),i%6)),
                    "old approach "+i);
            previous(f.save(new CompoundTag()));
        }
    }
    public static void main(String[] args)throws IOException{
        terrain(new SandFieldCheck(args.length==0?null:new SandFieldCheck.Saved(Path.of(args[0]))));
        oldRanks();
        // Optional older, complete STANDOFF fixtures. No region or ledger writes.
        for(int i=1;i<args.length;i++)previous(NbtIo.readCompressed(Path.of(args[i]).toFile()).getCompound("data"));
        int last=OUT;
        for(int t=0;t<=MUSTER;t++){
            int left=remaining(t);
            check(left<=last&&left>=last-1&&left>=0,"clock "+t);last=left;
            if(t==0||t==STEP||t==RESUME||t==MUSTER-1||t>0&&left!=remaining(t-1)&&left>=4)cycle(t);
        }
        check(last==0&&remaining(RESUME-1)==HALT&&remaining(STEP-1)==OUT&&
                remaining(MUSTER-350)==0,"timing");
        System.out.printf(Locale.ROOT,"SAND_MARCH_OK source=%s slots=24 metres=32 grade=%.2f gap=%.2f checks=%d oldRanks=3 fixtures=%d%n",
                args.length==0?"survey":"region",highest,minGap,checks,max(0,args.length-1));
    }
}
