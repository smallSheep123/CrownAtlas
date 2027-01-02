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
        camp.remember(4,new RoadReserve(HOST,4));
        check(camp.effort(HOST,4)==null&&!camp.isDirty(),"exposed a broken reserve");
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
    private static void reserves()throws Exception{
        var camp=new RoadCamp();
        var initial=save(camp);
        var other=new UUID(81,13);
        var bow=new RoadReserve(HOST,BOWMAN);
        camp.remember(BOWMAN,bow);
        check(!camp.isDirty()&&initial.equals(save(again(camp)))&&camp.effort(HOST,BOWMAN)==null,"rewrote old post");
        bow.advance(982,false);
        check(bow.commit(true)&&!bow.commit(true),"duplicate first release");
        camp.report(BOWMAN,20,1,982);
        camp.setDirty(false);
        camp.remember(BOWMAN,bow);
        check(camp.isDirty(),"shot not marked");
        camp.setDirty(false);
        camp.remember(BOWMAN,bow);
        check(!camp.isDirty(),"unchanged post marked");
        bow.advance(983,false);bow.advance(984,false);
        check(Arrays.equals(save(camp).getLongArray("effort4"),new long[]{80,4,1,0,23,0,0}),"live alias");
        camp.remember(BOWMAN,bow);
        var data=save(camp);
        var loaded=RoadCamp.read(data);
        data.getLongArray("effort4")[0]=0;
        long[] exit={80,2,1,0,21,0,0}; // First shot, two idle ticks, then save.
        for(var old:new RoadCamp[]{camp,loaded,again(loaded)}){
            var rebuilt=old.effort(other,BOWMAN);
            rebuilt.advance(90_000,false);
            rebuilt.advance(90_000,false);
            check(Arrays.equals(rebuilt.save(),exit)&&old.arrows()==1&&old.hp(BOWMAN)==20,"free rest or NBT alias");
            for(int step=1;step<=21;step++){
                rebuilt.advance(90_000+step,false);
                check(rebuilt.canDraw()==(step==21),"reload window "+step);
                if(step==2||step==3||step==11||step==12)
                    check(rebuilt.points()==(step==2?80:step==3?82:step==11?98:100),"idle point "+step);
            }
            check(Arrays.equals(save(old).getLongArray("effort4"),exit),"reused a live reserve");
        }
        bow.changeWeapon();
        camp.remember(BOWMAN,bow);
        var swordsman=new RoadReserve(HOST,3);
        swordsman.advance(300,false);
        check(swordsman.commit(false),"unpaid slash");
        camp.remember(3,swordsman);
        camp.remember(5,bow);
        camp=again(camp);
        var blade=camp.effort(other,BOWMAN);
        var sword=camp.effort(other,3);
        for(int step=0;step<=40;step++){
            blade.advance(12_000+step,false);
            sword.advance(12_000+step,false);
            check(blade.keepBlade()==(step<40)&&blade.canDraw()==(step==40)&&sword.recovering()==(step<13),
                    "switched or struck early "+step);
        }
        check(camp.effort(other,5)==null&&!camp.returnIfAway(99_999,true,false),"borrowed another slot");
        camp.report(3,0,0,400);
        camp.remember(3,swordsman);
        check(!save(camp).contains("effort3")&&camp.effort(HOST,3)==null,"resurrected sword");
        camp.report(5,0,0,400);
        check(camp.patrol.deploy(new UUID(80,14),500,true),"patrol");
        camp=again(camp);
        check(save(camp).getInt("format")==2&&!camp.patrol.update(639,camp,false)&&camp.patrol.update(640,camp,false)
                &&!camp.patrol.update(640,camp,false)&&camp.hp(4)==14&&camp.arrows()==1
                &&Arrays.equals(camp.effort(other,4).save(),bow.save()),"remote injury changed reserve");
        camp.rememberBand();
        camp=again(camp);
        check(save(camp).getInt("format")==3&&camp.patrol.update(789,camp,false)&&camp.hp(4)==2
                &&camp.patrol.update(790,camp,false)&&camp.count()==0&&camp.arrows()==0
                &&!save(camp).contains("effort4")&&camp.clearedAt(790),"remote death left a reserve");
        check(camp.returnIfAway(48_790,true,false)&&again(camp).effort(other,4)==null,"replacement inherited fatigue");
    }
    private static void protectedPass()throws Exception{
        var old=new RoadCamp();
        var archer=RoadReserve.restore(HOST,4,new long[]{80,4,1,0,23,0,0});
        old.remember(4,archer);
        check(!old.isDirty(),"cooldown without an arrow");
        old.report(4,8,1,3);
        old.remember(4,archer);
        var c=departed(new VoyageBook());
        check(!old.deploy(c,false),"obstructed convoy forced a fight");
        var copy=again(old);
        copy.resume(c,50);
        check(!copy.isDirty()&&copy.hp(4)==8&&copy.arrows()==1&&
                Arrays.equals(copy.effort(HOST,4).save(),archer.save()),"bypass reset an opponent");
        // A passage receipt stays with its run. Only a separate encounter
        // can provide a real FIGHT roster for the mixed-save cases below.
        var fight=departed(new VoyageBook());
        var earlier=new RoadCamp();
        earlier.report(4,12,0,1);
        check(earlier.deploy(fight,true)&&fight.stage==Stage.FIGHT&&fight.hp[4]==12&&
                fight.arrowsSpent==0,"second encounter");
        fight.publicFight=true;
        copy.resume(fight,51);
        check(!copy.isDirty()&&save(copy).equals(save(old))&&fight.hp[4]==12,"public fight changed private post");
        fight.publicFight=false;fight.woods=true;
        copy.resume(fight,52);
        check(!copy.isDirty()&&save(copy).equals(save(old))&&fight.hp[4]==12,"detour changed private post");
        fight.woods=false;
        for(long t=53;t<=54;t++){
            copy.resume(fight,t);
            check(fight.hp[3]==20&&fight.hp[4]==8&&fight.hp[5]==20&&fight.arrowsSpent==1&&
                    fight.effort[4]==null&&!copy.isDirty()&&save(copy).equals(save(old)),
                    "split post invented an order or lost a survivor");
        }
    }
    private static void splitFight()throws Exception{
        var camp=new RoadCamp();
        var book=new VoyageBook();
        var c=departed(book);
        check(camp.deploy(c,true),"no encounter");
        var empty=book.save(new CompoundTag());
        var bow=c.effort[4]=new RoadReserve(c.run,4);
        var blade=c.effort[3]=new RoadReserve(c.run,3);
        var before=book.save(new CompoundTag());
        bow.advance(101,false);blade.advance(101,false);
        check(bow.commit(true)&&blade.commit(false),"missing paid actions");
        camp.report(4,20,1,101);
        camp.remember(4,bow,c.run);camp.remember(3,blade,c.run);
        var newer=again(camp);
        var missing=VoyageBook.read(empty).escorts.live(HOST);
        check(missing.effort[4]==null,"unexpected meter on an old contract");
        newer.resume(missing,102);
        check(missing.arrowsSpent==1&&Arrays.equals(missing.effort[4].save(),bow.save()),"absent meter reset a shot");
        var prior=VoyageBook.read(before.copy());
        check(!prior.locked(),"older book rejected");
        var restored=prior.escorts.live(HOST);
        check(restored.arrowsSpent==0&&restored.effort[3].points()==100&&restored.effort[4].canDraw(),
                "fixture already spent");
        newer.resume(restored,102);
        check(restored.arrowsSpent==1&&Arrays.equals(restored.effort[4].save(),bow.save())&&
                Arrays.equals(restored.effort[3].save(),blade.save()),"older book erased payment");
        restored.effort[4].advance(1000,false);
        restored.effort[4].advance(1001,false);
        newer.resume(restored,1002);
        check(restored.effort[4].save()[4]==22,"equal receipt rewound an order");
        newer.remember(4,restored.effort[4],restored.run);
        check(again(newer).effort(HOST,4).save()[4]==22&&bow.save()[4]==23&&
                !VoyageBook.read(prior.save(new CompoundTag())).locked(),"independent readback");
        c.arrowsSpent=2;
        for(int tick=102;tick<=124;tick++)bow.advance(tick,true);
        check(bow.commit(true),"second shot not paid");
        var later=VoyageBook.read(book.save(new CompoundTag())).escorts.live(HOST);
        var oldPost=again(camp);
        oldPost.resume(later,125);
        check(later.arrowsSpent==2&&Arrays.equals(later.effort[4].save(),bow.save())&&oldPost.arrows()==2,
                "old quiver reset a newer one");
        var different=departed(new VoyageBook());
        check(new RoadCamp().deploy(different,true)&&!c.run.equals(different.run),"new encounter");
        different.effort[4]=new RoadReserve(different.run,4);
        newer.resume(different,1003);
        check(different.arrowsSpent==1&&different.effort[3]==null&&different.effort[4].canDraw(),
                "borrowed action from another run");
        var stale=save(newer);
        newer.remember(5,blade,c.run);
        newer.remember(3,blade,different.run);
        check(stale.equals(save(newer)),"crossed identity");
        newer.remember(3,blade);
        check(!save(again(newer)).contains("effortFor3"),"free encounter claimed a run");
        newer.report(4,0,1,1004);
        check(!save(again(newer)).contains("effortFor4"),"dead receipt");
    }
    private static void splitHit()throws Exception{
        var camp=new RoadCamp();
        var book=new VoyageBook();
        var c=departed(book);
        check(camp.deploy(c,true),"hit outside the fight");
        var bow=c.effort[4]=new RoadReserve(c.run,4);
        var old=VoyageBook.read(book.save(new CompoundTag()));
        var saved=old.escorts.live(HOST);
        check(saved.hp[4]==20&&saved.effort[4].canDraw(),"old book already switched");
        bow.changeWeapon();
        camp.report(4,16,0,21);
        camp.remember(4,bow,c.run);
        camp=again(camp);
        camp.resume(saved,22);
        check(saved.hp[4]==16&&saved.effort[4].save()[5]==40&&!saved.effort[4].canDraw(),
                "hit before the first payment lost the sword");
        saved.effort[4].advance(22,false);
        saved.effort[4].advance(23,false);
        camp.resume(saved,24);
        check(saved.effort[4].save()[5]==39&&!VoyageBook.read(old.save(new CompoundTag())).locked(),
                "same wound restarted the timer");
    }
    private static void lastReceipt()throws Exception{
        long limit=Long.MAX_VALUE/2;
        for(int i=3;i<=4;i++){
            var camp=new RoadCamp();
            var live=RoadReserve.restore(HOST,i,new long[]{100,0,limit-1,0,0,0,0});
            live.advance(17,false);
            check(live.commit(i==4)&&live.points()==80&&live.save()[2]==limit,"lost last receipt");
            if(i==4)camp.report(4,20,1,17);
            camp.remember(i,live);
            var last=again(camp).effort(HOST,i);
            for(int t=20;t<=50;t++)last.advance(t,false);
            var idle=last.save();
            check(idle[0]==100&&idle[4]==0&&idle[6]==0&&!last.canDraw()&&!last.commit(i==4)&&
                    last.shield(50,new UUID(9,10),5)==2&&Arrays.equals(last.save(),idle),"unreadable next receipt");
            camp.remember(i,last);
            check(Arrays.equals(again(camp).effort(HOST,i).save(),idle),"overflow on disk");
        }
    }
    private static void badReserves()throws Exception{
        long[] max={100,4,Long.MAX_VALUE/2,60,23,40,13};
        var tag=save(new RoadCamp());
        tag.putInt("spent",8);
        tag.putLongArray("effort4",max.clone());
        var old=again(RoadCamp.read(tag));
        check(old.count()==3&&old.arrows()==8&&Arrays.equals(old.effort(HOST,4).save(),max),"maximum legal values");
        for(int i=0;i<max.length;i++)for(long bad:new long[]{-1,max[i]+1}){
            var row=max.clone();
            row[i]=bad;
            damaged(t->{t.putInt("spent",1);t.putLongArray("effort4",row);});
        }
        damaged(t->t.putUUID("effortFor3",HOST));
        damaged(t->{t.putLongArray("effort3",new long[7]);t.putUUID("effortFor3",new UUID(0,0));});
        damaged(t->{t.putLongArray("effort3",new long[7]);t.putLong("effortFor3",1);});
        damaged(t->t.putLongArray("effort4",max));
        damaged(t->t.putLongArray("effort4",new long[]{100,0,0,0,0,0,0}));
        damaged(t->t.putString("effort4","unreadable"));
        damaged(t->t.putLongArray("effort4",new long[6]));
        damaged(t->t.putLongArray("effort4",new long[8]));
        damaged(t->t.putLongArray("effort2",new long[7]));
        damaged(t->t.putLongArray("effort6",new long[7]));
        damaged(t->t.putLongArray("effort3",new long[]{80,4,1,0,0,40,0}));
        damaged(t->{t.putInt("spent",1);t.putLongArray("effort5",max);});
        damaged(t->{t.putFloat("guard1",0);t.putLongArray("effort4",new long[7]);});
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
            var corrupt=save(new RoadCamp());
            corrupt.putLongArray("effort4",new long[]{80,4,1,0,24,0,0});
            var contents=new CompoundTag();
            contents.put("data",corrupt);
            contents.putInt("DataVersion",3465);
            NbtIo.writeCompressed(contents,file.toFile());
            var original=Files.readAllBytes(file);
            var broken=RoadCamp.read(NbtIo.readCompressed(file.toFile()).getCompound("data"));
            broken.setDirty();
            broken.save(file.toFile());
            check(broken.count()==RoadCamp.BROKEN&&Arrays.equals(original,Files.readAllBytes(file)),
                    "overwrote a damaged clock");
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
        reserves();protectedPass();splitFight();splitHit();lastReceipt();badReserves();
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
