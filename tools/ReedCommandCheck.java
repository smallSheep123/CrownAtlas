package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedService.Rank.*;

/** A rank requires a new victory after promotion. A tactical order never
 * substitutes for a fight, a new soldier, free ammunition or a stat buff. */
public final class ReedCommandCheck {
    private static final UUID A=new UUID(66,1),B=new UUID(66,2),WEST=new UUID(66,3),EAST=new UUID(66,4);
    private static final long START=600,CYCLE=ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST,
            THIRD=START+2*CYCLE,WAR=THIRD+ReedFront.MUSTER,END=WAR+ReedFront.BATTLE;
    private static int checks,loads,rejected;
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        checks++;
    }
    private static CompoundTag save(ReedFront f){return f.save(new CompoundTag());}
    private static ReedFront load(CompoundTag original)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(original,out);
        var f=ReedFront.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!f.isDirty()&&save(f).equals(original),"noncanonical history");
        loads++;
        return f;
    }
    private static ReedFront reload(ReedFront f)throws IOException{
        var g=load(save(f));check(!g.locked(),"career locked");return g;
    }
    private static CompoundTag row(CompoundTag t){return t.getList("service",Tag.TAG_COMPOUND).getCompound(0);}
    private static void reject(ReedFront f,Consumer<CompoundTag> action)throws IOException{
        var t=save(f);
        action.accept(t);
        var g=load(t);
        check(g.locked()&&!g.commission(A,1)&&!g.step(WAR,true,1)&&!g.mayOrder(A,g.batch(),1,THIRD),
                "accepted malformed command");
        rejected++;
    }
    private static ReedGateDesk.Page page(ReedFront f,int side,long now){
        var before=save(f);
        var desk=new ReedGateDesk.Page(10L,7L,f.batch(),f.phase(),side,f.owner(),f.attacker(),f.red(),f.bay(),
                f.allegiance(A),f.supplied(),3,(int)f.remaining(now),true,ReedGateDesk.Notice.NONE,
                f.service(A,side),f.bows(),f.arrows(1),f.arrows(2),new ReedPay.View(0,ReedPay.AWARD,6),null,false);
        var bytes=new FriendlyByteBuf(Unpooled.buffer());
        try{
            desk.write(bytes);
            var after=ReedGateDesk.Page.read(bytes);
            check(!bytes.isReadable()&&before.equals(save(f))&&desk.equals(after),"preview changed field");
            return after;
        }finally{bytes.release();}
    }
    private static void fight(ReedFront f,long at,int side,int owner){
        int foe=ReedCommand.east(3-side);
        long war=at+ReedFront.MUSTER;
        check(f.join(A,side)&&!f.mayOrder(A,f.batch(),side,at),"not commissioned");
        check(f.step(war,true,0)&&f.witness(A,f.batch(),foe,20,18)&&f.wound(foe,18)&&
                !f.witness(A,f.batch(),foe,18,17),"one contacted opponent");
        check(!f.commission(A,side)&&f.step(war+ReedFront.BATTLE,true,owner)&&
                f.owner()==owner&&f.phase()==Phase.TRUCE,"battle completed");
    }
    private static ReedFront regular(int side)throws IOException{
        var f=new ReedFront();
        check(f.step(START,true,0)&&f.join(A,side)&&!f.mayOrder(A,f.batch(),side,START)&&
                f.withdraw(A)&&f.enlist(A,side),"civilians have no public army");
        fight(f,START,side,side);
        check(f.promote(A,side)&&!f.commission(A,side)&&f.service(A,side).rank()==REGULAR,
                "first victory is not command");
        check(f.step(START+CYCLE,true,0),"second campaign");
        return reload(f);
    }
    private static ReedFront awarded(int side)throws IOException{
        var f=regular(side);
        fight(f,START+CYCLE,side,side);
        var page=page(f,side,THIRD-2);
        check(page.service().rank()==REGULAR&&page.service().merit()==2&&
                page.permits(ReedGateDesk.Action.CAPTAIN)&&!page(f,3-side,THIRD-2).permits(ReedGateDesk.Action.CAPTAIN),
                "only this country offers a commission");
        check(!f.commission(B,side)&&!f.commission(A,3-side)&&reload(f).service(A,side).rank()==REGULAR,
                "no inferred acceptance");
        return f;
    }
    private static ReedFront captain(int side)throws IOException{
        var f=awarded(side);
        check(f.commission(A,side)&&!f.commission(A,side)&&f.service(A,side).rank()==CAPTAIN,
                "personal promotion only once");
        check(Waystation.quote(3,158,f,A,THIRD-1)==1&&Waystation.quote(158,3,f,A,THIRD-1)==1,
                "regular's fare retained");
        f=reload(f);
        check(f.step(THIRD,true,0)&&!f.mayOrder(A,f.batch(),side,THIRD)&&f.orderSide()==0,
                "no automatic enlistment in a battle");
        return f;
    }
    private static void battle(int side,boolean bowsFirst)throws IOException{
        var f=captain(side);
        int enemy=3-side;
        var id=f.batch();
        check(!f.join(A,enemy)&&f.join(A,side)&&!f.mayOrder(A,B,side,THIRD)&&!f.mayOrder(B,id,side,THIRD)&&
                !f.mayOrder(A,id,enemy,THIRD)&&!f.mayOrder(A,id,side,THIRD-1),"wrong post or offer");
        check(f.mayOrder(A,id,side,WAR-100)&&!f.mayOrder(A,id,side,WAR-99),"formation time");
        check(page(f,side,THIRD).mayCall()&&page(f,side,THIRD).permits(ReedGateDesk.Action.WEST)&&
                !page(f,enemy,THIRD).permits(ReedGateDesk.Action.WEST)&&
                !page(f,side,WAR-99).permits(ReedGateDesk.Action.WEST),"desk and server agree");
        check(!f.massWest(A,id,side,THIRD,null,EAST)&&!f.massWest(A,id,side,THIRD,WEST,WEST)&&
                !f.massWest(A,id,side,THIRD,A,EAST)&&f.orderSide()==0,"invalid public pair");
        if(bowsFirst)check(f.callBows(A,id,side,THIRD),"captain retains archer request");
        check(f.supply(id,enemy),"independent supply");
        int n=f.red();
        var regular=reload(f);
        check(f.massWest(A,id,side,THIRD,WEST,EAST)&&f.orderSide()==side&&f.red()==n&&f.bay()==n&&
                f.supplied()==enemy&&f.service(A,side).merit()==2&&save(f).getInt("v")==4,
                "order has no financial, rank or roster effect");
        f=reload(f);
        check(!f.massWest(A,id,side,THIRD,WEST,EAST)&&!page(f,side,THIRD).permits(ReedGateDesk.Action.WEST)&&
                !f.mayOrder(A,id,side,THIRD)&&!f.commission(A,side),"no second order");
        reject(f,t->t.putUUID("commander",B));
        reject(f,t->row(t).putBoolean("captain",false));
        reject(f,t->row(t).putUUID("regularWin",B));
        reject(f,t->row(t).remove("regularWin"));
        reject(f,t->t.remove("volunteers"));
        reject(f,t->t.putInt("v",3));
        check(f.withdraw(A)&&!f.join(A,enemy)&&reload(f).orderSide()==side,"order survives standing down");
        if(!bowsFirst){
            check(f.join(A,side)&&f.callBows(A,id,side,THIRD+40)&&f.withdraw(A)&&
                    regular.callBows(A,id,side,THIRD+40),"archers before or after command");
        }
        check(regular.withdraw(A)&&f.step(WAR,true,0)&&f.priority(ReedCommand.west(side),WAR)==ReedCommand.west(enemy)&&
                f.priority(ReedCommand.east(side),WAR+119)==ReedCommand.west(enemy)&&
                f.priority(ReedCommand.east(side),WAR+120)==-1,"opening window ends on time");
        f=reload(f);
        check(f.priority(ReedCommand.east(enemy),WAR)==-1&&f.priority(2,WAR)==-1&&
                f.priority(4,WAR)==-1&&f.priority(ReedCommand.east(side),WAR-1)==-1,"enemy and bowmen unchanged");
        var casualty=reload(f);
        check(casualty.wound(ReedCommand.west(enemy),0)&&casualty.priority(ReedCommand.west(side),WAR+20)<0,
                "no phantom enemy");
        casualty=reload(f);
        check(casualty.wound(ReedCommand.east(side),0)&&casualty.priority(ReedCommand.west(side),WAR+20)<0,
                "no imaginary partner");
        check(regular.step(WAR,true,0)&&f.step(END,false,0)&&regular.step(END,false,0)&&
                save(regular).equals(save(f))&&f.orderSide()==0,"no free distant damage, order cleared");
        check(f.step(THIRD+CYCLE,true,0)&&f.join(A,side)&&f.mayOrder(A,f.batch(),side,THIRD+CYCLE),
                "fresh decision next time");
    }
    private static void careers()throws IOException{
        var f=regular(1);
        fight(f,START+CYCLE,1,2);
        check(f.service(A,1).merit()==1&&!f.commission(A,1),"lost battle");
        var t=save(awarded(1));row(t).remove("captain");row(t).remove("regularWin");row(t).putInt("v",2);
        f=load(t);
        check(!f.locked()&&!f.commission(A,1)&&f.service(A,1).rank()==REGULAR&&
                f.service(A,1).merit()==2,"unknown historical rank, no command");
        check(f.step(THIRD,true,0),"return from old save");
        fight(f,THIRD,1,1);
        check(f.commission(A,1)&&f.retire(A,1)&&f.service(A,1).rank()==RETIRED&&
                f.step(THIRD+CYCLE,true,0)&&f.join(A,1)&&!f.mayOrder(A,f.batch(),1,THIRD+CYCLE),"retired soldier");
        f=new ReedFront();
        check(f.step(START,true,0)&&f.enlist(A,1),"recruit career");
        fight(f,START,1,1);
        check(f.step(START+CYCLE,true,0),"second recruit fight");
        fight(f,START+CYCLE,1,1);
        check(f.promote(A,1)&&!f.commission(A,1),"two recruit wins do not establish a regular's victory");
        f=captain(1);
        long major=THIRD+CYCLE;
        check(f.step(major,true,0)&&f.summon(A,f.batch(),1,major)&&
                f.reply(A,f.batch(),1,major,ReedGateDesk.Action.DECLINE),"explicit refusal");
        for(long t0=major+1;t0<=major+ReedFront.MUSTER;t0++)f.observeDuty(A,t0,true);
        check(f.step(major+ReedFront.MUSTER,true,0)&&f.muster(A).held(),"benefits held");
        long next=major+CYCLE;
        check(f.step(next,true,0)&&f.join(A,1)&&!f.mayOrder(A,f.batch(),1,next)&&!f.canCall(A,f.batch(),1,next)&&
                !page(f,1,next).permits(ReedGateDesk.Action.WEST)&&f.service(A,1).rank()==CAPTAIN,"suspension");
        check(f.reply(A,f.batch(),1,next,ReedGateDesk.Action.REVIEW)&&f.mayOrder(A,f.batch(),1,next),
                "review restores original rank and authority");
    }
    private static void geometry(){
        var arch=Vec3.atBottomCenterOf(ReedGate.center().north(5));
        for(int owner=1;owner<=2;owner++)for(int side=1;side<=2;side++){
            int a=ReedCommand.west(side),b=ReedCommand.east(side);
            check(ReedGate.muster(a,owner).x<arch.x&&ReedGate.muster(b,owner).x>arch.x,
                    "order follows the physical west file on both banners");
            var lead=ReedCommand.target(a,owner,side);var rear=ReedCommand.target(b,owner,side);
            check(lead.x<arch.x&&rear.x<arch.x&&lead.z!=rear.z&&
                    (lead.z>arch.z)==(side==owner)&&(rear.z>arch.z)==(side==owner)&&
                    ReedCommand.separated(lead,ReedGate.muster(b,owner),rear),"file direction and clearance");
            check(!ReedCommand.separated(lead,lead,lead)&&!ReedCommand.separated(lead,lead.add(0,0,3),lead.add(0,0,-3)),
                    "occupied crossing");
            for(int slot=0;slot<6;slot++){
                var initial=ReedGate.muster(slot,owner);
                var chosen=ReedCommand.target(slot,owner,side);
                check(initial.equals(ReedCommand.target(slot,owner,0)),"ordinary posts");
                if(a!=slot&&b!=slot){check(initial.equals(chosen),"archer or opponent moved");continue;}
                var path=chosen.subtract(initial);
                for(int i=0;i<=20;i++){
                    var point=initial.add(path.scale(i/20.));
                    check(ReedGate.inside(point)&&point.distanceToSqr(arch.add(0,0,1))>1.2*1.2&&
                            point.distanceToSqr(arch.add(-3,0,1))>1.2*1.2&&point.distanceToSqr(arch.add(3,0,1))>1.2*1.2,
                            "rally blocks post or viewer");
                    for(int other=0;other<6;other++){
                        if(other==slot)continue;
                        var fixed=other==a?lead:ReedGate.muster(other,owner);
                        check(point.distanceToSqr(fixed)>.85*.85,"intersecting march paths");
                    }
                }
            }
        }
        check(ReedCommand.prefer(25,31)&&!ReedCommand.prefer(6,12)&&!ReedCommand.prefer(15,40),
                "priority beats a distant tie, never a melee threat");
    }
    private static void language()throws IOException{
        for(String locale:new String[]{"zh_cn","en_us"}){
            String resource="/assets/crownatlas/lang/"+locale+".json";
            try(var reader=new InputStreamReader(ReedCommandCheck.class.getResourceAsStream(resource),StandardCharsets.UTF_8)){
                var lang=JsonParser.parseReader(reader).getAsJsonObject();
                for(String key:"captain apply ready ask line west preview set late blocked granted".split(" ")){
                    var value=lang.get("journey.crownatlas.front.command."+key).getAsString();
                    check(!value.isBlank()&&!value.contains("%s"),locale+" "+key);
                }
            }
        }
    }
    public static void main(String[] args)throws IOException{
        language();geometry();careers();
        for(int side=1;side<=2;side++){battle(side,true);battle(side,false);}
        System.out.printf("REED_COMMAND_OK checks=%d compressed=%d rejected=%d layouts=4 languages=2%n",checks,loads,rejected);
    }
}
