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
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import static cn.crownatlas.ReedPost.Result.*;

/** Headless account, campaign, offer and receipt checks. The smoke route
 * separately exercises the actual posts, both coaches and the reeve. */
public final class ReedPostCheck {
    private static final UUID A=new UUID(73,1),B=new UUID(73,2),ZERO=new UUID(0,0);
    private static final long START=100,WAR=START+ReedFront.MUSTER,END=WAR+ReedFront.BATTLE;
    private static final long CYCLE=END-START+ReedFront.REST;
    private static int checks,reads,rejected;
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        checks++;
    }
    private static CompoundTag zip(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static CompoundTag save(ReedFront f){return f.save(new CompoundTag());}
    private static VoyageBook read(CompoundTag t)throws IOException{
        var b=VoyageBook.read(zip(t));
        check(!b.locked()&&!b.isDirty()&&t.equals(save(b)),"purse round trip");
        return b;
    }
    private static ReedFront front(ReedFront f)throws IOException{
        var copy=ReedFront.read(zip(save(f)));
        check(!copy.locked()&&save(copy).equals(save(f)),"battle round trip");
        return copy;
    }
    private static void corrupt(VoyageBook b,Consumer<CompoundTag> damage)throws IOException{
        var t=save(b);damage.accept(t);
        var bad=VoyageBook.read(zip(t));
        check(bad.locked()&&save(bad).equals(t)&&bad.post.held(A)==null,"preserve bad post");
        rejected++;
    }
    private static ReedFront open(){
        var f=new ReedFront();
        check(f.step(START,true,0),"first standoff");
        return f;
    }
    private static void packet(ReedFront f,ReedPost.Letter letter,boolean held){
        int side=f.owner();
        var view=letter.view();
        var page=new ReedGateDesk.Page(73,72,f.batch(),f.phase(),side,side,f.attacker(),f.red(),f.bay(),
                f.allegiance(A),f.supplied(),0,500,true,ReedGateDesk.Notice.NONE,f.service(A,side),
                f.bows(),f.arrows(1),f.arrows(2),new ReedPay.View(0,6,5),view,held);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            page.write(buf);
            var shown=ReedGateDesk.Page.read(buf);
            check(page.equals(shown)&&!buf.isReadable()&&shown.permits(ReedGateDesk.Action.POST)!=held,"gate preview");
            for(var mail:new ReeveReport.Mail[]{null,new ReeveReport.Mail(letter.battle(),view)}){
                var greeting=new ReeveReport(Component.literal("news"),3,4,mail);
                ReeveReport.write(buf,greeting);
                check(greeting.equals(ReeveReport.read(buf))&&!buf.isReadable(),"reeve preview");
            }
        }finally{buf.release();}
    }
    private static void civilian()throws IOException{
        var b=new VoyageBook();var f=open();
        int out=Waystation.fare(0,3),back=Waystation.fare(3,0);
        check(out==1&&back==1&&ReedPost.FEE>out+back,"public coach margin");
        b.credit(A,-out);
        var before=save(b);
        check(b.post.offer(b,f,A,1)==null&&f.step(WAR,false,0)&&b.post.offer(b,f,A,1)==null,"no early report");
        check(f.step(END,false,0)&&f.phase()==Phase.TRUCE&&f.owner()==2,"distant result");
        var scene=save(f);
        var letter=b.post.offer(b,f,A,2);
        var race=b.post.offer(b,f,B,2);
        check(letter!=null&&race!=null&&b.post.offer(b,f,A,1)==null&&b.post.offer(b,f,ZERO,2)==null&&
                letter.view().winner()==2&&letter.view().ranks()==2&&letter.view().redLoss()==2-f.red()&&
                letter.view().bayLoss()==2-f.bay(),"actual casualties");
        packet(f,letter,false);
        check(!b.post.take(b,f,A,1,letter)&&!b.post.take(b,f,A,2,race)&&!b.post.take(b,f,A,2,null)&&
                save(b).equals(before)&&scene.equals(save(f)),"preview and cancellation");
        check(b.post.take(b,f,A,2,letter)&&b.post.held(A).equals(letter)&&b.coins(A)==5&&
                b.post.held(B)==null&&!b.post.take(b,f,B,2,race)&&!b.post.take(b,f,A,2,letter),"one free letter");
        check(scene.equals(save(f))&&b.escorts.live(A)==null&&!f.service(A,2).won()&&
                b.payments.quote(b,f,A,2)==null&&!b.payments.paid(A,f.batch()),"no service or escort");
        var ledger=save(b);
        check(ledger.getInt("version")==20&&ledger.getInt("beforeReedPost")==before.getInt("version"),"version layer");
        b=read(ledger);f=front(f);
        check(letter.equals(b.post.held(A)),"reload carried letter");
        packet(f,letter,true);
        var foreign=open();
        foreign.step(END,false,0);
        check(b.post.deliver(b,foreign,A,f.batch())==STALE&&b.post.deliver(b,f,A,B)==STALE&&
                b.post.deliver(b,f,B,f.batch())==STALE&&save(b).equals(ledger),"wrong world, battle or courier");
        b.credit(A,-back);
        check(b.post.deliver(b,f,A,f.batch())==PAID&&b.coins(A)==8&&b.post.delivered(A,f.batch()),"net two");
        b=read(save(b));
        check(b.post.held(A)==null&&b.post.deliver(b,f,A,f.batch())==STALE&&b.coins(A)==8&&
                b.post.offer(b,f,B,2)==null&&b.post.offer(b,foreign,A,2)==null&&
                !b.post.take(b,f,A,2,letter)&&!b.post.take(b,f,B,2,race),"no reissue");
    }
    private static void unresolved(){
        var b=new VoyageBook();
        for(boolean mutual:new boolean[]{false,true}){
            var f=open();
            check(f.step(WAR,true,0),"war");
            if(mutual)for(int i:new int[]{0,1,3,5})check(f.wound(i,0),"mutual losses");
            check(f.step(END,true,0)&&f.owner()==1&&b.post.offer(b,f,A,1)==null,"retention is not victory");
        }
    }
    private static void late()throws IOException{
        var b=new VoyageBook();var f=open();
        f.step(END,false,0);
        var first=front(f);
        var q=b.post.offer(b,f,A,2);
        check(b.post.take(b,f,A,2,q),"receive old news");
        var t=save(b);
        t.getCompound("reedPost").putInt("pay",7);
        b=read(t);
        check(f.step(WAR+CYCLE,true,0)&&f.phase()==Phase.WAR,"next war");
        check(b.post.held(A).view().pay()==7&&b.post.deliver(b,f,A,q.battle())==PAID&&
                b.coins(A)==13,"original price survives a new war");
        check(f.step(END+CYCLE,true,1)&&f.owner()==1,"new result");
        var next=b.post.offer(b,f,B,1);
        check(next!=null&&b.post.take(b,f,B,1,next)&&b.post.held(A)==null,"new courier");
        var second=front(f);
        check(f.step(END+2*CYCLE,true,2)&&b.post.offer(b,f,A,2)==null,"old letter still held");
        b=read(save(b));
        check(b.post.deliver(b,first,B,next.battle())==STALE&&b.post.deliver(b,f,A,q.battle())==STALE&&
                b.post.deliver(b,f,B,next.battle())==PAID&&b.coins(B)==10,"later truce");
        b=read(save(b));
        check(b.post.offer(b,first,B,2)==null&&b.post.offer(b,second,B,1)==null&&
                b.post.offer(b,f,A,2)!=null,"monotonic receipt");
    }
    private static void formations(int side,int size)throws IOException{
        var b=new VoyageBook();var f=open();
        int foe=side==1?3:0;
        check(f.enlist(A,side)&&f.enlist(B,3-side)&&f.join(A,side)&&f.step(WAR,true,0)&&
                f.witness(A,f.batch(),foe,20,17)&&f.wound(foe,17)&&f.step(END,true,side)&&f.promote(A,side),
                "regular");
        var pay=b.payments.quote(b,f,A,side);
        check(b.payments.collect(b,f,A,side,pay),"separate merit payment");
        int n=size<6?1:3;
        long at=START+n*CYCLE;
        check(f.step(at,true,0)&&f.join(A,side),"assembly");
        if((size&1)!=0)check(f.callBows(A,f.batch(),side,at),"archers");
        check(f.step(WAR+n*CYCLE,true,0)&&f.wound(foe,0),"casualty");
        if(size>=6)check(f.wound(side==1?10:6,0),"reserve died");
        check(f.step(END+n*CYCLE,true,side),"result");
        f=front(f);
        var letter=b.post.offer(b,f,A,side);
        check(letter!=null&&letter.view().ranks()==size&&letter.view().winner()==side&&
                letter.view().redLoss()==size-f.red()&&letter.view().bayLoss()==size-f.bay()&&
                b.post.offer(b,f,B,side)==null&&b.post.offer(b,f,B,3-side)==null,"ally and battle roster");
        check(b.post.take(b,f,A,side,letter)&&save(b).getInt("beforeReedPost")==19&&
                b.post.deliver(b,f,A,f.batch())==PAID,"post above payroll");
        b=read(save(b));
        check(b.payments.paid(A,pay.victory())&&b.coins(A)==16&&f.service(A,side).merit()==1&&
                f.service(A,side).rank()==ReedService.Rank.REGULAR,"separate silver and merit");
    }
    private static void history()throws IOException{
        var b=new VoyageBook();var f=open();
        var order=b.orders.quote(b,A,100);
        check(b.orders.act(b,A,100,order,GrainOrders.Act.SIGN)==GrainOrders.Result.OK,"existing order");
        var previous=b.orders.view(A);
        f.step(END,false,0);
        var q=b.post.offer(b,f,A,2);
        check(b.post.take(b,f,A,2,q),"accept");
        b.credit(A,Long.MAX_VALUE-b.coins(A));
        b=read(save(b));
        check(b.post.deliver(b,f,A,q.battle())==FULL&&b.post.held(A).equals(q)&&
                b.coins(A)==Long.MAX_VALUE,"full wallet");
        b.credit(A,-4);
        check(b.post.deliver(b,f,A,q.battle())==PAID&&b.coins(A)==Long.MAX_VALUE&&
                previous.equals(b.orders.view(A)),"exact fit, grain order retained");
        corrupt(b,t->t.putInt("version",19));
        corrupt(b,t->t.putInt("version",21));
        corrupt(b,t->t.remove("reedPost"));
        corrupt(b,t->t.putInt("beforeReedPost",20));
        corrupt(b,t->t.getCompound("reedPost").putUUID("courier",B));
        corrupt(b,t->t.getCompound("reedPost").putUUID("battle",B));
        corrupt(b,t->t.getCompound("reedPost").putLong("opened",0));
        corrupt(b,t->t.getCompound("reedPost").putUUID("world",B));
        corrupt(b,t->t.getCompound("reedPost").putInt("winner",3));
        corrupt(b,t->t.getCompound("reedPost").putInt("ranks",4));
        corrupt(b,t->t.getCompound("reedPost").putInt("redLoss",-1));
        corrupt(b,t->t.getCompound("reedPost").putInt("bayLoss",2));
        corrupt(b,t->t.getCompound("reedPost").putInt("pay",0));
        corrupt(b,t->t.getCompound("reedPost").remove("signed"));
        corrupt(b,t->t.getCompound("reedPost").putString("extra","future"));
    }
    private static void language()throws IOException{
        for(String locale:new String[]{"zh_cn","en_us"}){
            String resource="/assets/crownatlas/lang/"+locale+".json";
            try(var r=new InputStreamReader(ReedPostCheck.class.getResourceAsStream(resource),StandardCharsets.UTF_8)){
                var lang=JsonParser.parseReader(r).getAsJsonObject();
                for(String key:"take record ask held show offer give paid full stale hint".split(" ")){
                    String value=lang.get("journey.crownatlas.front.post."+key).getAsString();
                    int slots=switch(key){case "record"->4;case "paid","hint"->2;case "take","ask","held","offer"->1;default->0;};
                    check(!value.isBlank()&&value.split("%s",-1).length==slots+1,locale+" "+key);
                }
            }
        }
    }
    public static void main(String... args)throws IOException{
        language();civilian();unresolved();late();history();
        for(int side=1;side<=2;side++)for(int size:new int[]{2,3,6,7})formations(side,size);
        System.out.println("REED_POST_OK checks="+checks+" compressed="+reads+" rejected="+rejected+
                " ranks=2/3/6/7 return=6-1-1+4");
    }
}
