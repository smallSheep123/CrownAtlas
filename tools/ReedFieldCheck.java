package cn.crownatlas;

import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import cn.crownatlas.conflict.Conflict.Phase;
import static cn.crownatlas.ReedGateDesk.Action.*;
import static java.lang.Math.*;

/** No actors or clock commands. The isolated client route verifies the
 * marching and actual hits; these cases exercise persistence and arbitration. */
public final class ReedFieldCheck {
    private static final UUID A=new UUID(69,1),B=new UUID(69,2),C=new UUID(69,3),D=new UUID(69,4);
    private static final long START=500,CYCLE=ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST,
            OPEN=START+3*CYCLE,WAR=OPEN+ReedFront.MUSTER,END=WAR+ReedFront.BATTLE;
    private static int checks,reads,rejected;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(ReedFront f){return f.save(new CompoundTag());}
    private static ReedFront load(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);
        var f=ReedFront.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!f.isDirty()&&save(f).equals(t),"changed bytes on first read");
        reads++;
        return f;
    }
    private static ReedFront back(ReedFront f)throws IOException{
        var g=load(save(f));
        check(!g.locked(),"valid front locked");
        return g;
    }
    private static void reject(ReedFront f,Consumer<CompoundTag> edit)throws IOException{
        var t=save(f);edit.accept(t);
        var g=load(t);
        check(g.locked()&&!g.step(END,false,0)&&!g.enlist(C,2)&&!g.wound(6,0)&&!g.join(A,1),"damaged roll accepted");
        rejected++;
    }
    private static ReedFront fresh(){
        var f=new ReedFront();
        check(f.step(START,false,0)&&f.nextField()==3&&!f.field(),"opening");
        return f;
    }
    private static ReedFront field(){
        var f=fresh();
        check(f.step(OPEN,false,0)&&f.field()&&f.red()==6&&f.bay()==6,"full muster without a player");
        return f;
    }

    private static void seasons()throws IOException{
        var start=fresh();var byRound=back(start);
        for(int n=0;n<16;n++){
            long now=START+n*CYCLE;
            byRound.step(now,false,0);
            boolean big=n>0&&n%3==0;
            var tag=save(byRound);
            check(byRound.phase()==Phase.STANDOFF&&byRound.field()==big&&byRound.nextField()==(n==0?3:floorMod(-n,3)),
                    "wrong round "+n);
            check(byRound.red()==(big?6:2)&&byRound.bay()==byRound.red()&&!byRound.bows()&&
                    !tag.contains("service")&&!tag.contains("caller")&&!tag.contains("commander"),"invented volunteer");
            for(int i=0;i<ReedField.LIMIT;i++){
                boolean present=!ReedFront.bowSlot(i)&&(!ReedField.reserve(i)||big);
                check(byRound.hp(i)==(present?20:0)&&tag.contains("hp"+i)==present,"old slot changed");
            }
            var id=byRound.batch();
            var end=now+ReedFront.MUSTER+ReedFront.BATTLE;
            var skipped=back(start);skipped.step(end,false,0);
            var few=back(byRound);few.step(end,false,0);
            for(long t=now+1;t<=end;t++)byRound.step(t,false,0);
            check(byRound.phase()==Phase.TRUCE&&byRound.owner()==(n%2==0?2:1)&&id.equals(byRound.batch())&&
                    byRound.remaining(end)==ReedFront.REST,"unseen outcome");
            check(save(skipped).equals(save(byRound))&&save(few).equals(save(byRound)),"skip changed outcome");
            if(big){
                check(byRound.hp(0)+byRound.hp(1)+byRound.hp(3)+byRound.hp(5)==0&&
                        byRound.red()>0&&byRound.bay()>0,"reinforcements did not fight");
                check(byRound.red()+byRound.bay()==6,"unexpected remote survivor count");
            }
            byRound=back(byRound);
        }
        var sparse=back(start);
        sparse.step(START+999999999L*CYCLE,false,0);
        check(back(sparse).field()&&sparse.owner()==2,"large offline interval");
    }

    private static void calendar()throws IOException{
        var f=fresh();
        check(f.enlist(A,1)&&f.muster(A).next()==3,"early sign");
        f.step(START+CYCLE,false,0);
        check(f.enlist(B,2)&&f.muster(A).next()==2&&f.muster(B).next()==2,"second sign");
        f=back(f);f.step(START+2*CYCLE,false,0);
        check(f.enlist(C,1)&&f.muster(A).next()==1&&f.muster(B).next()==1&&f.muster(C).next()==1,"third sign");
        f.step(OPEN,false,0);
        var id=f.batch();
        check(f.field()&&f.summon(A,id,1,OPEN)&&f.summon(B,id,2,OPEN)&&f.summon(C,id,1,OPEN),
                "one gate calendar");
        check(f.enlist(D,2)&&f.muster(D).next()==3&&!f.summon(D,id,2,OPEN),"no retroactive order");
        f=back(f);
        check(f.reply(A,id,1,OPEN+1,REPORT)&&f.muster(A).reports()==1&&f.sideOf(A)==0,"report is not enlistment");
        f.step(OPEN+CYCLE,false,0);
        for(var who:List.of(A,B,C,D))check(f.muster(who).next()==2,"shared next campaign");
        check(!f.field()&&f.red()==2&&f.bay()==2&&f.hp(6)==0&&!f.wound(id,6,0),"roster leaked");
        var old=save(f);
        var row=old.getList("service",Tag.TAG_COMPOUND).getCompound(0);
        row.remove("muster");row.putInt("v",1);
        var veteran=load(old);
        check(!veteran.locked()&&veteran.reply(A,veteran.batch(),1,OPEN+CYCLE,SIGN)&&
                veteran.muster(A).next()==2,"legacy signature did not follow gate");
        // An old-format active summons had a personal counter and no extra
        // bodies. Finish it as-is and align only at the next dispute.
        var pending=fresh();
        check(pending.enlist(A,1)&&pending.step(OPEN,false,0)&&pending.summon(A,pending.batch(),1,OPEN),"legacy basis");
        var legacy=save(pending);
        legacy.remove("nextField");legacy.putInt("v",2);
        for(int i=6;i<14;i++)legacy.remove("hp"+i);
        var g=load(legacy);
        check(!g.locked()&&!g.field()&&g.red()==2&&g.muster(A).active()&&g.reply(A,g.batch(),1,OPEN+1,REPORT),
                "old orders and current roster left alone");
        check(g.step(OPEN+CYCLE,false,0)&&g.nextField()==2&&g.muster(A).next()==2&&back(g).muster(A).reports()==1,
                "legacy did not align at the next dispute");
    }

    private static void positions()throws IOException{
        var centre=ReedGate.center();var arch=Vec3.atBottomCenterOf(centre.north(5));
        var place=Atlas.tile(centre.getX(),centre.getZ()).places.stream()
                .filter(p->p.x()==centre.getX()&&p.z()==centre.getZ()).findFirst().orElseThrow();
        var yard=new VergePlan(place);
        check(yard.kind==WaysidePlan.Kind.TOLL&&place.turn()==2&&yard.half==2,"toll has moved");
        var foot=Atlas.at(centre.getX(),centre.getZ()-19);
        int end=(foot.y()-place.y())*2+(foot.grade()>=.5?1:0);
        for(int owner=1;owner<=2;owner++)for(int command=0;command<=2;command++){
            for(int j=0;j<=24;j++){
                var line=new ArrayList<Vec3>();
                for(int slot:ReedField.ALL){
                    var post=ReedCommand.target(slot,owner,command);
                    var start=ReedField.reserve(slot)?ReedField.approach(arch,slot,owner):post;
                    int banner=ReedFront.formationSide(slot);
                    check(ReedField.skin(slot)>=0&&ReedField.skin(slot)<6&&
                            (ReedField.skin(slot)<3)==(banner==1),"uniform outside catalogue");
                    var p=start.lerp(post,j/24.);
                    check(ReedGate.inside(p)&&abs(p.x-arch.x)+.31<2.5&&
                            (p.z>arch.z)==(banner==owner),"outside centre files");
                    if(ReedField.reserve(slot)){
                        check(ReedFront.side(slot)==0&&post.equals(ReedGate.muster(slot,owner))&&
                                abs(start.z-post.z)>=4,"command moved reserves");
                        int v=centre.getZ()-(int)floor(p.z);
                        int grade=v<=13?0:VergePlan.grade(0,end,13,19,v);
                        check(abs(p.y-arch.y-grade*.5)<=.601&&v>=-13&&v<=19,"outside actual yard grade");
                    }
                    for(var other:line)check(other.distanceToSqr(p)>1,"marchers collide");
                    line.add(p);
                }
            }
        }
        var f=field();
        for(int slot:ReedField.FOOT){
            var at=ReedGate.muster(slot,f.owner());
            var effort=RoadReserve.gate(f.batch(),slot);
            f.remember(f.batch(),slot,at,effort);
            check(f.last(slot).equals(at)&&Arrays.equals(f.effort(slot).save(),effort.save()),"assembly checkpoint");
            if(ReedField.reserve(slot)){
                boolean bad=false;
                try{RoadReserve.restore(f.batch(),slot,effort.save());}catch(IllegalArgumentException ok){bad=true;}
                check(bad,"escort slot limit moved");
            }
        }
        f=back(f);
        reject(f,t->t.remove("hp13"));
        reject(f,t->t.putFloat("hp10",19));
        reject(f,t->t.putInt("v",1));
        reject(f,t->t.putInt("nextField",1));
        reject(f,t->t.getCompound("post9").putDouble("x",0));
        reject(f,t->t.getCompound("post6").putLongArray("effort",new long[6]));
        reject(f,t->{var p=t.getCompound("post7");var a=p.getLongArray("effort");a[4]=9;p.putLongArray("effort",a);});
        reject(fresh(),t->t.putFloat("hp6",20));
    }

    private static void captain(int side)throws IOException{
        var f=fresh();
        int enemy=3-side;
        check(f.enlist(A,side),"enlist");
        for(int i=0;i<2;i++){
            long now=START+CYCLE*i+ReedFront.MUSTER;
            int target=ReedCommand.west(enemy);
            check(f.join(A,side)&&f.step(now,true,0)&&f.witness(A,f.batch(),target,20,16)&&f.wound(target,16),
                    "real hit before promotion");
            check(f.step(now+ReedFront.BATTLE,true,side)&&(i==0?f.promote(A,side):f.commission(A,side)),
                    "ordinary promotion unchanged");
            check(f.step(START+CYCLE*(i+1),true,0),"next campaign");
        }
        f.step(OPEN,true,0);
        var id=f.batch();
        check(f.field()&&f.summon(A,id,side,OPEN)&&f.reply(A,id,side,OPEN+1,REPORT)&&f.join(A,side)&&
                f.massWest(A,id,side,OPEN+5,B,C)&&f.callBows(A,id,side,OPEN+10)&&
                !f.massWest(A,id,side,OPEN+6,B,C)&&!f.callBows(A,id,side,OPEN+11),"one order and two archers");
        f=back(f);
        check(f.red()==7&&f.bay()==7&&f.orderSide()==side&&f.service(A,side).merit()==2&&f.arrows(1)==8&&f.arrows(2)==8,
                "reinforcing reset service");
        check(f.step(WAR,true,0)&&f.phase()==Phase.WAR,"major battle opens");
        for(int slot:ReedField.ALL){
            int banner=ReedFront.formationSide(slot);
            check(f.opposing(id,slot,A)==(banner==enemy)&&!f.opposing(id,slot,B),"spectator involved");
            for(int foe:ReedField.ALL)check(f.opposing(id,slot,foe)==(banner!=ReedFront.formationSide(foe)),"friendly fire");
            if(ReedField.reserve(slot))check(f.priority(slot,WAR)<0&&!f.shot(id,slot,1)&&
                    !f.committed(slot,WAR+ReedField.delay(slot)-1)&&f.committed(slot,WAR+ReedField.delay(slot)),
                    "reserve confused with line or archer");
        }
        check(f.priority(ReedCommand.west(side),WAR)==ReedCommand.west(enemy),"opening tactic");
        int own=side==1?6:10,foe=side==1?10:6,bow=side==1?2:4;
        check(f.shot(id,bow,1)&&f.arrows(side)==7&&!f.shot(id,bow,1),"one arrow used");
        check(!f.witness(A,id,own,20,16)&&f.witness(A,id,foe,20,16)&&f.wound(id,foe,16)&&
                !f.witness(A,id,foe+1,20,16),"one personal contribution");
        var bar=RoadReserve.gate(id,foe);
        bar.advance(WAR,false);check(bar.commit(false),"swing");
        f.remember(id,foe,ReedGate.muster(foe,f.owner()),bar);
        check(f.wound(own,0)&&!f.wound(own,20),"retain injury");
        f.step(WAR+99,true,0);
        f=back(f);
        check(f.last(own)==null&&f.hp(own)==0&&f.hp(foe)==16&&f.arrows(side)==7&&
                f.effort(foe).recovering()&&f.service(A,side).pending(),"reentry reset");
        check(f.step(WAR+100,false,0)&&f.hp(ReedCommand.west(side))==20&&f.arrows(side)==7,"double counted partial turn");
        var remote=back(f);
        check(remote.step(WAR+200,false,0)&&remote.hp(ReedCommand.west(side))<20&&remote.arrows(side)==6&&
                remote.hp(own)==0&&remote.hp(foe)==16,"offscreen battle did not continue");
        // Remove both original lines, then the enemy relief. The last fit
        // reserves of our own side, not the absent banner, hold the field.
        for(int i:ReedField.ALL)if(ReedFront.formationSide(i)==enemy||!ReedField.reserve(i))f.wound(i,0);
        check(f.step(WAR+101,true,enemy)&&f.owner()==side&&f.phase()==Phase.TRUCE&&
                f.service(A,side).merit()==3&&f.service(A,side).won()&&f.orderSide()==0,"decisive relief");
        f=back(f);
        check(!f.step(WAR+101,true,enemy)&&!f.witness(A,id,foe,16,15)&&!f.wound(id,foe,1)&&
                f.service(A,side).merit()==3,"replayed reward");
        check(f.step(WAR+101+ReedFront.REST,true,0)&&!id.equals(f.batch())&&!f.field()&&
                !f.bows()&&f.red()==2&&f.bay()==2&&f.hp(foe)==0&&f.muster(A).next()==2,"early truce and reset");
    }
    private static void language()throws IOException{
        for(String lang:List.of("zh_cn","en_us")){
            String src="/assets/crownatlas/lang/"+lang+".json";
            try(var r=new InputStreamReader(ReedFieldCheck.class.getResourceAsStream(src),StandardCharsets.UTF_8)){
                var bundle=JsonParser.parseReader(r).getAsJsonObject();
                for(String key:List.of("turn","notice","red","bay","start")){
                    String value=bundle.get("journey.crownatlas.front.field."+key).getAsString();
                    check(!value.isBlank()&&!value.contains("%"),"field label");
                }
            }
        }
    }
    public static void main(String... args)throws IOException{
        seasons();calendar();positions();captain(1);captain(2);language();
        System.out.printf("REED_FIELD_OK checks=%d compressed=%d rejected=%d seasons=16 formations=6v6+7v7%n",
                checks,reads,rejected);
    }
}
