package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.PackWork.*;

/** Counterexamples use exact server observations, never imaginary item stacks. */
public final class PackWorkCheck {
    private static final UUID ONE=new UUID(1,1),TWO=new UUID(2,2);
    private static void ok(boolean value,String why){if(!value)throw new AssertionError(why);}
    private static VoyageBook reopen(VoyageBook b){
        var root=b.save(new CompoundTag());var again=VoyageBook.read(root);
        ok(!again.locked()&&root.equals(again.save(new CompoundTag())),"journey round trip");return again;
    }
    private static boolean reply(VoyageBook book,UUID who,Offer choice,int pos,long time){
        return book.packWork.choose(who,choice,pos,time,()->book.credit(who,PRICE));
    }
    private static void trip(long leg,int x,int sign){
        var book=reopen(new VoyageBook());
        var offer=book.packWork.offer(ONE,leg,x,true);
        ok(offer.choice()==Choice.TAKE&&offer.remaining()==72,"missing offer");
        ok(reply(book,ONE,offer,x,20)&&!reply(book,TWO,offer,x,20),"double booking");
        ok(book.packWork.brief(TWO,30)&&!book.packWork.brief(TWO,40),"spam");
        ok(book.packWork.brief(ONE,41),"owner denied");
        var leave=book.packWork.offer(ONE,leg,x,true);
        ok(leave.choice()==Choice.LEAVE&&book.packWork.offer(TWO,leg,x,true)==null,"identity");
        ok(!reply(book,TWO,leave,x,29)&&reply(book,ONE,leave,x,46)&&book.coins(ONE)==6,"abandon");
        ok(reply(book,ONE,offer,x,51),"new run");
        long time=51;int completed=0;
        for(int t=0;t<297;t++){
            time+=4;
            int travel=t*28;
            int marker=x+sign*travel,player=x+sign*(travel-490);
            if(t==60){
                int warnings=0;
                for(int i=0;i<25;i++){
                    time+=4;
                    if(book.packWork.observe(time,leg,false,marker,player,100)==Notice.TRAILING)warnings++;
                }
                ok(warnings==1&&book.packWork.helper().equals(ONE),"grace");
            }
            var notice=book.packWork.observe(time,leg,true,marker,player,28);
            if(notice==Notice.READY)completed++;
            if(t%13==0||t==0||t==293)book=reopen(book);
            var current=book.packWork.offer(ONE,leg,marker,true);
            if(travel<7200)ok(current.choice()==Choice.LEAVE,"reward too soon");
            ok(book.coins(ONE)==6&&book.packWork.offer(TWO,leg,marker,true)==null,"early silver");
        }
        var claim=book.packWork.offer(ONE,leg,x,true);
        ok(completed==1&&claim.remaining()==0&&claim.choice()==Choice.CLAIM,"missed completion");
        ok(!reply(book,TWO,claim,x,time)&&reply(book,ONE,claim,x,time),"wrong person paid");
        ok(book.coins(ONE)==8&&book.coins(TWO)==6&&book.packWork.helper()==null,"wallet");
        book=reopen(book);
        ok(!reply(book,ONE,claim,x,time)&&book.packWork.offer(TWO,leg,x,true)==null&&
                book.packWork.offer(ONE,leg+1,x,true)!=null&&book.coins(ONE)==8,"stale claim or locked return");
    }
    private static final UUID THREE=new UUID(3,3);
    private static void earn(VoyageBook b,UUID who,long leg,long time){
        var w=b.packWork;
        int at=37000,dir=(leg&1)==1?1:-1;
        var offer=w.offer(who,leg,at,true);
        ok(offer!=null&&offer.choice()==Choice.TAKE&&reply(b,who,offer,at,time),"blocked later worker");
        for(int i=1;i<=260;i++){
            int marker=at+dir*i*28;
            w.observe(time+i*4,leg,true,marker,marker,28);
        }
        ok(w.helper()==null&&w.owes(who)&&w.mayCall(who)&&!w.busyFor(THREE)&&
                b.coins(who)==6&&w.offer(THREE,leg,at,true)==null,"completed slot did not close");
    }
    private static void deferred(){
        var book=new VoyageBook();
        earn(book,ONE,1,20);
        var first=book.packWork.offer(ONE,1,37000,true);
        ok(book.packWork.observe(1400,0,false,0,0,0)==Notice.NONE&&
                book.packWork.observe(1600,2,false,0,0,0)==Notice.NONE,"expired finished job");
        book=reopen(book);
        ok(first.equals(book.packWork.offer(ONE,2,77700,false))&&book.packWork.offer(ONE,0,77700,false)==null,
                "old trip not presented at rest");
        earn(book,TWO,2,2000);
        book=reopen(book);
        var later=book.packWork.offer(TWO,3,37000,true);
        ok(first.leg()==1&&later.leg()==2&&later.choice()==Choice.CLAIM&&
                !reply(book,TWO,first,37000,4000)&&!reply(book,ONE,later,37000,4000),"crossed claim");
        var start=book.packWork.offer(THREE,3,37000,true);
        ok(reply(book,THREE,start,37000,4100),"stale work blocks another trip");
        for(int i=1;i<=52;i++)book.packWork.observe(4100+i*4,3,true,37000+i*28,37000+i*28,28);
        book=reopen(book);
        ok(reply(book,TWO,later,37000,4310)&&!reply(book,TWO,later,37000,4310),"double claim");
        book=reopen(book);
        ok(book.packWork.owes(ONE)&&!book.packWork.owes(TWO)&&book.packWork.mayCall(ONE)&&
                book.packWork.mayCall(THREE)&&!book.packWork.mayCall(TWO)&&book.coins(TWO)==8,"lost older work");
        book.credit(ONE,7); // independent journey income
        ok(reply(book,ONE,first,37150,4315)&&book.coins(ONE)==15&&book.coins(TWO)==8&&book.coins(THREE)==6,
                "wallet restored instead of credited");
        book=reopen(book);
        ok(!reply(book,ONE,first,37150,4316)&&book.coins(ONE)==15&&book.packWork.left()==60&&
                THREE.equals(book.packWork.helper())&&book.packWork.offer(ONE,3,37000,true)==null,"active helper displaced");
        var leave=book.packWork.offer(THREE,3,37150,true);
        ok(reply(book,THREE,leave,37150,4320)&&book.packWork.offer(ONE,2,37000,true)==null&&
                book.packWork.offer(TWO,3,37000,true).choice()==Choice.TAKE,"trip watermark rolled back");
    }
    private static void invalid(CompoundTag bad){
        var root=new CompoundTag();root.put(KEY,bad);
        var w=PackWork.read(root);
        var copy=new CompoundTag();w.write(copy);
        ok(root.equals(copy)&&w.helper()==null&&w.offer(ONE,7,37000,true)==null&&!w.mayCall(ONE)&&
                !w.mayCall(TWO)&&!w.choose(ONE,new Offer(1,Choice.CLAIM,0),37000,9012,()->{throw new AssertionError();}),
                "malformed work awarded or rewritten");
    }
    private static void legacy(){
        var book=new VoyageBook();
        var w=book.packWork;
        ok(reply(book,ONE,w.offer(ONE,1,37000,true),37000,20),"legacy acceptance");
        var root=book.save(new CompoundTag());var old=root.getCompound(KEY);
        old.putInt("sections",6);old.putInt("walked",7200);old.putInt("front",6900);old.putBoolean("warned",true);
        ok(old.getInt("v")==1,"wrong legacy fixture");
        var partial=old.copy();partial.putInt("walked",7199);invalid(partial);
        book=reopen(VoyageBook.read(root));w=book.packWork;
        var due=w.offer(ONE,3,0,false);
        ok(w.owes(ONE)&&due.leg()==1&&due.choice()==Choice.CLAIM&&book.coins(ONE)==6,"lost v1 receipt");
        try{
            w.choose(ONE,due,0,8000,()->{throw new ArithmeticException();});
            throw new AssertionError("ignored failed credit");
        }catch(ArithmeticException expected){ok(w.owes(ONE),"lost receipt after failure");}
        var tag=book.save(new CompoundTag()).getCompound(KEY);
        for(int i=0;i<7;i++){
            var bad=tag.copy();
            var rows=bad.getList("due",10);
            switch(i){
                case 0 -> rows.clear();
                case 1 -> rows.getCompound(0).putInt("trip",1);
                case 2 -> rows.getCompound(0).putLong("trip",-1);
                case 3 -> bad.putLong("paid",1);
                case 4 -> bad.putLong("closed",2);
                case 5 -> {var r=rows.getCompound(0).copy();r.putUUID("who",TWO);rows.add(r);}
                case 6 -> {var r=rows.getCompound(0).copy();r.putLong("trip",2);rows.add(r);bad.putLong("closed",2);}
            }
            invalid(bad);
        }
        ok(reply(book,ONE,due,0,9012)&&!reply(reopen(book),ONE,due,0,9048)&&book.coins(ONE)==8,"v1 duplicate");
    }
    public static void main(String[] args){
        deferred();legacy();
        trip(1,37000,1);trip(2,53000,-1);
        var w=new PackWork();
        ok(w.offer(ONE,1,69000,true)==null&&w.offer(ONE,2,6500,true)==null&&w.offer(ONE,1,38000,false)==null,
                "not enough road");
        ok(w.choose(ONE,w.offer(ONE,1,37300,true),37300,0,()->{}),"take");
        for(int i=1;i<550;i++){
            w.observe(i*4,1,true,37300,37300,84);
            ok(w.left()==72,"wait in place");
        }
        ok(w.observe(2197,1,false,0,0,0)==Notice.NONE&&w.observe(2236,1,false,0,0,0)==Notice.TRAILING&&
                w.seconds(2236)==10&&w.observe(2435,1,false,0,0,0)==Notice.NONE&&
                w.observe(2436,1,false,0,0,0)==Notice.LOST&&w.helper()==null,"expiry");
        w.choose(ONE,w.offer(ONE,1,37300,true),37300,2500,()->{});
        for(int i=1;i<=450;i++)w.observe(2500+i*4,1,true,37300+i*20,37300+i*20,0);
        ok(w.left()==72,"ride or flight");
        ok(w.observe(4301,2,true,49000,49000,28)==Notice.LOST,"changed trip");
        var foot=new Foot();
        ok(foot.read(0,0,0,0,0,0,true)==0&&foot.read(4,.8,.5,0,80,0,true)==80&&
                foot.read(8,1.6,1.5,0,80,1,false)==80&&foot.read(12,2.4,.7,0,80,1,false)==80&&
                foot.read(16,34,.7,0,700,1,true)==0&&foot.read(75,35,.7,0,800,1,true)==0,"jump or warp");
        var tag=new CompoundTag();var broken=new CompoundTag();
        broken.putInt("v",12);tag.put(KEY,broken);
        var unknown=PackWork.read(tag);var copy=new CompoundTag();unknown.write(copy);
        ok(copy.equals(tag)&&unknown.offer(ONE,1,37300,true)==null,"unsupported work");
        System.out.println("PACK_WORK_OK crossings=2 checkpoints=12 pay=2 restore=true grace=240 jump=true duplicate=false deferred=true owners=3 legacy=true invalid=8");
    }
}
