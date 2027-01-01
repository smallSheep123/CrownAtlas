package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedPatrol.*;
import static cn.crownatlas.ReedPatrol.Rescue.*;

/** Walk both colours through the normal service record before testing
 * the independent, optional rescue in the issued file. */
public final class ReedRescueCheck {
    private static final UUID WHO=new UUID(97,1),OTHER=new UUID(97,2);
    private static final CoachMotion.Line ROAD=CoachMotion.route(3,158);
    private static int checks,reads;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static Vec3 place(int at,double dz){
        var p=ROAD.at(3,at);
        return new Vec3(p.x(),Atlas.at((int)p.x(),(int)(p.z()+dz)).y()+1,p.z()+dz);
    }
    private static ReedPatrol read(CompoundTag raw)throws Exception{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(raw,out);
        var r=ReedPatrol.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        // DoubleTag compares NaN unequal to itself. Its canonical SNBT is
        // still stable, even for a damaged record that must be kept intact.
        check(!r.isDirty()&&r.save(new CompoundTag()).getAsString().equals(raw.getAsString()),"read changed patrol");
        reads++;return r;
    }
    private static void run(int side)throws Exception{
        var f=new ReedFront();var r=new ReedPatrol();
        long at=90;
        for(int n=0;n<2;n++){
            var enemy=ReedCommand.east(3-side);
            check(f.step(at,true,0)&&(n!=0||f.enlist(WHO,side))&&f.join(WHO,side)&&
                    f.step(at+ReedFront.MUSTER,true,0)&&f.witness(WHO,f.batch(),enemy,20,17)&&f.wound(enemy,17)&&
                    f.step(at+ReedFront.MUSTER+ReedFront.BATTLE,true,side)&&(n==0?f.promote(WHO,side):f.commission(WHO,side)),
                    "service record");
            at+=ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST;
        }
        var gate=Vec3.atBottomCenterOf(ReedGate.center());
        var before=f.save(new CompoundTag());
        check(r.issue(f,WHO,side,f.batch(),new UUID(97,3),new UUID(97,4),gate,gate.add(2,0,0)),"muster");
        var id=r.run();var here=place(70,2.15);
        check(ReedPatrolMarch.path(here)&&!ReedPatrolMarch.arrived(here)&&
                !r.track(OTHER,here)&&!r.notice(id)&&r.rescue()==WAITING,"advance warning before arrival");
        var old=r.save(new CompoundTag());old.remove("runner");
        var prior=read(old);
        check(!prior.locked()&&prior.inService(f)&&prior.rescue()==ABSENT&&!prior.track(id,here)&&
                !prior.help(id,WHO,here)&&prior.end(id,true)&&prior.rescue()==ABSENT,"altered previous march");
        check(r.track(id,here)&&r.notice(id)&&!r.notice(id)&&!r.help(id,WHO,here),"approach under fire");
        var pass=read(r.save(new CompoundTag()));
        check(pass.end(id,true)&&pass.rescue()==PASSED&&pass.hp(BANDIT)==20&&!pass.available(f.batch())&&
                read(pass.save(new CompoundTag())).rescue()==PASSED,"bypass was forced into combat");
        check(r.remember(id,0,place(88,0),0,r.reserve(0))&&r.remember(id,1,place(83,0),3,r.reserve(1))&&
                r.remember(id,BANDIT,place(87,.7),0,r.reserve(BANDIT)),"fight");
        r=read(r.save(new CompoundTag()));
        check(r.rescue()==SEEN&&!r.notice(id)&&!r.help(id,OTHER,here)&&!r.help(OTHER,WHO,here)&&
                !r.help(id,WHO,place(80,0))&&!r.help(id,WHO,here.add(0,0,3.26))&&r.help(id,WHO,place(70,0))&&
                !r.help(id,WHO,here)&&!r.remember(id,RUNNER,here,20,r.reserve(1)),"stale, remote or repeated help");
        var halfway=place(47,0);
        check(r.track(id,halfway),"runner did not walk");
        var saved=r.save(new CompoundTag());
        r=read(saved);
        var file=r.view(f.batch(),WHO,side);
        check(r.helping()&&r.feet(RUNNER).equals(halfway)&&r.hp(0)==0&&r.hp(1)==3&&r.hp(BANDIT)==0&&
                file.dead()==1&&file.living()==1&&file.wounded()==1&&!r.help(id,WHO,halfway),"reset at login");
        var early=read(saved);var gone=read(saved);var far=read(saved);
        check(early.end(id,true)&&early.rescue()==LOST&&!early.track(id,place(0,0))&&
                far.end(id,true,true)&&far.rescue()==LOST&&read(early.save(new CompoundTag())).rescue()==LOST,
                "rescued from remote stand or early recall");
        check(gone.remember(id,1,halfway,0,gone.reserve(1))&&gone.end(id,true,true)&&gone.rescue()==LOST&&
                gone.view(f.batch(),WHO,side).state()==State.ENDED,"wiped file");
        for(int d=46;d>=6;d--)check(r.track(id,place(d,0)),"escort position");
        check(r.end(id,true,true)&&r.rescue()==SAFE&&!r.end(id,true,true)&&
                !r.available(f.batch())&&read(r.save(new CompoundTag())).rescue()==SAFE&&
                before.equals(f.save(new CompoundTag())),"repeat, altered career or abandoned rescue");
        for(int i=0;i<7;i++){
            var t=saved.copy();var row=t.getCompound("runner");
            switch(i){
                case 0->row.remove("x");
                case 1->row.putDouble("z",Double.NaN);
                case 2->row.putDouble("x",5000);
                case 3->row.putString("state","SAFE");
                case 4->row.putString("state","DEAD");
                case 5->t.getCompound("slot3").putFloat("hp",20);
                case 6->row.putInt("bonus",5);
            }
            var broken=read(t);
            check(broken.locked()&&!broken.active()&&!broken.available(f.batch()),"corrupt rescue "+i);
        }
        var late=read(saved);
        check(f.step(at,true,0)&&!late.inService(f)&&late.end(id,false)&&late.rescue()==LOST,"late escort");
        check(f.step(at+ReedFront.MUSTER+ReedFront.BATTLE,false,0)&&
                r.issue(f,WHO,side,f.batch(),new UUID(97,3),new UUID(97,4),gate,gate.add(2,0,0))&&
                !id.equals(r.run())&&r.feet(RUNNER)==null&&r.rescue()==WAITING&&!r.track(id,here),
                "old runner in new detail");
    }
    private static void walk(){
        var trail=new FreeMarchTrail();
        var runner=place(70,2.15);
        for(int d=94;d>=70;d--)trail.mark(place(d,0));
        long joined=trail.latest().sequence();
        check(trail.lead(2,joined,runner)!=null&&
                ReedPatrolMarch.escortStep(trail,2,joined,runner)==null,"retraced old combat path");
        for(int d=69;d>=60;d--)trail.mark(place(d,0));
        var move=ReedPatrolMarch.escortStep(trail,2,joined,runner);
        check(move!=null&&move.sequence()>=joined&&move.feet().x<=runner.x,"missed new path");
        trail.clear();
        check(ReedPatrolMarch.escortStep(trail,2,move.sequence(),runner)==null,"walked a stale route");
    }
    public static void main(String[] args)throws Exception{
        run(1);run(2);walk();
        System.out.println("REED_RESCUE_OK checks="+checks+" reads="+reads+" sides=2 bypass=true old=true");
    }
}
