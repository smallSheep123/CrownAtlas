package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.RoadEngagement.*;

/** No mock world. Exercise both front ledgers, real volley markers and
 * compressed Forge player data. The live route verifies native contacts. */
public final class RoadFieldVigorCheck {
    private static final UUID A=new UUID(137,1),B=new UUID(137,2),C=new UUID(137,3);
    private static int checks;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static void battles(){
        var gate=new ReedFront();
        var field=new SandFront();
        check(gate.step(100,true,0)&&field.step(100,true,0),"assemble");
        check(gate.join(A,1)&&gate.join(B,2)&&field.join(A,1)&&field.join(B,2),"both banners");
        check(reed(gate,A,true)==null&&sand(field,B,true)==null,"no pressure during muster");
        check(gate.step(100+ReedFront.MUSTER,true,0)&&field.step(100+SandFront.MUSTER,true,0),"war");
        check(reed(gate,A,false)==null&&sand(field,B,false)==null,"no absent bodies");
        check(reed(gate,C,true)==null&&sand(field,C,true)==null,"no volunteer, no charge");
        var reed=reed(gate,A,true);var sand=sand(field,B,true);
        check(reed.equals(reed(gate,B,true))&&sand.equals(sand(field,A,true)),"same war");
        var arrow=sand.shot(true);
        for(int i=0;i<SandFront.MAX;i++){
            var group=SandFront.group(field.batch(),i);
            int side=SandFront.side(i);
            check(sand.member(2+side,i,group)&&sand.matches(arrow),"column "+i);
            check(!sand.member(5-side,i,group)&&!sand.member(2+side,i,SandFront.group(A,i))&&
                    !reed.member(2+side,i,group),"crossfire from a foreign battle");
            if(field.inCompany(i)){
                check(field.opposing(field.batch(),i,side==1?B:A)&&
                        !field.opposing(field.batch(),i,side==1?A:B)&&
                        !field.opposing(field.batch(),i,C),"sand hostility");
            }
        }
        check(!sand.member(3,-1,null)&&!sand.member(0,0,field.batch())&&!reed.matches(arrow),"invalid identities");
        for(int slot:new int[]{0,1,3,5}){
            int side=ReedFront.side(slot);
            check(reed.member(side,-1,gate.batch())&&gate.opposing(gate.batch(),slot,side==1?B:A)&&
                    !gate.opposing(gate.batch(),slot,side==1?A:B),"gate guard on either side");
        }
        check(gate.withdraw(B)&&reed(gate,B,true)==null,"left the gate");
        check(gate.step(100+ReedFront.MUSTER+ReedFront.BATTLE,true,1)&&
                field.step(100+SandFront.MUSTER+SandFront.BATTLE,true,2),"close");
        check(reed(gate,A,true)==null&&sand(field,A,true)==null,"cease fire");
    }
    private static void handover(){
        var c=new EscortLedger.Company(A);
        check(picket(null)==null&&choose(null,null)==null,"peace");
        c.start();
        var watch=picket(c.run);
        check(choose(c,watch)==null,"on duty but no fight");
        for(var phase:EscortLedger.Stage.values()){
            c.stage=phase;
            check(waiting(c)==(phase==EscortLedger.Stage.FORK),"restricted to fork "+phase);
            check((fork(c,c.run,true,null)!=null)==waiting(c),"one eligible leg "+phase);
        }
        c.stage=EscortLedger.Stage.FORK;
        check(fork(c,c.run,false,null)==null&&fork(c,c.run,false,picket(C))==null,"an alarm alone is not personal");
        check(fork(c,null,true,null)==null&&fork(c,C,true,null)==null,"gone or foreign post");
        check(fork(c,c.run,false,new RoadEngagement(Site.ESCORT,c.run))==null,"no transfer from escort");
        var contact=fork(c,c.run,true,null);
        check(watch.equals(contact)&&!contact.escort()&&contact.member(0,-1,c.run),"personal opening cut");
        check(contact.equals(fork(c,c.run,false,contact))&&fork(c,null,false,contact)==null,"follow original alarm, then hide");
        c.woods=true;
        check(fork(c,c.run,true,contact)==null,"no forest charges");
        c.woods=false;c.publicFight=true;
        check(fork(c,c.run,true,contact)==null,"no second authority");
        c.publicFight=false;
        c.stage=EscortLedger.Stage.FIGHT;
        var duty=choose(c,watch);
        check(duty.escort()&&duty.member(0,-1,c.run)&&!duty.member(1,0,c.run),"single authority");
        var old=duty.shot(true);
        check(!old.contains("site")&&duty.matches(old),"legacy contract arrows");
        check(!duty.matches(watch.shot(false))&&!watch.matches(old),"same bodies, different duty");
        c.woods=true;
        check(choose(c,watch)==null,"peaceful detour");
        c.stage=EscortLedger.Stage.HOME;
        check(choose(c,watch)==watch&&!picket(B).matches(watch.shot(true)),"fresh guards");
    }
    private static void savings()throws Exception{
        var player=new CompoundTag();
        check(RoadEffort.profile(player,A,false)==null&&player.isEmpty(),"peaceful visit");
        var profile=RoadEffort.profile(player,A,true);
        var contract=new RoadEffort(A,B,profile,25);
        check(contract.swing()&&contract.hit(10,true,0)==10,"delivery started");
        var saved=profile.getCompound("fight").copy();
        var bar=RoadEffort.field(A,profile,36);
        check(bar.swing()&&bar.swing()&&bar.points()==80,"one sweeping hit");
        bar.advance(37,true);bar.miss();
        check(bar.points()==80&&bar.shield(B,5)==5&&bar.shield(B,5)==5&&
                bar.shield(C,5)==5&&bar.points()==64,"animation ignored, distinct impacts charged");
        bar.advance(58,true);
        check(bar.volley()&&bar.volley()&&bar.volley()&&bar.points()==44,"three bolts, one release");
        check(bar.hit(10,true,0)==10&&saved.equals(profile.getCompound("fight")),"delivery untouched");
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(player,bytes);
        var copy=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        check(player.equals(copy)&&RoadEffort.profile(copy,B,true)==null,"wrong character");
        profile=RoadEffort.profile(copy,A,false);
        bar=RoadEffort.field(A,profile,100000);
        check(bar.points()==44&&profile.getCompound("field").getLong("seq")==4,"offline refill");
        for(int t=1;t<=2;t++){bar.advance(100000+20*t,true);check(bar.volley(),"real release");}
        bar.advance(100060,true);
        check(bar.tired()&&bar.points()==4&&bar.shield(C,5)==2&&bar.hit(10,bar.volley(),0)==4.5f,"fatigue");
        for(int t=1;t<=12;t++)bar.advance(100060+t,false);
        check(bar.points()==20&&bar.swing()&&bar.points()==0,"take a breath and counter");
        check(RoadEffort.award(profile,A,false)==0&&RoadEffort.award(profile,B,false)==1&&
                RoadEffort.field(A,profile,100073).points()==0,"only the original job earns rank");
        profile.getCompound("field").putUUID("run",B);
        check(RoadEffort.field(A,profile,100074)==null&&RoadEffort.rank(profile)==1,"foreign reserve retained");
    }
    private static CompoundTag reloaded(CompoundTag input)throws Exception{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(input,bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static void recovery()throws Exception{
        var root=new CompoundTag();
        check(RoadVigor.recover(root,A,1)==null&&root.isEmpty(),"created a profile");
        var profile=RoadEffort.profile(root,A,true);
        var contract=new RoadEffort(A,B,profile,20);
        check(contract.swing()&&contract.hit(5,true,0)==5,"contract test");
        var before=root.copy();
        check(RoadVigor.recover(root,A,20)==null&&before.equals(root),"activated a contract");
        // Values observed on the death screen after the east post encounter.
        var field=new CompoundTag();
        field.putUUID("run",A);field.putInt("points",2);field.putInt("delay",4);
        field.putInt("steps",15);field.putLong("seq",15);field.putBoolean("hit",true);
        profile.put("field",field);
        var revived=reloaded(root);
        check(RoadVigor.recover(revived,B,90000)==null&&root.equals(revived),"wrong owner");
        var bar=RoadVigor.recover(revived,A,90000);
        check(bar!=null&&bar.points()==2&&root.equals(revived),"free rest on respawn");
        var saved=RoadEffort.profile(revived,A,false);
        var live=saved.getCompound("field");
        for(int n=0;n<=54;n++){
            bar.advance(90000+n,false);
            bar.advance(90000+n,false);
            int expected=n<=4?2:n>=53?100:2+(n-4)*2;
            check(bar.points()==expected&&live.getInt("points")==expected&&live.getInt("delay")==Math.max(4-n,0)&&
                    live.getLong("seq")==15&&live.getInt("steps")==15&&live.getBoolean("hit"),"idle "+n);
            check(bar.tired()==(n<13),"swing threshold "+n);
        }
        var full=reloaded(revived);
        check(RoadVigor.recover(full,A,300000)==null&&full.equals(revived)&&
                saved.getCompound("fight").equals(profile.getCompound("fight"))&&RoadEffort.rank(saved)==0,
                "reopened a full meter or awarded a win");
        var second=reloaded(root);
        var old=RoadVigor.recover(second,A,500);
        old.advance(501,false);
        var third=reloaded(second);
        var next=RoadVigor.recover(third,A,9999);
        check(third.equals(second)&&RoadEffort.profile(third,A,false).getCompound("field").getInt("delay")==3,
                "lost remaining delay on a second load");
        var resumed=RoadEffort.profile(third,A,false).getCompound("field");
        next.advance(10000,true);
        check(next.points()==2&&resumed.getInt("delay")==4,"busy tick counted as rest");
        next.advance(10001,false);
        check(next.points()==2&&resumed.getInt("delay")==3,"idle tick lost after exertion");
        next.advance(10012,false);
        check(next.points()==2&&resumed.getInt("delay")==4,"missing ticks counted as rest");
        for(int n=1;n<=4;n++)next.advance(10012+n,false);
        check(next.points()==2,"rested during delay");
        next.advance(10017,false);
        check(next.points()==4&&old.points()==2,"wrong wake after a gap");
        for(boolean absent:new boolean[]{true,false}){
            var valid=reloaded(root);
            var legacy=RoadEffort.profile(valid,A,false).getCompound("field");
            if(absent)legacy.remove("hit");else legacy.putBoolean("hit",false);
            var exact=valid.copy();
            check(RoadVigor.recover(valid,A,100)!=null&&valid.equals(exact),"lost optional hit");
        }
        for(int i=0;i<22;i++){
            var broken=root.copy();
            var data=RoadEffort.profile(broken,A,false);
            var f=data.getCompound("field");
            switch(i){
                case 0->data.putInt("v",2);
                case 1->f.putUUID("run",B);
                case 2->f.putInt("points",-1);
                case 3->f.putInt("points",101);
                case 4->f.putString("points","2");
                case 5->f.putInt("delay",5);
                case 6->f.putInt("steps",20);
                case 7->f.putLong("seq",Long.MAX_VALUE);
                case 8->f.remove("delay");
                case 9->f.remove("steps");
                case 10->f.remove("seq");
                case 11->f.putLong("seq",-1);
                case 12->data.putDouble("v",1.5);
                case 13->f.putInt("seq",15);
                case 14->f.putFloat("steps",15);
                case 15->f.putLong("delay",4);
                case 16->f.putInt("steps",-1);
                case 17->f.remove("run");
                case 18->data.putString("field","invalid");
                case 19->f.putString("hit","bad");
                case 20->f.putByte("hit",(byte)2);
                case 21->f.putByte("hit",(byte)-1);
            }
            var exact=broken.copy();
            check(RoadVigor.recover(broken,A,100)==null&&broken.equals(exact),"changed malformed row "+i);
        }
    }
    public static void main(String[] args)throws Exception{
        battles();handover();savings();recovery();
        System.out.println("ROAD_FIELD_VIGOR_OK checks="+checks);
    }
}
