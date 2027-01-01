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
import static cn.crownatlas.ReedGateDesk.Action.*;
import static cn.crownatlas.ReedMuster.Stage.*;

/** Local rules only. A military record is never a travel or movement command. */
public final class ReedMusterCheck {
    private static final long START=500,CYCLE=ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST,
            MAJOR_AT=START+3*CYCLE,WAR=MAJOR_AT+ReedFront.MUSTER,END=WAR+ReedFront.BATTLE;
    private static final UUID A=new UUID(63,1),B=new UUID(63,2);
    private static int checks,reads,rejected;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(ReedFront f){return f.save(new CompoundTag());}
    private static ReedFront load(CompoundTag original)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(original,out);
        var f=ReedFront.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!f.isDirty()&&save(f).equals(original),"rewrite on read");
        reads++;
        return f;
    }
    private static ReedFront reload(ReedFront f)throws IOException{
        var g=load(save(f));check(!g.locked(),"broken career");return g;
    }
    private static CompoundTag row(CompoundTag t){
        return t.getList("service",Tag.TAG_COMPOUND).getCompound(0);
    }
    private static void corrupt(ReedFront f,Consumer<CompoundTag> change)throws IOException{
        var t=save(f);
        change.accept(row(t).getCompound("muster"));
        var g=load(t);
        check(g.locked()&&!g.reply(A,g.batch(),1,WAR,REVIEW)&&!g.step(END,true,1),"damaged receipt");
        rejected++;
    }
    private static ReedGateDesk.Page desk(ReedFront f,int side,long now){
        var page=new ReedGateDesk.Page(63,41,f.batch(),f.phase(),side,f.owner(),f.attacker(),f.red(),f.bay(),
                f.allegiance(A),f.supplied(),3,(int)f.remaining(now),true,ReedGateDesk.Notice.NONE,
                f.service(A,side),f.bows(),f.arrows(1),f.arrows(2),new ReedPay.View(0,ReedPay.AWARD,6),null,false);
        var bytes=new FriendlyByteBuf(Unpooled.buffer());
        try{
            page.write(bytes);
            check(ReedGateDesk.Page.read(bytes).equals(page)&&!bytes.isReadable(),"post page round trip");
        }finally{bytes.release();}
        return page;
    }
    private static ReedFront start(int side,boolean promoted){
        var f=new ReedFront();
        check(f.step(START,true,0)&&f.muster(A).stage()==NONE&&f.enlist(A,side),"personal consent");
        check(f.muster(A).next()==3&&f.muster(A).stage()==FREE&&!f.summon(A,f.batch(),side,START),"not on signup");
        if(promoted){
            long at=START+ReedFront.MUSTER;
            int foe=side==1?3:0;
            check(f.join(A,side)&&f.step(at,true,0)&&f.witness(A,f.batch(),foe,20,16)&&
                    f.wound(foe,16)&&f.step(at+ReedFront.BATTLE,true,side)&&f.promote(A,side),"earned regular");
        }
        return f;
    }
    private static ReedFront campaign(int side,boolean promoted)throws IOException{
        var f=start(side,promoted);
        var jumped=reload(f);
        check(jumped.step(MAJOR_AT,true,0),"sparse campaign");
        for(int i=1;i<=3;i++){
            long at=START+i*CYCLE;
            check(f.step(at,true,0)&&f.phase()==Phase.STANDOFF&&f.muster(A).next()==3-i,"cadence "+i);
            if(i<3)check(f.muster(A).stage()==FREE&&!f.summon(A,f.batch(),side,at),"routine duty");
            f=reload(f);
        }
        check(f.muster(A).equals(jumped.muster(A))&&f.muster(A).stage()==MAJOR,"major round after skipped time");
        check(!f.summon(B,f.batch(),side,MAJOR_AT)&&!f.summon(A,B,side,MAJOR_AT)&&
                !f.summon(A,f.batch(),3-side,MAJOR_AT)&&!f.summon(A,f.batch(),side,WAR-ReedMuster.MIN_NOTICE+1),
                "wrong soldier, wrong notice, wrong side or too late");
        check(f.summon(A,f.batch(),side,MAJOR_AT)&&f.muster(A).stage()==CALLED&&
                !f.summon(A,f.batch(),side,MAJOR_AT),"one accepted notice");
        check(desk(f,side,MAJOR_AT).permits(REPORT)&&desk(f,side,MAJOR_AT).permits(DECLINE)&&
                !desk(f,3-side,MAJOR_AT).permits(REPORT)&&!f.reply(A,f.batch(),3-side,MAJOR_AT,REPORT)&&
                !f.reply(A,B,side,MAJOR_AT,REPORT)&&!f.reply(B,f.batch(),side,MAJOR_AT,DECLINE),"own post only");
        return f;
    }
    private static void report(int side)throws IOException{
        var f=campaign(side,false);
        check(f.reply(A,f.batch(),side,MAJOR_AT,DECLINE)&&!f.reply(A,f.batch(),side,MAJOR_AT,DECLINE)&&
                f.muster(A).stage()==REFUSED&&desk(f,side,MAJOR_AT).permits(REPORT),"can reconsider");
        for(long t=MAJOR_AT+1;t<WAR;t++)f.observeDuty(A,t,true);
        check(f.reply(A,f.batch(),side,WAR-1,REPORT)&&f.muster(A).stage()==REPORTED&&
                !f.reply(A,f.batch(),side,WAR-1,REPORT)&&f.muster(A).reports()==1,"inclusive last tick");
        f=reload(f);
        check(f.allegiance(A)==0&&desk(f,side,WAR-1).joinable()&&!desk(f,side,WAR-1).permits(REPORT)&&
                f.service(A,side).merit()==0&&f.muster(A).reports()==1,"no automatic fight, no invented war merit");
        check(f.step(WAR,true,0)&&f.join(A,side)&&f.withdraw(A)&&f.step(END,true,side),"free choice after report");
        check(f.muster(A).stage()==REPORTED&&f.muster(A).reports()==1,"record after truce");
        check(f.step(MAJOR_AT+CYCLE,true,0)&&f.muster(A).next()==2&&f.muster(A).reports()==1,"next campaign");
        check(f.step(MAJOR_AT+3*CYCLE,true,0)&&f.muster(A).stage()==MAJOR&&
                f.summon(A,f.batch(),side,MAJOR_AT+3*CYCLE)&&f.reply(A,f.batch(),side,MAJOR_AT+3*CYCLE,REPORT)&&
                reload(f).muster(A).reports()==2,"second report");
    }
    private static void grace()throws IOException{
        var delayed=campaign(1,false);
        check(delayed.reply(A,delayed.batch(),1,MAJOR_AT,DECLINE),"refusal before interruption");
        delayed.observeDuty(A,MAJOR_AT+1,false);
        delayed=reload(delayed);
        check(delayed.muster(A).stage()==VOLUNTARY&&desk(delayed,1,WAR-1).permits(REPORT)&&
                !desk(delayed,1,WAR-1).permits(DECLINE)&&delayed.reply(A,delayed.batch(),1,WAR-1,REPORT)&&
                delayed.muster(A).reports()==1&&delayed.allegiance(A)==0,"late voluntary report, no penalty");
        var absent=start(1,false);
        absent.step(MAJOR_AT,true,0);absent.step(WAR,true,0);
        check(!absent.muster(A).held()&&absent.muster(A).stage()==EXCUSED,"unheard");
        for(int mode=0;mode<8;mode++){
            var f=campaign(1,true);
            if(mode>0)check(f.reply(A,f.batch(),1,MAJOR_AT,DECLINE),"explicit refusal");
            for(long t=MAJOR_AT+1;t<=WAR;t++){
                if(t==MAJOR_AT+400){
                    if(mode==1)f=reload(f);
                    if(mode==2)continue;
                    if(mode==3)break;
                    if(mode==4)check(f.join(A,1),"volunteered later");
                }
                f.observeDuty(A,t,!(mode==5&&t==MAJOR_AT+500||mode==6&&t==WAR));
            }
            f.step(WAR,true,0);
            check(f.muster(A).held()==(mode==7)&&!f.reply(A,f.batch(),1,WAR,REPORT),"suspension evidence "+mode);
            check(f.service(A,1).rank()==ReedService.Rank.REGULAR&&f.service(A,1).merit()==1,"no rank change");
            f.step(END,true,1);
            f=reload(f);
            check(Waystation.quote(3,158,f,A,END)==(mode==7?2:1),"concession "+mode);
            if(mode!=7)continue;
            check(!desk(f,2,END).permits(REVIEW)&&desk(f,1,END).permits(REVIEW)&&
                    !f.reply(A,f.batch(),2,END,REVIEW),"personal review");
            var later=reload(f);
            long at=END+ReedFront.REST;
            check(later.step(at,true,0)&&later.join(A,1)&&!later.canCall(A,later.batch(),1,at)&&
                    !desk(later,1,at).mayCall(),"bow privileges on hold");
            check(later.reply(A,later.batch(),1,at,REVIEW)&&later.canCall(A,later.batch(),1,at)&&
                    desk(later,1,at).mayCall(),"restored bow privileges");
            check(f.reply(A,f.batch(),1,END,REVIEW)&&!f.reply(A,f.batch(),1,END,REVIEW)&&
                    Waystation.quote(158,3,reload(f),A,END)==1,"one review restores fare");
        }
    }
    private static void legacy()throws IOException{
        var t=save(start(2,true));
        row(t).remove("muster");row(t).putInt("v",1);
        var f=load(t);
        check(!f.locked()&&f.muster(A).stage()==UNSIGNED&&Waystation.quote(3,158,f,A,START+4200)==1,
                "old career untouched");
        f.step(MAJOR_AT,true,0);
        check(!f.summon(A,f.batch(),2,MAJOR_AT)&&desk(f,2,MAJOR_AT).permits(SIGN)&&
                !f.reply(A,f.batch(),1,MAJOR_AT,SIGN)&&f.reply(A,f.batch(),2,MAJOR_AT,SIGN)&&
                !f.reply(A,f.batch(),2,MAJOR_AT,SIGN)&&reload(f).muster(A).next()==3,"opt in only");
        var bad=campaign(1,false);
        corrupt(bad,d->d.putInt("next",1));
        corrupt(bad,d->d.putInt("banner",2));
        corrupt(bad,d->d.putLong("issued",WAR));
        corrupt(bad,d->d.putUUID("battle",B));
        corrupt(bad,d->d.putInt("reports",-1));
        corrupt(bad,d->d.putString("state","ARCHIVED"));
    }
    private static void language()throws IOException{
        for(String locale:new String[]{"zh_cn","en_us"}){
            String resource="/assets/crownatlas/lang/"+locale+".json";
            try(var r=new InputStreamReader(ReedMusterCheck.class.getResourceAsStream(resource),StandardCharsets.UTF_8)){
                var lang=JsonParser.parseReader(r).getAsJsonObject();
                for(String key:"terms legacy sign next major order due report askReport decline askDecline refused reported excused held review askReview restored".split(" ")){
                    String value=lang.get("journey.crownatlas.front.call."+key).getAsString();
                    int slots=switch(key){case "next"->2;case "order"->4;case "due","refused","reported"->1;default->0;};
                    check(!value.isBlank()&&value.split("%s",-1).length==slots+1,locale+" "+key);
                }
            }
        }
    }
    public static void main(String[] args)throws IOException{
        language();legacy();report(1);report(2);grace();
        System.out.printf("REED_MUSTER_OK checks=%d compressed=%d rejected=%d branches=8 languages=2%n",checks,reads,rejected);
    }
}
