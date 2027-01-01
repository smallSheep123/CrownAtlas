package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.io.*;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandFront.*;

/** Legal paid wins only. Compare the same formation before and after a
 * signal, reloading on either side of an enemy decision. */
public final class SandFlankCheck {
    private static final UUID A=new UUID(100,1),B=new UUID(100,2);
    private static int checks,reloads,rejected;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(SandFront f){return f.save(new CompoundTag());}
    private static SandFront reload(SandFront f)throws IOException{
        var tag=save(f);
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,bytes);
        var g=SandFront.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!g.locked()&&!g.isDirty()&&tag.equals(save(g)),"noncanonical field");
        reloads++;return g;
    }
    private static void reject(SandFront field,Consumer<CompoundTag> corrupt){
        var t=save(field);corrupt.accept(t);
        var bad=SandFront.read(t);
        check(bad.locked()&&!bad.isDirty()&&bad.reserve.flank()==null&&!bad.step(80000,true,0)&&
                save(bad).equals(t),"altered or usable invalid campaign");
        rejected++;
    }
    private static int first(int side){return side==1?1:5;}
    private static SandFront muster(int side,VoyageBook b)throws IOException{
        var f=new SandFront();
        check(f.step(10,true,0)&&f.join(A,side)&&!f.reserve.eligible(b,A,side,10),"first enlistment");
        long battle=f.opened()+MUSTER,end=battle+BATTLE;
        int enemy=side==1?3:0;
        check(f.step(battle,true,0)&&f.wound(f.batch(),enemy,12)&&
                b.wages.witness(b,f,A,f.batch(),enemy,20,12,battle)&&f.step(end,true,side),"real victory");
        check(b.wages.collect(b,f,A,side,end,b.wages.quote(b,f,A,side,end)),"paid receipt");
        check(save(f).getInt("v")==1,"changed first field");
        f=reload(f);
        check(f.step(end+REST,true,0)&&f.join(A,side)&&f.join(B,side)&&
                !f.reserve.propose(b,B,f.batch(),side,f.tick(),true)&&
                f.reserve.propose(b,A,f.batch(),side,f.tick(),true),"no grant to a visiting volunteer");
        check(save(f).getInt("v")==2&&!f.reserve.flank(A,f.batch(),side,f.tick()),"early order");
        check(f.step(f.opened()+MUSTER,true,0),"second war");
        f.step(f.tick()+168,true,0);
        return reload(f);
    }
    private static void authority(int side)throws IOException{
        var b=new VoyageBook();var f=muster(side,b);
        var old=save(f);var cash=b.coins(A);var id=f.batch();long at=f.tick()+170;
        check(f.reserve.canFlank(A,side,at)&&!f.reserve.flank(B,id,side,at)&&
                !f.reserve.flank(A,B,side,at)&&!f.reserve.flank(A,id,3-side,at)&&
                !f.reserve.flank(A,id,side,at-100)&&!f.reserve.flank(A,id,side,at+100)&&
                !f.reserve.flank(A,id,side,f.tick()+400)&&old.equals(save(f)),"wrong issuer, side or time");
        var thin=reload(f);
        check(thin.wound(id,first(side),0)&&!thin.reserve.flank(A,id,side,at)&&
                thin.reserve.release(A,id,side,at),"one remaining soldier can advance normally");
        var bare=reload(f);
        for(int i=0;i<LIMIT;i++)if(bow(i)&&side(i)!=side)bare.wound(id,i,0);
        check(!bare.reserve.flank(A,id,side,at)&&bare.reserve.release(A,id,side,at),"no enemy archer");
        var straight=reload(f);
        check(straight.reserve.release(A,id,side,at)&&!straight.reserve.flank(A,id,side,at+1)&&
                save(straight).getInt("v")==2,"normal signal changed");
        var timed=reload(f);
        check(!timed.reserve.holding(first(side),timed.tick()+400)&&timed.reserve.flank()==null,"automatic detour");
        check(f.reserve.flank(A,id,side,at)&&!f.reserve.release(A,id,side,at)&&!f.reserve.flank(A,id,side,at)&&
                save(f).getInt("v")==3,"one order");
        f=reload(f);
        var plan=f.reserve.flank();
        check(plan!=null&&plan.wing(first(side))&&plan.wing(first(side)+6)&&!plan.wing(first(side)+12)&&
                !plan.active(f,at-1)&&!plan.pending(at+21)&&!plan.active(f,at+420),"mismatched file or time");
        var open=reload(f);
        open.step(at+50,true,0);
        open.reserve.flank().decide(open,at+50,i->false);
        open=reload(open);
        open.reserve.flank().decide(open,at+60,i->true);
        check(open.reserve.flank().guard(at+60)==-1,"rerolled a pinned defence");
        int guard=first(3-side);
        f.step(at+55,true,0);
        plan.decide(f,at+55,i->i==guard);
        check(plan.guard(at+54)<0&&plan.guard(at+55)==guard&&plan.focus(f,guard,at+55,-1)==first(side)&&
                plan.focus(f,first(side),at+55,-1)==guard&&plan.bowTarget(plan.focus(f,first(side)+6,at+55,-1)),
                "one pinned soldier and one raider");
        reject(f,t->t.putInt("v",2));
        reject(f,t->t.getCompound("reserve").remove("west"));
        reject(f,t->t.getCompound("reserve").putLong("sent",-1));
        reject(f,t->t.getCompound("reserve").getCompound("west").putInt("screen",first(side)));
        reject(f,t->t.getCompound("reserve").getCompound("west").putInt("screen",24));
        reject(f,t->t.getCompound("reserve").getCompound("west").putLong("decided",at+21));
        reject(f,t->t.getCompound("reserve").getCompound("west").putLong("decided",at+200));
        reject(f,t->t.getCompound("reserve").getCompound("west").putBoolean("extra",true));
        f=reload(f);
        check(f.wound(id,guard,0)&&f.reserve.flank().guard(at+60)==guard&&
                f.reserve.flank().bowTarget(f.reserve.flank().focus(f,first(side),at+60,-1)),"dead guard reappeared");
        check(f.step(f.tick()+BATTLE,true,side)&&f.phase()==Phase.TRUCE&&f.reserve.flank()==null&&
                save(f).getInt("v")==2&&b.coins(A)==cash&&!b.wages.earned(A,id,side)&&
                b.wages.quote(b,f,A,side,f.tick())==null,"order gave wages or outlived battle");
        f=reload(f);
        check(f.step(f.tick()+REST,true,0)&&f.allegiance(A)==0&&f.reserve.side()==0,"inherited authority");
    }
    private static void remote(int side)throws IOException{
        var f=muster(side,new VoyageBook());
        long war=f.tick(),sent=war+170;
        var normal=reload(f);
        check(normal.reserve.release(A,f.batch(),side,sent)&&f.reserve.flank(A,f.batch(),side,sent),"paired orders");
        var jump=reload(f);var sequence=reload(f);
        f.step(war+300,false,0);normal.step(war+300,false,0);
        float hp=0,control=0;int shifted=0;
        for(int i=0;i<LIMIT;i++){
            hp+=f.hp(i);control+=normal.hp(i);
            if(f.hp(i)!=normal.hp(i))shifted++;
            check(f.spent(i)==normal.spent(i)&&f.last(i)==null&&f.scene.fighter(i)==null,"extra bow or body");
        }
        check(hp==control&&shifted>0&&f.reserve.flank().decision()==war+200,"expected changed targets only");
        for(int step=2;step<=12;step++){
            sequence.step(war+100*step,false,0);
            sequence=reload(sequence);
        }
        jump.step(war+1200,false,0);
        check(save(jump).equals(save(sequence)),"catch-up diverged");
        sequence.step(war+BATTLE,false,0);
        jump.step(war+BATTLE,false,0);
        check(save(jump).equals(save(sequence))&&jump.phase()==Phase.TRUCE&&jump.reserve.flank()==null,
                "different end or duplicate action");
    }
    private static void geometry(int side){
        var hem=SandColors.hem(side);var dest=Vec3.atCenterOf(hem);
        check(SandColors.flagBlocks(hem)&&SandColors.at(hem)==0,"changed old pole");
        for(double eyeHeight:new double[]{1.62,1.27}){
            var eye=SandField.watch().add(0,eyeHeight,0);var entry=eye.lerp(dest,1-.5/Math.abs(eye.z-dest.z));
            check(eye.distanceTo(dest)<5&&eye.distanceTo(entry)<4.5&&entry.x>hem.getX()&&
                    entry.y>hem.getY()&&entry.y<hem.getY()+1,"unreachable banner");
        }
        var offer=new SandColors.Offer(A,side,side,false,2,100);
        check(offer.matches(A,side,side,false,2,120)&&!offer.matches(A,side,side,true,2,120)&&
                !offer.matches(A,side,side,false,0,120)&&!offer.matches(A,side,side,false,2,461),"stale or wrong choice");
        var plan=new SandFlank(side,200);
        for(int i:new int[]{first(side),first(side)+6}){
            var feet=SandField.post(i);double west=0;
            for(int tick=0;tick<400&&!plan.canPursue(i,feet);tick++){
                var goal=plan.route(i,feet);var motion=goal.subtract(feet).multiply(1,0,1).normalize().scale(.11);
                feet=feet.add(motion);
                check(SandField.inside(feet)&&feet.x>11750&&feet.x<11765,"escaped formation");
                west=Math.max(west,SandField.post(i).x-feet.x);
            }
            check(west>5&&plan.exposed(feet)&&plan.canPursue(i,feet),"no actual turn");
        }
    }
    public static void main(String[] args)throws IOException{
        for(int side:new int[]{1,2}){geometry(side);authority(side);remote(side);}
        System.out.println("SAND_FLANK_OK checks="+checks+" reloads="+reloads+" rejected="+rejected+
                " flags=2 slots=24 bodies=0 bonus=0");
    }
}
