package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.SandFront.*;

/** Real crossing, camp price, dual save records, field order and archery.
 * The exercise with actual arrows is regional_west_volley. */
public final class WestVolleyCheck {
    private static final UUID WORLD=new UUID(222,1),HERO=new UUID(222,2);
    private static final int MOBILIZE=64250,CALL=MOBILIZE+400,OPEN=CALL+WestClash.MUSTER;
    private static int checks,files,broken;
    private static void expect(boolean ok,String context){
        if(!ok)throw new AssertionError("volley "+checks+" "+context);
        checks++;
    }
    private static CompoundTag disk(CompoundTag t)throws IOException{
        var stream=new ByteArrayOutputStream();NbtIo.writeCompressed(t,stream);files++;
        return NbtIo.readCompressed(new ByteArrayInputStream(stream.toByteArray()));
    }
    private static CompoundTag pack(WestCampaign c){return c.save(new CompoundTag());}
    private static CompoundTag pack(VoyageBook b){return b.save(new CompoundTag());}
    private static WestCampaign load(WestCampaign c)throws IOException{
        var t=disk(pack(c));var d=WestCampaign.read(t);
        expect(!d.locked()&&t.equals(pack(d)),"campaign lost data");return d;
    }
    private static VoyageBook load(VoyageBook b)throws IOException{
        var t=disk(pack(b));var d=VoyageBook.read(t);
        expect(!d.locked()&&t.equals(pack(d)),"ledger lost data");return d;
    }
    private static void bad(CompoundTag n,Consumer<CompoundTag> breakIt)throws IOException{
        var t=n.copy();breakIt.accept(t);t=disk(t);
        if(t.contains("version")){
            var b=VoyageBook.read(t);expect(b.locked()&&t.equals(pack(b)),"unsafe wallet");
        }else{
            var c=WestCampaign.read(t);c.step(OPEN+140,new SandFront());
            expect(c.locked()&&t.equals(pack(c)),"unsafe campaign");
        }
        broken++;
    }
    private static final class Lot implements WestArrows.Stock {
        int arrows=12;
        public int arrows(int i){return i==4?arrows:0;}
        public void remove(int i,int n){expect(i==4&&n==12&&arrows==12,"double debit");arrows-=n;}
    }
    private static void sell(WestCampaign c,VoyageBook b,int side){
        int i=side==1?2:4;long at=c.fight().ended()+20;
        long before=b.coins(HERO);var lot=new Lot();
        var bid=WestArrows.quote(b,c,HERO,i,75,at,lot);
        expect(c.pending()==null&&bid!=null&&lot.arrows==12,"real quote");
        expect(!WestArrows.sell(b,c,HERO,i,75,at+2,lot,bid)&&c.pending()==null,"early consignment");
        expect(WestArrows.sell(b,c,HERO,i,75,at+10,lot,bid)&&lot.arrows==0&&b.coins(HERO)==before+4,
                "single shipment");
        expect(c.pending()!=null&&c.pending().side()==side&&c.pending().batch().equals(c.batch())&&
                !WestArrows.sell(b,c,HERO,i,75,at+15,lot,bid),"offer replay");
    }
    private static WestCampaign won(VoyageBook b,int side)throws IOException{
        var f=new SandFront();var c=new WestCampaign(WORLD);
        f.step(16000,true,0);c.step(16400,f,b);c.step(17400,f,b);
        var w=c.fight();expect(w.updated(side==1?3:0,0,0,null,null),"casualty");
        w.advance(18899,true,false);c.step(18900,f,b);
        expect(w.winner()==side&&c.phase()==Phase.REST&&!w.pact(),"wrong victor");
        sell(c,b,side);return load(c);
    }
    private static WestCampaign dispatch(WestCampaign c,VoyageBook b,long when){
        var f=new SandFront();
        f.step(when-400,true,0);c.step(when,f,b);
        expect(!c.locked()&&c.plan()==WestRoute.Plan.BATTLE&&c.started()==when&&
                c.pending()==null&&c.fight().opened()==when+1000,"field order");
        return c;
    }
    private static void sight(int side){
        int i=side==1?2:4,j=side==1?3:0,dir=side==1?1:-1;
        int tick=40+(4-i%4)%4;
        class Lane implements WestMelee.View {
            Vec3 start=WestMelee.goal(i,tick,true,true);
            Vec3 enemy=start.add(13*dir,0,-2);
            boolean see=true;
            public Vec3 feet(int index){return index==i?start:index==j?enemy:null;}
            public boolean hostile(int self,int other){return self==i&&other==j;}
            public boolean visible(int self,int other){return see;}
            int find(boolean ready){return WestMelee.target(i,tick,true,-1,false,-1,this,ready);}
        }
        var lane=new Lane();
        expect(lane.find(false)==-1&&lane.find(true)==j,"early target");
        lane.see=false;expect(lane.find(true)==-1,"blind shot");
        lane.see=true;lane.start=WestMelee.post(i);expect(lane.find(true)==-1,"not in firing lane");
        lane.start=WestMelee.goal(i,tick,true,true);
        lane.enemy=lane.start.add(dir*18,0,0);
        expect(lane.find(true)==-1,"pursuit entry should not interrupt firing lane");
        expect(WestMelee.target(i,tick,true,j,true,-1,lane,true)==j,"lost active draw");
        lane.enemy=WestMelee.goal(j,tick,false);
        expect(lane.start.distanceTo(lane.enemy)<=15.5&&lane.find(true)==j,"shield out of bow range");
        lane.start=WestMelee.post(i);lane.enemy=lane.start.add(dir*2,0,0);
        expect(lane.find(true)==j,"lost self-defence");
        lane.start=WestMelee.goal(i,tick,true,true);
        lane.enemy=lane.start.add(dir*26,0,0);expect(lane.find(true)==-1,"reach");
    }
    private static void exercise(int side)throws IOException{
        sight(side);
        var b=new VoyageBook();b.credit(HERO,-1);var c=won(b,side);
        b=load(b);
        expect(b.westArrows.issued()==0&&b.coins(HERO)==9&&WestArrows.sold(b,c),"receipt before issue");
        var receipt=c.pending();
        bad(pack(c),t->t.getCompound("bundle").putInt("side",3-side));
        bad(pack(c),t->t.getCompound("bundle").putUUID("field",HERO));
        bad(pack(c),t->t.getCompound("bundle").putInt("index",side==1?5:0));
        // Ordinary departures preserve exactly that consignment, never minting arrows.
        for(long now:new long[]{26400,28002,38400,50400,62400,64200}){
            c.step(now,new SandFront(),b);c=load(c);
            expect(c.fight()==null&&receipt.equals(c.pending())&&b.westArrows.issued()==0,"consumed by a crossing");
        }
        var unsent=load(b);var pending=load(c);
        var legacy=pack(c);legacy.remove("bundle");
        var blank=dispatch(WestCampaign.read(legacy),load(b),CALL);
        expect(blank.fight().supply()==null,"reclaimed a historic receipt without a manifest");
        var noBook=dispatch(load(c),new VoyageBook(),CALL);
        expect(noBook.fight().supply()==null,"gift without a sale");
        dispatch(c,b,CALL);c=load(c);b=load(b);
        expect(b.coins(HERO)==9&&b.westArrows.issued()==CALL&&WestArrows.supplied(b,c)&&
                receipt.equals(c.fight().supply())&&!c.fight().accept(receipt),"lost or duplicate issue");
        var caller=pack(c);var wallet=pack(b);
        bad(wallet,t->t.getCompound("westArrows").putUUID("recipient",HERO));
        bad(wallet,t->t.getCompound("westArrows").putLong("issued",CALL+1));
        bad(wallet,t->t.getCompound("westArrows").remove("issued"));
        bad(wallet,t->t.getCompound("westArrows").remove("recipient"));
        bad(caller,t->t.getCompound("clash").getCompound("arrows").putLong("start",CALL));
        bad(caller,t->t.getCompound("clash").getCompound("arrows").putUUID("field",HERO));
        bad(caller,t->t.put("bundle",receipt.write()));
        // Rolling back either save separately cannot resell or equip a later army.
        var staleCampaign=dispatch(load(pending),load(b),CALL+WestCampaign.PERIOD);
        expect(staleCampaign.fight().supply()==null,"old campaign with paid ledger");
        var staleBook=load(c);
        staleBook.step(OPEN,new SandFront(),unsent);
        staleBook.step(OPEN+WestClash.LIMIT,new SandFront(),unsent);
        staleBook.step(86400,new SandFront(),unsent);staleBook.step(90000,new SandFront(),unsent);
        dispatch(staleBook,unsent,91000);
        expect(staleBook.fight().supply()==null&&unsent.westArrows.issued()==0,"old ledger with progressed army");
        for(int i=0;i<WestCampaign.COUNT;i++){
            int cap=bow(i)?side(i)==side?11:8:0;
            expect(c.fight().limit(i)==cap&&c.scene.quiver(i)==cap&&
                    c.fight().prepared(i)==(cap==11),"wrong quiver "+i);
        }
        var original=load(c);var distant=load(c);
        var f=new SandFront();
        blank.step(OPEN+100,f);distant.step(OPEN+100,f,b);
        float usual=0,extra=0;
        for(int i=0;i<WestCampaign.COUNT;i++){
            expect(distant.fight().spent(i)==(!bow(i)?0:side(i)==side?2:1)&&
                    blank.fight().spent(i)==(bow(i)?1:0),"opening round "+i);
            if(side(i)!=side){usual+=blank.fight().hp(i);extra+=distant.fight().hp(i);}
        }
        expect(extra<usual,"no actual distant effect");
        distant=load(distant);var once=pack(distant);
        distant.step(OPEN+100,f,b);expect(once.equals(pack(distant)),"replayed distant volley");
        distant.step(OPEN+200,f,b);
        int i=side==1?2:4;
        expect(distant.fight().spent(i)==3,"extra volley twice");
        // A witnessed interval may not be charged again when the observer leaves.
        c.step(OPEN,f,b);
        var w=c.fight();
        w.advance(OPEN+36,true,false);
        expect(w.updated(i,20,1,null,null)&&!w.prepared(i),"first real shot");
        c=load(c);c.step(OPEN+100,f,b);
        expect(c.fight().spent(i)==1&&c.fight().spent(i+6)==0,"replayed partial interval");
        c.step(OPEN+200,f,b);
        expect(c.fight().spent(i)==2&&c.fight().spent(i+6)==1,"missed first normal exchange");
        c=load(c);w=c.fight();
        for(int n=3;n<=11;n++)expect(w.updated(i,20,n,null,null),"missing extra arrow "+n);
        expect(!w.updated(i,20,12,null,null)&&!w.updated(i,20,10,null,null)&&
                !w.updated(i,20,11,null,null)&&!w.updated(side==1?0:3,20,1,null,null),"refill or overflow");
        expect(load(c).fight().spent(i)==11,"reloaded spent bow");
        int enemy=side==1?4:2;
        bad(pack(c),t->t.getCompound("clash").remove("arrows"));
        bad(pack(c),t->t.getCompound("clash").getList("men",Tag.TAG_COMPOUND).getCompound(i).putInt("spent",12));
        bad(pack(c),t->t.getCompound("clash").getList("men",Tag.TAG_COMPOUND).getCompound(enemy).putInt("spent",9));
        // A treaty still uses up the dispatch; no battle must mean zero actual releases.
        original.step(OPEN,f,b);
        original.fight().advance(OPEN+1,true,true);
        expect(original.fight().pact()&&original.fight().spent(i)==0&&!original.fight().prepared(i),"fired in a treaty");
    }
    public static void main(String[] args)throws Exception{
        exercise(1);exercise(2);
        System.out.println("WEST_VOLLEY_OK checks="+checks+" files="+files+" bad="+broken+
                " paid=12 archers=4 load=11 base=8 crossRollback=2 firstOnly=true");
    }
}
