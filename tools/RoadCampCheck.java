package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.EscortLedger.*;

/** Independent of rendering, mob motion and world loading. */
public final class RoadCampCheck {
    private static final UUID HOST=new UUID(81,12);
    private static int checks,roundTrips;
    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
        checks++;
    }
    private static CompoundTag save(RoadCamp camp){return camp.save(new CompoundTag());}
    private static RoadCamp again(RoadCamp camp)throws IOException{
        var data=save(camp);
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(data,out);
        var after=RoadCamp.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(after.count()==camp.count()&&save(after).equals(data),"camp round trip");
        roundTrips++;
        return after;
    }
    private static Company departed(VoyageBook book){
        var ledger=book.escorts;
        var c=ledger.view(HOST);
        check(ledger.act(book,HOST,Place.FARM,Act.START,0,c.revision,book.coins(HOST),0,2,true)==Answer.OK,"hire");
        c=ledger.live(HOST);
        c.metres=EscortTrail.route(false).fork();
        c.advance(Stage.FORK);
        check(ledger.act(book,HOST,Place.FIELD,Act.DIRECT,0,c.revision,book.coins(HOST),0,2,true)==Answer.OK,"direct");
        c.metres+=12;
        return c;
    }
    private static void encounters()throws Exception{
        var b=new VoyageBook();
        var camp=new RoadCamp();
        check(camp.count()==3,"fresh camp");
        camp.report(3,0,0,10);
        camp.report(3,FULL,0,11); // stale body cannot heal a corpse
        camp.report(4,7.5f,4,12);
        camp.report(4,18,1,13);
        camp=again(camp);
        check(camp.count()==2&&camp.hp(3)==0&&camp.hp(4)==7.5f&&camp.arrows()==4,"wounded outside a job");
        var c=departed(b);
        check(camp.deploy(c,true)&&c.stage==Stage.FIGHT&&c.hp[3]==0&&c.hp[4]==7.5f&&c.hp[5]==FULL&&c.arrowsSpent==4,
                "hand-off replaced a survivor");
        camp.report(5,0,0,21);
        var stored=b.save(new CompoundTag()); // camp kill reached disk before the contract
        var loaded=VoyageBook.read(stored);
        check(!loaded.locked(),"contact contract unreadable");
        c=loaded.escorts.live(HOST);
        camp.resume(c,22);
        check(c.hp[5]==0&&c.hp[4]==7.5f&&c.arrowsSpent==4,"split save healed an enemy");
        var first=c.run;
        check(loaded.escorts.act(loaded,HOST,Place.FIELD,Act.ABORT,0,c.revision,loaded.coins(HOST),0,2,true)==Answer.OK,"abort");
        camp=again(camp);
        check(loaded.coins(HOST)==6&&camp.count()==1&&c.failed==1,"abandonment changed money or picket");
        c=departed(loaded);
        check(!c.run.equals(first)&&camp.deploy(c,true)&&c.hp[3]==0&&c.hp[4]==7.5f&&c.hp[5]==0&&c.arrowsSpent==4,"retry revived men");
        camp.report(4,0,5,90);
        camp=again(camp);
        check(camp.count()==0&&camp.arrows()==0,"last death not durable");
        camp.resume(c,100);
        check(c.hp[4]==0&&c.arrowsSpent==0,"dead bowman restored");
        loaded.escorts.close(loaded,c,Result.MULE,100);
        c=departed(loaded);
        check(!camp.deploy(c,true)&&c.stage==Stage.CLEAR&&!c.woods&&c.hp[3]+c.hp[4]+c.hp[5]==0,"empty fight");
        check(!c.spoils&&!c.clearAmbush()&&RoadSpoils.offer(c,new CompoundTag())==null,"second loot from empty road");
        check(!VoyageBook.read(loaded.save(new CompoundTag())).locked(),"quiet road invalidated shared ledger");
        c.metres=EscortTrail.route(false).length();c.advance(Stage.ARRIVED);
        long revision=c.revision;
        check(loaded.escorts.act(loaded,HOST,Place.SHELTER,Act.GIVE,0,revision,6,0,2,true)==Answer.OK,"payment");
        check(loaded.escorts.act(loaded,HOST,Place.SHELTER,Act.GIVE,0,revision,6,0,2,true)==Answer.CHANGED,"second payment");
        check(loaded.coins(HOST)==15&&c.delivered==1&&c.failed==2,"wrong final balance");
        long due=90+RoadCamp.PEACE;
        check(!camp.returnIfAway(due-1,true,false)&&!camp.returnIfAway(due,false,false)&&
                !camp.returnIfAway(due,true,true)&&!camp.returnIfAway(0,true,false),"early or visible refill");
        check(camp.returnIfAway(due,true,false)&&!camp.returnIfAway(due,true,false)&&again(camp).count()==3,"reoccupation");
    }
    private static CompoundTag escortRow(CompoundTag root){
        return root.getCompound(EscortSave.KEY).getList("records",Tag.TAG_COMPOUND).getCompound(0);
    }
    private static void rejected(CompoundTag saved,Consumer<CompoundTag> mutate){
        var copy=saved.copy();
        mutate.accept(escortRow(copy));
        check(VoyageBook.read(copy).locked(),"invalid passage accepted: "+escortRow(copy));
    }
    // The freight ledger may reach disk before the camp, or an unreadable
    // camp may become available again. Neither event is a battle.
    private static void passage()throws Exception{
        for(int variant=0;variant<3;variant++){
            var book=new VoyageBook();
            var c=departed(book);
            var run=c.run;
            var live=new RoadCamp();
            live.report(3,0,0,2);
            live.report(BOWMAN,7.5f,4,3);
            var before=save(live);
            var post=switch(variant){
                case 0->RoadCamp.read(new CompoundTag());
                case 1->again(live);
                default->{
                    var empty=new RoadCamp();
                    for(int i=GUARDS;i<MULE;i++)empty.report(i,0,0,4);
                    yield empty;
                }
            };
            check(!post.deploy(c,variant==2)&&c.stage==Stage.CLEAR&&c.passed,"missing passage");
            for(var stage:new Stage[]{Stage.CLEAR,Stage.ARRIVED}){
                if(stage==Stage.ARRIVED){c.metres=EscortTrail.route(false).length();c.advance(stage);}
                var saved=book.save(new CompoundTag());
                check(run.equals(escortRow(saved).getUUID("passedFor")),"wrong run");
                rejected(saved,t->t.putInt("passedFor",1));
                rejected(saved,t->t.putUUID("passedFor",new UUID(7,12)));
                rejected(saved,t->t.putUUID("publicFor",run));
                rejected(saved,t->t.putUUID("spoilsFor",run));
                rejected(saved,t->{
                    var item=new CompoundTag();item.putUUID("run",run);item.putByte("kind",(byte)1);
                    var items=new ListTag();items.add(item);t.put("recovered",items);
                });
                book=VoyageBook.read(saved);
                check(!book.locked()&&book.save(new CompoundTag()).equals(saved),"lost passage");
                c=book.escorts.live(HOST);
                check(c.stage==stage&&c.passed&&!c.canRecover()&&!c.clearAmbush()&&
                        RoadSpoils.offer(c,new CompoundTag())==null,"passage earned loot");
                var restored=again(live);
                restored.resume(c,80);restored.resume(c,81);
                check(!restored.isDirty()&&save(restored).equals(before),"passage cleared restored camp");
            }
            long rev=c.revision;
            check(book.escorts.act(book,HOST,Place.SHELTER,Act.GIVE,0,rev,6,0,2,true)==Answer.OK,"lost pay");
            check(book.escorts.act(book,HOST,Place.SHELTER,Act.GIVE,0,rev,6,0,2,true)==Answer.CHANGED&&
                    book.coins(HOST)==15&&!c.passed&&!escortRow(book.save(new CompoundTag())).contains("passedFor"),"duplicate pay");
            var next=departed(book);
            check(!next.passed&&!next.run.equals(run)&&live.deploy(next,true)&&next.hp[3]==0&&
                    next.hp[BOWMAN]==7.5f&&next.arrowsSpent==4,"second trip skipped post");
        }
    }
    private static void oldJobs()throws Exception{
        var b=new VoyageBook();
        var old=departed(b);
        old.advance(Stage.FIGHT);old.hp[3]=9;old.hp[4]=15;old.arrowsSpent=6;
        var tag=b.save(new CompoundTag());
        var loaded=VoyageBook.read(tag);
        var c=loaded.escorts.live(HOST);
        var camp=new RoadCamp();
        camp.resume(c,55);
        check(camp.count()==2&&camp.hp(5)==0&&camp.arrows()==6&&camp.hp(3)==9,"added a third guard to an old fight");
        check(loaded.save(new CompoundTag()).equals(tag),"altered old jobs");
        for(int i=3;i<=4;i++)c.drop(i);
        camp.resume(c,56);
        check(again(camp).count()==0,"old battle with both enemies fallen");
        c.advance(Stage.CLEAR);
        var finished=new RoadCamp();
        finished.resume(c,60);
        check(finished.count()==0,"old battle already cleared");
        var untouched=new RoadCamp();
        c.woods=true;untouched.resume(c,70);
        check(untouched.count()==3&&!untouched.isDirty(),"detour cleared the post");
        c.woods=false;c.stage=Stage.DIRECT;
        check(!untouched.deploy(c,false)&&c.stage==Stage.CLEAR,"blocked post created combatants");
        check(!c.spoils&&!c.clearAmbush()&&RoadSpoils.offer(c,new CompoundTag())==null,"loot from blocked post");
        untouched=again(untouched);untouched.resume(c,75);
        check(untouched.count()==3,"blocked post counted as a kill");
        // A different contract was cleared, but only its main ledger reached
        // disk. The previous bypass must not revive its dead opponents.
        var later=departed(new VoyageBook());
        check(new RoadCamp().deploy(later,true),"missing later fight");
        for(int i=GUARDS;i<MULE;i++)later.drop(i);
        check(later.clearAmbush()&&later.spoils&&RoadSpoils.offer(later,new CompoundTag())!=null,"victory lost its loot");
        untouched.resume(later,99);
        check(again(untouched).count()==0,"split save reused a bypass");
        var stale=new RoadCamp();
        stale.report(3,18,0,78);
        later.advance(Stage.ARRIVED);
        stale=again(stale);stale.resume(later,102);
        check(again(stale).count()==0,"arrival lost to an older camp save");
    }
    private static void damaged(Consumer<CompoundTag> alter){
        var tag=save(new RoadCamp());
        alter.accept(tag);
        var camp=RoadCamp.read(tag);
        camp.report(4,0,0,10);
        check(camp.count()==RoadCamp.BROKEN&&!camp.returnIfAway(999_999,true,false)&&save(camp).equals(tag),"damaged camp rewritten");
    }
    private static void casualties()throws Exception{
        // Every possible survivor roster after an unsigned encounter. Abort
        // while that roster is in the column, reload and try again.
        for(int dead=0;dead<8;dead++){
            var camp=new RoadCamp();
            for(int i=GUARDS;i<MULE;i++){
                boolean killed=(dead&(1<<(i-GUARDS)))!=0;
                camp.report(i,killed?0:12.5f,i==BOWMAN?QUIVER:0,21+i);
            }
            int alive=3-Integer.bitCount(dead);
            camp=again(camp);
            var book=new VoyageBook();
            for(int trip=0;trip<2;trip++){
                var c=departed(book);
                check(camp.deploy(c,true)==(alive>0)&&camp.count()==alive,"unexpected surviving roster");
                var loaded=VoyageBook.read(book.save(new CompoundTag()));
                check(!loaded.locked(),"save refused a partial roster");
                c=loaded.escorts.live(HOST);
                camp.resume(c,40+trip);
                for(int i=GUARDS;i<MULE;i++)check(c.hp[i]==camp.hp(i),"resurrected on reload "+dead+"/"+i);
                check(c.arrowsSpent==((dead&2)==0?QUIVER:0),"replenished bowman");
                loaded.escorts.close(loaded,c,Result.FLED,41+trip);
                check(loaded.coins(HOST)==6&&c.dead==0&&c.failed==trip+1&&c.delivered==0,"charged for raider death");
                book=loaded;camp=again(camp);
            }
        }
        var late=new RoadCamp();
        for(int i=GUARDS;i<MULE;i++)late.report(i,0,0,Long.MAX_VALUE-1);
        check(!again(late).returnIfAway(Long.MAX_VALUE,true,false),"time overflow replenished the camp");
    }
    private static void trail(){
        var route=EscortTrail.route(true);
        for(double d=route.fork();d<=route.merge();d+=.05){
            for(double side:new double[]{-1,0,1}){
                var p=route.at(d,side);
                check(!RoadWatch.exposed(p.x(),p.z()),"woodland trigger at "+p);
            }
        }
        var fork=route.at(route.fork());
        var road=EscortTrail.route(false).at(route.fork()+12);
        check(!RoadWatch.exposed(fork.x(),fork.z())&&RoadWatch.exposed(road.x(),road.z()),"no choice of route");
        for(int i=3;i<MULE;i++){
            var post=RoadWatch.post(i);
            check(Math.hypot(post.x()-fork.x(),post.z()-fork.z())>15&&post.z()>2,"picket too near fork");
        }
    }
    private static void riposte(){
        for(int slot=0;slot<MULE;slot++){
            boolean blade=slot==3||slot==5;
            check(EscortMarch.defends(slot,0,1,225)==blade,"wrong defender or minimum distance "+slot);
            check(EscortMarch.defends(slot,40,2.6*2.6,900)==blade,"wrong last counter tick "+slot);
            check(!EscortMarch.defends(slot,-1,1,226)&&!EscortMarch.defends(slot,41,1,226),"old injury "+slot);
            check(!EscortMarch.defends(slot,1,Math.nextUp(2.6*2.6),226)&&
                    !EscortMarch.defends(slot,1,1,Math.nextUp(900d))&&
                    !EscortMarch.defends(slot,1,1,Math.nextDown(225d)),"pursuit outside self-defence limits "+slot);
        }
    }
    private static void forkReport(){
        // Unseen is never "clear". Presence at an unseen post must not
        // change the number returned for the bodies actually observed.
        for(boolean fire:new boolean[]{false,true}){
            check(RoadWatch.reportCount(RoadCamp.LEGACY,0,fire)==RoadCamp.LEGACY,"public world");
            check(RoadWatch.reportCount(RoadCamp.BROKEN,0,fire)==RoadCamp.BROKEN,"broken camp");
            check(RoadWatch.reportCount(0,0,fire)==(fire?0:-3),"unobserved empty camp");
            for(int live=1;live<=3;live++){
                check(RoadWatch.reportCount(live,0,fire)==-3,"unseen picket");
                for(int visible=1;visible<=live;visible++)
                    check(RoadWatch.reportCount(live,visible,fire)==visible,"revealed a hidden watchman");
            }
        }
        check(RoadWatch.reportCount(0,1,true)==-3,"inconsistent cold fire");
        check(SurveyWalk.actorRadius(-1,80)==0&&SurveyWalk.actorRadius(80,0)==0,"stale observer");
        check(SurveyWalk.actorRadius(112,112)==64&&SurveyWalk.actorRadius(80,80)==64,"body tracking cap");
        check(SurveyWalk.actorRadius(80,32)==32&&SurveyWalk.actorRadius(24,80)==24,"weather transition");
        check(SurveyWalk.actorRadius(80,12)==12,"underground observer");
        for(int i=GUARDS;i<MULE;i++){
            var at=RoadWatch.post(i);
            check(ChartSight.loaded((x,z)->true,68.5,2.1,at.x(),at.z()),"visible fork post");
            check(!ChartSight.loaded((x,z)->x!=5,68.5,2.1,at.x(),at.z()),"ray crossed missing chunk");
            check(!ChartSight.loaded((x,z)->true,.5,45.5,at.x(),at.z()),"saw picket from Martin");
        }
    }
    private static void failedRead()throws IOException{
        var dir=Files.createTempDirectory("picket-read-");
        var file=dir.resolve("crownatlas_green_picket.dat");
        try{
            check(RoadCamp.missing(file).count()==3&&Files.notExists(file),"new camp unavailable");
            for(var bytes:new byte[][]{{},{31,(byte)139,8,0}}){
                Files.write(file,bytes);
                var camp=RoadCamp.missing(file);
                check(camp.count()==RoadCamp.BROKEN&&!camp.returnIfAway(999_999,true,false),"reset unreadable camp");
                camp.report(GUARDS,0,0,22);
                camp.setDirty();
                camp.save(file.toFile());
                check(Arrays.equals(bytes,Files.readAllBytes(file))&&RoadCamp.missing(file).count()==RoadCamp.BROKEN,
                        "overwrote unreadable camp");
            }
            var future=save(new RoadCamp());
            future.putInt("format",999);
            future.putString("unknown","keep");
            var outer=new CompoundTag();
            outer.put("data",future);
            outer.putInt("DataVersion",3465);
            outer.putString("extra","preserve entire file");
            NbtIo.writeCompressed(outer,file.toFile());
            byte[] before=Files.readAllBytes(file);
            var camp=RoadCamp.read(NbtIo.readCompressed(file.toFile()).getCompound("data"));
            camp.setDirty();
            camp.save(file.toFile());
            check(camp.count()==RoadCamp.BROKEN&&Arrays.equals(before,Files.readAllBytes(file))&&
                    save(camp).equals(future),"rewrote future format");
        }finally{
            Files.deleteIfExists(file);
            Files.delete(dir);
        }
    }
    public static void main(String[] args)throws Exception{
        failedRead();
        trail();encounters();oldJobs();passage();casualties();riposte();forkReport();
        damaged(t->t.putInt("format",2));damaged(t->t.putBoolean("extra",false));
        damaged(t->t.remove("guard0"));damaged(t->t.putFloat("guard2",21));
        damaged(t->t.putDouble("guard2",20));damaged(t->t.putLong("relief",12));
        damaged(t->t.putInt("spent",9));
        damaged(t->t.putString("bypass","broken"));
        damaged(t->{t.putInt("spent",4);t.putFloat("guard1",0);});
        damaged(t->{for(int i=0;i<3;i++)t.putFloat("guard"+i,0);});
        System.out.println("Road camp OK: "+checks+" checks, "+roundTrips+" compressed snapshots");
    }
}
