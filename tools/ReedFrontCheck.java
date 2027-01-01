package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** Compare one gate across remote ticks, real injuries, saves and changes of authority. */
public final class ReedFrontCheck {
    private static final long START=712,WAR=START+3000,END=WAR+1100,NEXT=END+48000,CYCLE=NEXT-START;
    private static final UUID A=new UUID(52,1),B=new UUID(52,2),ZERO=new UUID(0,0);
    private static final int[] SLOTS={0,1,3,5};
    private static int checks,reads,rejected;
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        checks++;
    }
    private static CompoundTag save(ReedFront f){return f.save(new CompoundTag());}
    private static CompoundTag zip(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static ReedFront renew(ReedFront f)throws IOException{
        var after=ReedFront.read(zip(save(f)));
        check(!after.locked()&&!after.isDirty()&&save(after).equals(save(f)),"canonical save");
        return after;
    }
    private static ReedFront start(){
        var f=new ReedFront();
        check(f.step(START,false,0)&&f.isDirty()&&f.batch()!=null&&f.phase()==Phase.STANDOFF,"first tick");
        return f;
    }
    private static ReedFront fight(){
        var f=start();
        check(f.step(WAR,true,0)&&f.phase()==Phase.WAR&&f.remaining(WAR)==1100,"war");
        return f;
    }
    private static void distant()throws IOException{
        var blank=renew(new ReedFront());
        check(blank.phase()==Phase.PEACE&&blank.owner()==1&&blank.batch()==null&&blank.remaining(0)==0,"quiet");
        check(!blank.step(-1,false,0)&&!blank.step(Long.MAX_VALUE,false,0)&&!blank.step(START,false,3)&&
                !blank.join(A,1)&&!blank.wound(1,0)&&!blank.isDirty(),"bad clock and early events");
        var each=start();var sparse=renew(each);var jumped=renew(each);
        UUID first=each.batch();
        check(each.owner()==1&&each.attacker()==2&&each.remaining(START)==3000&&each.remaining(WAR-1)==1,"defenders");
        for(int slot:SLOTS)check(each.hp(slot)==20&&ReedFront.side(slot)==(slot<2?1:2),"melee only");
        for(int slot:new int[]{-1,2,4,6})check(ReedFront.side(slot)==0&&each.hp(slot)==0,"reserved slot");
        check(!each.wound(first,0,0)&&!sparse.step(WAR-1,false,0)&&!sparse.isDirty(),"no injury before war");
        for(long t=START+1;t<=END;t++)each.step(t,false,0);
        check(sparse.step(END,false,1)&&save(sparse).equals(save(each)),"same result even if stale holder");
        var f=renew(each);
        check(f.phase()==Phase.TRUCE&&f.owner()==2&&f.attacker()==2&&f.remaining(END)==48000,"gate lost");
        check(f.hp(0)==0&&f.hp(1)==2&&f.hp(3)==0&&f.hp(5)==18.5f,"surviving ranks stay wounded");
        check(!f.step(END,true,1)&&!f.step(NEXT-1,false,0)&&!f.join(A,2)&&!f.wound(5,0)&&!f.isDirty(),"no replay");
        check(f.step(NEXT,true,0)&&f.phase()==Phase.STANDOFF&&!first.equals(f.batch())&&
                f.owner()==2&&f.attacker()==1,"second campaign");
        for(int slot:SLOTS)check(f.hp(slot)==20,"only next campaign restores ranks");
        check(f.step(WAR+CYCLE,true,0)&&!f.wound(first,0,0),"old scene cannot wound new soldiers");
        for(int i=1;i<=10;i++){
            f.step(END+i*CYCLE,false,0);
            var skipped=renew(jumped);
            skipped.step(END+i*CYCLE,false,0);
            check(f.owner()==(i%2==0?2:1)&&save(skipped).equals(save(f)),"sparse multi-season parity");
        }
        jumped.step(END+1_000_001L*CYCLE,false,0);
        check(renew(jumped).owner()==1,"bounded long absence");
    }
    private static void enlist()throws IOException{
        var f=start();
        check(!f.join(null,1)&&!f.join(ZERO,1)&&!f.join(A,0)&&!f.join(A,3),"invalid volunteers");
        check(f.join(B,2)&&f.join(A,1)&&!f.join(A,1)&&!f.join(A,2)&&f.sideOf(A)==1,"only one banner");
        check(f.withdraw(A)&&!f.withdraw(A)&&!f.withdraw(null)&&f.sideOf(A)==0,"stand down");
        f=renew(f);
        check(f.sideOf(B)==2&&f.sideOf(A)==0&&!f.join(A,2)&&f.join(A,1),"remember former side");
        check(f.step(WAR,true,0)&&f.withdraw(A)&&!f.join(A,2)&&f.join(A,1),"no switching during battle");
        f=renew(f);
        check(f.step(END,true,0)&&f.sideOf(A)==0&&f.sideOf(B)==0&&!f.join(A,1),"terms expire");
        check(f.step(NEXT,false,0)&&f.join(A,2),"free choice next time");
    }
    private static void handoff()throws IOException{
        var f=fight();
        check(!f.wound(4,0)&&!f.wound(null,3,0)&&!f.wound(A,1,0)&&!f.wound(3,Float.NaN)&&
                !f.wound(3,Float.POSITIVE_INFINITY)&&!f.wound(3,-1)&&!f.wound(3,21),"bad health or batch");
        check(f.step(WAR+99,true,0)&&f.wound(f.batch(),3,0)&&!f.wound(3,20)&&!f.wound(3,0),"real casualty");
        f=renew(f);
        check(f.step(WAR+100,false,0)&&f.hp(0)==20&&f.hp(3)==0&&f.hp(5)==20,"left at tick 99");
        check(f.step(WAR+200,false,0)&&f.hp(0)==18&&f.hp(5)==17,"next full remote turn");
        f=renew(f);
        check(!f.step(WAR+200,false,0)&&!f.step(WAR+199,true,0)&&!f.isDirty(),"no double spending");
        check(f.step(WAR+500,true,0)&&f.hp(0)==18&&f.hp(5)==17,"no backfill at scene");
        check(f.wound(5,6.5f)&&!f.wound(5,7),"real health remains authoritative");
        f=renew(f);
        check(f.step(END,false,0)&&f.owner()==1&&f.attacker()==2&&f.hp(3)==0&&f.hp(5)==0&&
                f.hp(0)==12&&f.hp(1)==20,"intervention reverses outcome");
        check(renew(f).remaining(WAR+900)==48000,"remote finishes on exact exchange");
        var quiet=fight();
        for(long t=WAR+1;t<END;t++)quiet.step(t,true,0);
        quiet=renew(quiet);
        check(quiet.step(END,false,0)&&quiet.owner()==1,"tie keeps incumbent");
        for(int slot:SLOTS)check(quiet.hp(slot)==20,"no hidden damage");
    }
    private static void decide()throws IOException{
        for(int holder=0;holder<=2;holder++){
            var f=fight();
            check(f.wound(0,1)&&f.step(END,true,holder)&&renew(f).owner()==(holder==1?1:2),
                    "sole occupier before surviving health");
        }
        for(int defeated=0;defeated<=2;defeated++){
            var f=fight();
            for(int slot:SLOTS)if(defeated==0||ReedFront.side(slot)==defeated)check(f.wound(slot,0),"kill");
            f=renew(f);
            check(f.step(WAR+73,true,defeated)&&f.phase()==Phase.TRUCE&&f.owner()==(defeated==1?2:1),
                    "elimination, including mutual loss");
            f=renew(f);
            check(!f.step(WAR+73,false,0)&&f.remaining(WAR+74)==47999&&!f.isDirty(),"no duplicate settlement");
            check(f.step(WAR+73+48000,false,0)&&f.phase()==Phase.STANDOFF,"early battle, early rematch");
        }
    }
    private static void switches()throws IOException{
        for(int round=0;round<10;round++)for(int offset:new int[]{1,99}){
            long leave=WAR+round*100L+offset,boundary=WAR+(round+1)*100L;
            var dense=fight();
            dense.step(leave,true,0);
            if(round%2==0)dense.wound(5,8);
            var sparse=renew(dense);
            for(long t=leave+1;t<=boundary;t++)dense.step(t,false,0);
            for(int slot:SLOTS)check(dense.hp(slot)==sparse.hp(slot),"partial exchange already observed");
            for(long t=boundary+1;t<=END;t++)dense.step(t,false,0);
            sparse.step(END,false,0);
            check(save(dense).equals(save(renew(sparse))),"same outcome after leaving in round "+round);
        }
    }
    private static void reject(ReedFront f,Consumer<CompoundTag> change)throws IOException{
        CompoundTag t=save(f);change.accept(t);t=zip(t);
        var broken=ReedFront.read(t);
        check(broken.locked()&&!broken.step(NEXT,false,0)&&!broken.join(A,1)&&!broken.wound(0,0)&&
                !broken.isDirty()&&broken.batch()==null&&broken.hp(1)==0&&save(broken).equals(t),"preserve bad data "+t);
        save(broken).remove("v");
        check(save(broken).equals(t),"defensive copy");
        rejected++;
    }
    private static void malformed()throws IOException{
        var f=start();f.join(A,1);
        reject(f,t->t.putInt("v",2));
        reject(f,t->t.remove("phase"));
        reject(f,t->t.putUUID("world",ZERO));
        reject(f,t->t.putUUID("batch",A));
        reject(f,t->t.putLong("opened",Long.MAX_VALUE));
        reject(f,t->t.putInt("attacker",3));
        reject(f,t->t.putFloat("hp5",0));
        reject(f,t->t.getList("volunteers",Tag.TAG_COMPOUND).getCompound(0).putInt("side",0));
        reject(f,t->{var rows=t.getList("volunteers",Tag.TAG_COMPOUND);rows.add(rows.getCompound(0).copy());});
        f.step(WAR,false,0);
        reject(f,t->t.putInt("rounds",11));
        reject(f,t->t.putInt("hp0",20));
        reject(f,t->t.remove("hp3"));
        reject(f,t->t.putFloat("hp1",Float.NaN));
        reject(f,t->t.putFloat("hp1",-1));
        reject(f,t->t.putFloat("hp5",21));
        f.step(END,false,0);
        reject(f,t->t.putInt("owner",1));
        reject(f,t->t.putLong("tick",END+1));
        reject(f,t->t.putInt("rounds",9));
        reject(f,t->t.putInt("held",3));
        reject(f,t->t.putBoolean("observed",true));
    }
    private static void survey(){
        var c=ReedGate.center();
        var site=Atlas.graph.places.stream().filter(v->v.x()==c.getX()&&v.z()==c.getZ()).findFirst().orElseThrow();
        check(site.turn()==2&&WaysidePlan.kind(site)==WaysidePlan.Kind.TOLL,"north-facing gate");
        check(c.getY()==Atlas.at(1109,80).y()+1&&Math.abs(site.footX()-1110)<=1&&
                Math.abs(site.footZ()-41)<=1,"changed gate floor or turn");
        check(ReedGate.post(1).equals(c.offset(-3,1,-4))&&ReedGate.post(2).equals(c.offset(3,1,-4)),"two stone piers");
        for(int owner=1;owner<=2;owner++)for(int slot:SLOTS){
            var at=ReedGate.muster(slot,owner);
            check(ReedGate.inside(at)&&!ReedGate.occupies(at)&&at.y==c.getY(),"initial positions");
            check((at.z>c.getZ()-5)==(ReedFront.side(slot)==owner),"holder defends from courtyard");
            for(int other:SLOTS)if(slot!=other)
                check(at.distanceToSqr(ReedGate.muster(other,owner))>2,"distinct footing");
        }
        var arch=Vec3.atBottomCenterOf(c.north(5));
        check(ReedGate.occupies(arch)&&!ReedGate.occupies(arch.add(0,2,0))&&
                !ReedGate.occupies(arch.add(3,0,0))&&!ReedGate.inside(null),"arch but not its roof");
        System.out.printf("REED_GATE_SITE center=%s junction=(%d,%d) red=%s bay=%s%n",
                c,site.footX(),site.footZ(),ReedGate.post(1),ReedGate.post(2));
    }
    private static void supplies()throws IOException{
        var f=start();var id=f.batch();
        check(f.supplied()==0&&!f.supply(null,1)&&!f.supply(B,1)&&!f.supply(id,3)&&!f.supply(id,0),"unknown delivery");
        check(f.supply(id,1)&&f.supplied()==1&&f.hp(0)==20&&f.hp(1)==20,"defender supplied");
        f=renew(f);
        check(!f.supply(id,1)&&!f.supply(id,2)&&!f.isDirty()&&f.supplied()==1,"re-entry never replenishes");
        check(f.incoming(0,4)==3&&f.incoming(1,4)==3&&f.incoming(3,4)==4&&f.incoming(5,4)==4,"benefit by regiment");
        var slow=renew(f);
        for(long t=START+1;t<=END;t++)slow.step(t,false,0);
        check(f.step(END,false,0)&&f.phase()==Phase.TRUCE&&f.owner()==1&&f.hp(1)==15.5f&&f.hp(5)==15.5f&&
                save(slow).equals(save(f)),"food evens the battle at a distance");
        f=renew(f);
        check(f.step(NEXT,false,0)&&f.supplied()==0&&!f.supply(id,2)&&f.incoming(1,4)==4,"no permanent benefit");
        check(f.supply(f.batch(),2)&&f.incoming(5,4)==3&&f.incoming(0,4)==4,"other regiment");
        check(f.step(NEXT+ReedFront.MUSTER,true,0)&&f.wound(f.batch(),5,9)&&renew(f).hp(5)==9,"no healing on reload");
        f=fight();
        check(!f.supply(f.batch(),1)&&f.supplied()==0,"too late to supply");
        reject(start(),t->t.putInt("supplied",-1));
        reject(start(),t->t.putInt("supplied",3));
        reject(start(),t->t.putLong("supplied",1));
    }
    private static void contact()throws IOException{
        var f=start();var id=f.batch();
        check(f.join(A,1)&&f.join(B,2)&&!f.opposing(id,0,3)&&!f.opposing(id,0,B),"no violence in the muster");
        f.step(WAR,true,0);
        check(!f.opposing(null,1,5)&&!f.opposing(A,0,3)&&!f.opposing(id,0,4)&&
                !f.opposing(id,0,(UUID)null)&&!f.opposing(id,5,new UUID(55,7)),"neither other fights nor bystanders");
        for(int slot:SLOTS){
            int team=ReedFront.side(slot);
            check(f.opposing(id,slot,B)==(team==1)&&f.opposing(id,slot,A)==(team==2),"volunteer allegiance");
            for(int other:SLOTS)
                check(f.opposing(id,slot,other)==(team!=ReedFront.side(other)),"no friendly fire");
        }
        check(f.withdraw(B)&&!f.opposing(id,0,B)&&!f.opposing(id,3,B)&&renew(f).allegiance(B)==-2,
                "withdrawal respected in both directions");
        var at=ReedGate.muster(3,1);
        var bar=new RoadReserve(id,3);bar.raise();
        f.remember(A,3,at,bar);f.remember(id,3,at.add(0,30,0),bar);
        check(f.last(3)==null&&f.effort(3)==null,"reject foreign and remote scene");
        f.remember(id,3,at,bar);
        f=renew(f);
        check(at.equals(f.last(3))&&!f.effort(3).canRaise()&&f.hp(3)==20,"position and shield fatigue survive");
        reject(f,t->t.getCompound("post3").putDouble("x",Double.NaN));
        reject(f,t->t.getCompound("post3").putDouble("y",0));
        reject(f,t->t.getCompound("post3").putLongArray("effort",new long[0]));
        reject(f,t->t.putFloat("hp3",0));
        check(f.wound(id,3,0)&&f.last(3)==null&&f.effort(3)==null&&!f.opposing(id,3,0)&&
                !f.opposing(id,3,A)&&renew(f).last(3)==null,"fallen soldier never returns");
    }
    public static void main(String[] args)throws IOException{
        distant();enlist();handoff();switches();decide();malformed();survey();supplies();contact();
        System.out.printf("REED_FRONT_OK checks=%d compressed=%d rejected=%d%n",checks,reads,rejected);
    }
}
