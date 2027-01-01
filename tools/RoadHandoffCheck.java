package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import static cn.crownatlas.EscortLedger.*;

/**
 * Standalone .119/.130 ledger probe. Fixed inputs are route progress, the initial
 * camp result, and a living owner near a loaded mule with a free slot. Nothing
 * here runs LAN, spawns mobs, claims to insert items or drives a server tick.
 */
public final class RoadHandoffCheck {
    private static final UUID HOST=new UUID(119,7), FIELD=new UUID(119,8);
    private static final EscortTrail.Path PATH=EscortTrail.route(false);
    private static int checks,loads,differences;
    private VoyageBook book=new VoyageBook();
    private RoadCamp camp=new RoadCamp();
    private CompoundTag player=new CompoundTag();
    private Company team(){return book.escorts.live(HOST);}
    private CompoundTag post(){return camp.save(new CompoundTag());}
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static void observe(String name,boolean isolated,String facts){
        if(!isolated)differences++;
        System.out.println("ROAD_HANDOFF case="+name+" isolated="+isolated+" "+facts);
    }
    private static CompoundTag copy(CompoundTag tag)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,out);
        var saved=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        check(tag.equals(saved),"NBT round trip");
        return saved;
    }
    private void reload()throws IOException{
        var b=book.save(new CompoundTag());
        var p=post();
        book=VoyageBook.read(copy(b));
        camp=RoadCamp.read(copy(p));
        player=copy(player);
        check(!book.locked()&&camp.count()>=0&&book.save(new CompoundTag()).equals(b)&&
                post().equals(p)&&HOST.equals(team().owner),"noncanonical save");
        loads++;
    }
    private void act(Act a,long now){
        var place=switch(a){case START->Place.FARM;case GIVE->Place.SHELTER;default->Place.FIELD;};
        var c=book.escorts.view(HOST);
        check(book.escorts.act(book,HOST,place,a,0,c.revision,book.coins(HOST),now,
                book.grainPrice(now),true)==Answer.OK,"action "+a);
    }
    private void at(double distance){
        var p=PATH.at(distance);
        team().metres=distance;
        team().feet[MULE]=new Spot(p.x(),p.y(),p.z(),p.yaw());
    }
    private void direct(boolean published){
        act(Act.START,3000);
        var c=team();
        for(int i=0;i<MEAL;i++)c.stepClock();
        at(PATH.fork());c.advance(Stage.FORK);
        act(Act.DIRECT,4300);
        at(EscortMarch.legEnd(c.stage,PATH));
        check(!c.woods&&c.stage==Stage.DIRECT&&c.hp[MULE]==FULL&&c.count()==0&&
                !c.spoils&&c.run!=null&&!c.run.equals(FIELD)&&c.ate&&c.absent==0&&
                Math.abs(c.feet[MULE].x()-85.5)<1e-6,"direct contact");
        // RoadWatch.tick resets camp to null after publication. Only that branch
        // of meet() runs here. No player or herd is read by that branch.
        if(published){
            new RoadWatch().meet(null,c,null);
            check(c.stage==Stage.FIGHT&&c.hp[3]==FULL&&c.hp[4]==FULL&&c.hp[5]==0&&
                    !c.spoils&&c.arrowsSpent==0&&!c.clearAmbush(),"live public pair");
        }else{
            boolean occupied=camp.count()>0;
            check(camp.deploy(c,occupied)==occupied&&c.stage==(occupied?Stage.FIGHT:Stage.CLEAR),
                    "private encounter");
        }
    }
    private Answer take(RoadSpoils q,boolean near,boolean room){
        return RoadSpoils.take(book,HOST,player,q,Place.FIELD,Act.TAKE_BLADE,0,
                team().revision,book.coins(HOST),near,room);
    }
    private void vacant(boolean published)throws IOException{
        for(int i=GUARDS;i<MULE;i++)camp.report(i,0,0,900+i);
        check(camp.leaveFind(HOST,FIELD),"initial find");
        var c=book.escorts.view(HOST);
        var find=RoadSpoils.wild(camp,c,player);
        check(find!=null&&RoadSpoils.collect(book,HOST,player,find,camp,Place.FIELD,Act.TAKE_BOW,
                0,c.revision,6,true,true)==Answer.OK,"original bow receipt");
        reload();
        var empty=post();
        check(camp.count()==0&&camp.find()==null&&team().finds==1&&team().recovered.size()==1&&
                team().recovered.get(FIELD)==2&&RoadSpoils.wild(camp,team(),player)==null&&
                !camp.returnIfAway(3000,true,false),"private post not empty");
        direct(published);
        UUID run=team().run;
        reload();
        check(empty.equals(post())&&run.equals(team().run)&&team().hp[MULE]==FULL&&team().feet[MULE]!=null&&
                team().stage==(published?Stage.FIGHT:Stage.CLEAR)&&!team().spoils&&
                RoadSpoils.offer(team(),player)==null,"pre-merge");
        // No combat, no c.drop calls or damage reports since signing. The first
        // private tick resumes before Line.step snapshots its initially empty herd.
        camp.resume(team(),4600);
        boolean win=team().clearAmbush();
        var extra=RoadSpoils.offer(team(),player);
        check(post().equals(empty)&&book.coins(HOST)==6&&!team().clearAmbush(),"repeat victory");
        if(extra!=null){
            check(win&&run.equals(extra.run())&&extra.attempt()==1&&HOST.equals(extra.owner())&&
                    take(extra,false,true)==Answer.DISTANT&&take(extra,true,false)==Answer.PACK_FULL,
                    "freight quote or guards");
            check(take(extra,true,true)==Answer.OK,"extra receipt not redeemable");
            reload();
            check(team().recovered.get(run)==1&&take(extra,true,true)==Answer.CHANGED&&
                    RoadSpoils.offer(team(),player)==null,"receipt replay");
        }
        act(Act.ABORT,4620);
        reload();
        var stamps=player.getCompound(Player.PERSISTED_NBT_TAG);
        check(team().failed==1&&team().delivered==0&&team().last==Result.FLED&&book.coins(HOST)==6&&
                team().finds==1&&team().recovered.get(FIELD)==2&&team().recovered.size()==(extra==null?1:2)&&
                stamps.getCompound("crownatlas:picket_spoils").getUUID("run").equals(FIELD)&&
                (extra==null?!stamps.contains("crownatlas:road_spoils"):
                run.equals(stamps.getCompound("crownatlas:road_spoils").getUUID("run")))&&
                post().equals(empty),"after abort");
        boolean ok=!win&&extra==null&&team().recovered.size()==1;
        if(!published)check(ok,"private empty road issued loot");
        observe(published?"PUBLIC_LIVE_ON_EMPTY":"PRIVATE_EMPTY",ok,
                "newVictory="+win+" freightClaim="+(extra!=null)+" receipts="+team().recovered.size()+" silver=6");
    }
    private String guards(){return camp.hp(3)+"/"+camp.hp(4)+"/"+camp.hp(5);}
    private void wounded(Stage saved,Result closed)throws IOException{
        camp.report(3,14,0,900);
        var original=post();
        direct(true);
        var c=team();
        if(saved==Stage.CLEAR||saved==Stage.ARRIVED||closed==Result.DELIVERED){
            check(c.drop(3)&&c.drop(4)&&c.clearAmbush(),"genuine public victory");
            if(saved!=Stage.CLEAR){at(PATH.length());c.advance(Stage.ARRIVED);}
        }
        if(closed==Result.FLED)act(Act.ABORT,5500);
        if(closed==Result.DELIVERED)act(Act.GIVE,5500);
        if(closed==Result.MULE){
            check(c.drop(MULE),"mule loss");
            book.escorts.close(book,c,closed,5500);
        }
        reload();
        check(original.equals(post())&&team().stage==saved&&team().last==closed,"pre-rejoin");
        String before=guards();
        if(team().active())camp.resume(team(),5600);
        boolean untouched=original.equals(post())&&(saved!=Stage.FIGHT||
                team().hp[3]==FULL&&team().hp[4]==FULL&&team().hp[5]==0);
        if(team().active())act(Act.ABORT,5610);
        reload();
        long cash=closed==Result.DELIVERED?15:6;
        check(book.coins(HOST)==cash&&team().delivered+team().failed==1&&team().recovered.isEmpty()&&
                camp.find()==null,"wrong payment or unsolicited receipt");
        if(saved==Stage.HOME)check(untouched,"closed contract changed camp");
        observe("PUBLIC_"+saved+"_"+closed,untouched&&original.equals(post()),
                "camp="+before+"->"+guards()+" silver="+cash);
    }
    private void privateLastHit()throws IOException{
        direct(false);
        for(int i=GUARDS;i<MULE;i++){
            check(team().drop(i),"private damage");
            camp.report(i,0,0,4510+i);
        }
        reload();
        camp.resume(team(),4600);
        check(team().clearAmbush()&&RoadSpoils.offer(team(),player)!=null&&
                !team().clearAmbush(),"legitimate final blow lost");
    }
    public static void main(String[] args)throws IOException{
        boolean diagnostic=args.length==1&&"--observe".equals(args[0]);
        if(args.length!=0&&!diagnostic)throw new IllegalArgumentException("expected [--observe]");
        check(PassengerPlan.solo(false,true,false,1,true,true)&&
                !PassengerPlan.solo(false,true,true,1,true,true),"host-only LAN distinction");
        new RoadHandoffCheck().privateLastHit();
        for(boolean published:new boolean[]{false,true})new RoadHandoffCheck().vacant(published);
        for(var s:new Stage[]{Stage.FIGHT,Stage.CLEAR,Stage.ARRIVED})
            new RoadHandoffCheck().wounded(s,Result.NONE);
        for(var result:new Result[]{Result.FLED,Result.MULE,Result.DELIVERED})
            new RoadHandoffCheck().wounded(Stage.HOME,result);
        System.out.println("ROAD_HANDOFF_RULES mode="+(diagnostic?"observe":"strict")+" checks="+checks+
                " reloads="+loads+" differences="+differences+" realLAN=false inventory=false");
        if(!diagnostic&&differences>0)throw new AssertionError("public/private crossover: "+differences);
    }
}
