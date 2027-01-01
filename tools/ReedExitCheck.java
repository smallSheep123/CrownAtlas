package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedPatrol.*;
import static cn.crownatlas.ReedPatrol.Rescue.*;

/** Exercise both issued details and both banners without staging a kill. */
public final class ReedExitCheck {
    private static final UUID WHO=new UUID(192,1),OTHER=new UUID(192,2),
            FIRST=new UUID(192,3),LAST=new UUID(192,4),COURIER=new UUID(192,5);
    private static final long ASK=6500;
    private static int checks,reads,blocked;
    private static void expect(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static Vec3 road(int d,double dz){
        var p=CoachMotion.route(3,158).at(3,d);
        return new Vec3(p.x(),Atlas.at((int)p.x(),(int)(p.z()+dz)).y()+1,p.z()+dz);
    }
    private static ReedPatrol disk(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);
        var p=ReedPatrol.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        expect(!p.isDirty()&&p.save(new CompoundTag()).equals(t),"rewrite on load");
        reads++;return p;
    }
    private static ReedPatrol disk(ReedPatrol p)throws IOException{return disk(p.save(new CompoundTag()));}
    private static void run(int side,boolean bow)throws IOException{
        var f=PatrolOrderFixture.prior(WHO,side,300);
        expect(f.step(300+ReedFront.MUSTER+ReedFront.BATTLE,false,0),"no truce");
        var original=f.save(new CompoundTag());
        var r=new ReedPatrol();
        var gate=Vec3.atBottomCenterOf(ReedGate.center());
        expect(r.issue(f,WHO,side,f.batch(),FIRST,LAST,gate,gate.add(2,0,0),bow),"no patrol");
        var run=r.run();
        var runner=road(70,2.15);var bandit=road(80,.7);var p=road(68,1.95);
        var question=new ReedExit.Offer(run,COURIER,81,p,ASK);
        expect(r.track(run,runner)&&!ReedExit.covered(r,WHO,p),"no sentry");
        expect(r.remember(run,BANDIT,bandit,20,r.reserve(BANDIT))&&!ReedExit.covered(r,WHO,p),"absent guards");
        expect(r.remember(run,0,road(65,1.75),20,r.reserve(0))&&
                r.remember(run,1,road(bow?61:63,1.6),20,r.reserve(1)),"no returning file");
        if(bow)expect(r.shot(run,1,1),"spent arrow");
        if(side==1)expect(r.notice(run),"already seen");
        expect(!r.help(run,WHO,p)&&ReedExit.covered(r,WHO,p)&&!ReedExit.covered(r,OTHER,p)&&
                !ReedExit.covered(r,WHO,runner)&&!ReedExit.covered(r,WHO,runner.add(1,0,0))&&
                !ReedExit.covered(r,WHO,road(65,0)),"wrong approach");
        var before=r.save(new CompoundTag());
        expect(!r.extract(null,WHO,COURIER,81,p,ASK+8)&&!r.extract(question,OTHER,COURIER,81,p,ASK+8)&&
                !r.extract(question,WHO,OTHER,81,p,ASK+8)&&!r.extract(question,WHO,COURIER,80,p,ASK+8)&&
                !r.extract(question,WHO,COURIER,81,p.add(.1,0,1.5),ASK+8)&&
                !r.extract(question,WHO,COURIER,81,p,ASK+7)&&!r.extract(question,WHO,COURIER,81,p,ASK+201)&&
                r.save(new CompoundTag()).equals(before),"mistaken or stale consent");
        var approach=disk(before);
        expect(approach.remember(run,BANDIT,road(77,.7),20,approach.reserve(BANDIT))&&
                !approach.extract(question,WHO,COURIER,81,p,ASK+9),"sentry in pursuit");
        var post=disk(before);
        var middle=road(63,0);var gap=ReedPatrolMarch.across(middle);
        expect(post.direct(f,run,WHO,0,new ReedOrder(middle.subtract(gap),middle.add(gap)))&&
                !post.extract(question,WHO,COURIER,81,p,ASK+9),"abandoned watch");
        for(int i=0;i<2;i++){
            var lost=disk(before);
            expect(lost.remember(run,i,lost.feet(i),i==0?4:0,lost.reserve(i))&&
                    !lost.extract(question,WHO,COURIER,81,p,ASK+8),"not enough fit men");
        }
        var decline=disk(before);
        expect(decline.end(run,true)&&decline.rescue()==PASSED&&!decline.west(),"declined rescue");
        var direct=disk(before);
        expect(direct.remember(run,BANDIT,bandit,0,direct.reserve(BANDIT))&&direct.help(run,WHO,p)&&
                !direct.west()&&!disk(direct).locked(),"original rescue after combat");
        expect(r.extract(question,WHO,COURIER,81,p,ASK+(bow?8:200))&&
                !r.extract(question,WHO,COURIER,81,p,ASK+201)&&!r.help(run,WHO,p),"single pickup");
        r=disk(r);
        expect(r.west()&&r.helping()&&r.inService(f)&&r.hp(BANDIT)==20&&r.spent()==(bow?1:-1),"changed escort");
        var late=disk(r);
        expect(late.remember(run,BANDIT,bandit,0,late.reserve(BANDIT))&&!late.help(run,WHO,p)&&
                late.end(run,true,true)&&disk(late).rescue()==LOST,"early recall after fight");
        var lost=disk(r);
        expect(lost.end(run,false)&&disk(lost).rescue()==LOST&&lost.hp(BANDIT)==20,"recall without a kill");
        for(int d=69;d>=6;d--)expect(r.track(run,road(d,0)),"route");
        expect(r.end(run,true,true)&&r.rescue()==SAFE&&!r.available(f.batch())&&!r.end(run,true)&&
                !r.issue(f,WHO,side,f.batch(),FIRST,LAST,gate,gate.add(2,0,0),bow),"repeated rescue");
        r=disk(r);
        expect(!r.locked()&&r.west()&&r.rescue()==SAFE&&r.hp(BANDIT)==20&&r.view(f.batch(),WHO,side).living()==2&&
                f.save(new CompoundTag()).equals(original),"changed officer, casualty, or handover");
        for(int i=0;i<5;i++){
            var bad=i==0?before.copy():r.save(new CompoundTag());var row=bad.getCompound("runner");
            switch(i){
                case 0->row.putBoolean("west",true);
                case 1->row.remove("west");
                case 2->row.putString("state","PASSED");
                case 3->row.putDouble("x",runner.x);
                case 4->{var b=bad.getCompound("slot3");b.remove("x");b.remove("y");b.remove("z");}
            }
            expect(disk(bad).locked(),"corrupt rescue "+i);blocked++;
        }
        expect(f.step(300+ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST,false,0)&&
                f.step(300+2*(ReedFront.MUSTER+ReedFront.BATTLE)+ReedFront.REST,false,0)&&
                r.issue(f,WHO,side,f.batch(),FIRST,LAST,gate,gate.add(2,0,0),bow)&&!r.west()&&
                !run.equals(r.run())&&!r.extract(question,WHO,COURIER,81,p,ASK+9),"reused patrol");
    }
    public static void main(String[] args)throws IOException{
        for(int side=1;side<=2;side++){run(side,false);run(side,true);}
        System.out.println("REED_EXIT_OK checks="+checks+" compressed="+reads+" blocked="+blocked+
                " sides=2 details=2 original=true");
    }
}
