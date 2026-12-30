package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.BirchWorks.*;
import static cn.crownatlas.BirchWorks.Act.*;

/** Runs the real deed and purse through a day at the forge and a road sale. */
public final class BirchWorksCheck {
    private static final UUID OWNER=new UUID(47,1),RIDER=new UUID(47,2),HORSE=new UUID(47,3);
    private static final long DAY=24_000,T=DAY-1;
    private static int checks,reads,rejected;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag save(VoyageBook b){return b.save(new CompoundTag());}
    private static CompoundTag compress(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var t=save(b);
        var after=VoyageBook.read(compress(t));
        check(!after.locked()&&!after.isDirty()&&t.equals(save(after)),"complete ledger survived reload");
        reads++;
        return after;
    }
    private static View view(VoyageBook b,long time){
        return b.works.view(OWNER,time,b.ironSupply(),b.grainPrice(time));
    }
    private static void act(VoyageBook b,long time,Act action,long delta){
        var offer=view(b,time);
        long cash=b.coins(OWNER);
        b.setDirty(false);
        check(b.works.act(b,OWNER,time,offer,cash,action)&&b.isDirty()&&b.coins(OWNER)==cash+delta&&
                view(b,time).revision()==offer.revision()+1,"commit "+action);
        b.setDirty(false);
        check(!b.works.act(b,OWNER,time,offer,b.coins(OWNER),action)&&!b.isDirty(),"no replay "+action);
    }
    private static VoyageBook fresh(){
        var b=new VoyageBook();b.credit(OWNER,PRICE-b.coins(OWNER));return b;
    }
    private static void ordinary()throws IOException{
        var b=new VoyageBook();
        var offer=view(b,T);
        check(!save(b).contains("birchWorks")&&b.works.owner()==null&&offer.price()==36&&
                offer.stock()==2&&offer.local()==1&&offer.tools()==2&&offer.arms()==5,"opening quote");
        check(!b.works.act(b,OWNER,T,offer,b.coins(OWNER),BUY),"insufficient funds");
        b.credit(OWNER,PRICE-b.coins(OWNER));
        check(!b.works.act(b,OWNER,T,offer,PRICE+1,BUY)&&!b.works.act(b,OWNER,T+1,offer,PRICE,BUY),"stale quote");
        act(b,T,BUY,-36);
        check(OWNER.equals(b.works.owner())&&b.coins(OWNER)==0&&view(b,T).revision()==1&&
                save(b).getInt("version")==15,"one new deed, no second wallet");
        b=reload(b);
        b.credit(RIDER,PRICE);
        check(!b.works.act(b,RIDER,T,view(b,T),b.coins(RIDER),BUY)&&
                !b.works.act(b,RIDER,T,view(b,T),b.coins(RIDER),PAUSE),"exclusive ownership");
        check(!b.works.settle(T+1,0,2)&&!b.works.settle(T+DAY-1,0,2),"midnight is not a full day");
        act(b,T+1,ARMS,0);
        long now=T+DAY;
        var before=save(b);
        var due=view(b,now);
        check(due.mode()==Mode.ARMS&&due.stock()==1&&due.made()==1&&due.till()==5,"first arms batch");
        check(due.equals(view(b,now))&&!b.isDirty()&&save(b).equals(before),"read-only repeated preview");
        check(b.works.settle(now,0,2)&&due.equals(view(b,now))&&!b.works.settle(now,0,2)&&
                !b.works.settle(T,0,2),"one close, no replay after rewind");
        b=reload(b);
        check(!b.works.act(b,RIDER,now,due,b.coins(RIDER),COLLECT),"private till");
        act(b,now,COLLECT,5);
        check(!b.works.act(b,OWNER,now,view(b,now),5,COLLECT),"no empty collection");
        act(b,now,PAUSE,0);
        check(b.works.settle(now+DAY,0,2)&&view(b,now+DAY).stock()==2&&
                view(b,now+DAY).made()==1&&view(b,now+DAY).till()==0&&b.coins(OWNER)==5,"paused restock");
        act(b,now+DAY,TOOLS,0);
        check(b.works.settle(now+2*DAY,0,3)&&view(b,now+2*DAY).stock()==1&&
                view(b,now+2*DAY).till()==2,"shortage stops local supply");
        act(b,now+2*DAY,COLLECT,2);
        b=reload(b);
        check(b.coins(OWNER)==7&&view(b,now+2*DAY).till()==0&&!b.works.settle(now+2*DAY,0,3),"persist withdrawal");
    }
    private static void iron(VoyageBook b,long time){
        long before=b.ironSupply();
        for(var stop:new LandLedger.Stop[]{LandLedger.Stop.BRIDGE,LandLedger.Stop.NORTH}){
            boolean buy=stop==LandLedger.Stop.BRIDGE;
            var v=b.land.preview(RIDER,HORSE,stop,time,0,b.grainPrice(time));
            check(LandLedger.transaction(b,RIDER,HORSE,stop,time,v,b.coins(RIDER),
                    buy?LandLedger.Action.BUY_IRON:LandLedger.Action.SELL_IRON),"real horse iron");
        }
        check(b.ironSupply()==before+1,"one real supply receipt");
    }
    private static void station()throws IOException{
        var b=fresh();
        b.credit(RIDER,50);
        check(b.mounts.buy(b,RIDER,HORSE,b.coins(RIDER)),"rider's deed");
        iron(b,T);
        check(!save(b).contains("birchWorks")&&save(b).getInt("version")==13,"unsold shop leaves land ledger alone");
        act(b,T,BUY,-36);
        check(view(b,T).stock()==2&&view(b,T).supplied()==1&&save(b).getInt("beforeBirchWorks")==13,
                "opening stock ignores earlier sales");
        for(int i=0;i<5;i++)iron(b,T+1);
        b=reload(b);
        check(view(b,T+1).stock()==6&&view(b,T+1).supplied()==6,"limited storage");
        act(b,T+1,ARMS,0);
        b.settleWorks(T+DAY);
        check(b.isDirty()&&view(b,T+DAY).stock()==5&&!b.works.settle(T+DAY,6,2),"excess delivery not held off the books");
        iron(b,T+DAY);
        check(view(b,T+DAY).stock()==6&&b.coins(OWNER)==0,"another rider can supply the forge");
        act(b,T+DAY,SELL,29);
        b=reload(b);
        check(b.works.owner()==null&&!b.works.settle(T+2*DAY,b.ironSupply(),2),"no output after sale");
        iron(b,T+2*DAY);
        var offer=view(b,T+2*DAY);
        long cash=b.coins(RIDER);
        check(offer.stock()==2&&offer.till()==0&&offer.made()==0&&offer.supplied()==8&&
                b.works.act(b,RIDER,T+2*DAY,offer,cash,BUY)&&b.coins(RIDER)==cash-36,"new buyer opens a fresh shop");
        var opened=view(b,T+2*DAY);
        check(RIDER.equals(opened.owner())&&opened.stock()==2&&opened.made()==0&&opened.till()==0&&
                opened.mode()==Mode.TOOLS&&!b.works.act(b,OWNER,T+2*DAY,opened,29,SELL),"old owner cannot sell");
        reload(b);
    }
    private static void resale()throws IOException{
        var b=fresh();
        var original=view(b,T);
        act(b,T,BUY,-36);
        var first=view(b,T);
        check(!b.works.act(b,RIDER,T,first,b.coins(RIDER),SELL)&&
                !b.works.act(b,OWNER,T,first,1,SELL),"not the owner or wrong purse");
        act(b,T,SELL,24);
        b=reload(b);
        var sold=view(b,T);
        check(sold.owner()==null&&sold.revision()==2&&b.coins(OWNER)==24&&
                !b.works.act(b,OWNER,T,sold,24,BUY)&&!b.works.act(b,OWNER,T,sold,24,COLLECT),"no free buyback");
        bad(b,t->t.putLong("sold",1));
        bad(b,t->t.putInt("sold",2));
        bad(b,t->t.putUUID("owner",OWNER));
        bad(b,t->t.putLong("till",24));
        b.credit(OWNER,12);
        check(!b.works.act(b,OWNER,T,original,36,BUY),"expired first purchase, same funds");
        act(b,T,BUY,-36);
        b=reload(b);
        check(view(b,T).revision()==3&&!b.works.act(b,OWNER,T,first,0,SELL),"expired first sale, identical owner and cash");
        act(b,T+DAY,COLLECT,2);
        act(b,T+DAY,SELL,24);
        check(reload(b).coins(OWNER)==26,"withdrawn profits not paid twice");
    }
    private static void saleLimit()throws IOException{
        var b=fresh();
        act(b,T,BUY,-36);
        var expired=view(b,T);
        long at=T+DAY;
        check(!b.works.act(b,OWNER,at,expired,0,SELL),"closure changes sale offer");
        b.credit(OWNER,Long.MAX_VALUE-SALE-1);
        b.setDirty(false);
        var old=save(b);
        check(!b.works.act(b,OWNER,at,view(b,at),b.coins(OWNER),SELL)&&!b.isDirty()&&old.equals(save(b)),
                "no partial payment or lost stock on overflow");
        b.credit(OWNER,-1);
        act(b,at,SELL,26);
        check(reload(b).coins(OWNER)==Long.MAX_VALUE,"one exact payout, including newly closed day");
    }
    private static void elapsed()throws IOException{
        var b=fresh();
        act(b,T,BUY,-36);
        check(b.works.settle(T+6*DAY,0,3)&&view(b,T+6*DAY).stock()==0&&
                view(b,T+6*DAY).till()==4,"no fictitious deliveries for missed days");
        check(b.works.settle(T+7*DAY,0,2)&&view(b,T+7*DAY).stock()==1&&
                view(b,T+7*DAY).till()==4,"new iron is for tomorrow");
        check(b.works.settle(Long.MAX_VALUE,0,2)&&view(b,Long.MAX_VALUE).made()==3&&
                view(b,Long.MAX_VALUE).till()==6,"bounded work on a long skip");
        b=reload(b);
        b.credit(OWNER,Long.MAX_VALUE);
        check(!b.works.act(b,OWNER,Long.MAX_VALUE,view(b,Long.MAX_VALUE),Long.MAX_VALUE,COLLECT)&&
                view(b,Long.MAX_VALUE).till()==6,"overflow leaves the till untouched");
    }
    private static void bad(VoyageBook b,Consumer<CompoundTag> edit)throws IOException{
        var t=save(b);
        edit.accept(t.getCompound("birchWorks"));
        var copy=compress(t);
        var works=new BirchWorks();
        try{
            works.unwrap(copy,copy.getInt("version"));
            works.verify(b);
            throw new AssertionError("invalid smithy accepted");
        }catch(IllegalArgumentException expected){rejected++;}
    }
    private static void corrupt()throws IOException{
        var b=fresh();
        act(b,T,BUY,-36);
        bad(b,t->t.putUUID("owner",RIDER));
        bad(b,t->t.putInt("revision",1));
        bad(b,t->t.putLong("since",-1));
        bad(b,t->t.putLong("days",Long.MAX_VALUE));
        bad(b,t->t.putLong("supplied",5));
        bad(b,t->t.putLong("opening",1));
        bad(b,t->t.putLong("made",1));
        bad(b,t->t.putInt("stock",3));
        bad(b,t->t.putLong("till",5));
        bad(b,t->t.putLong("silver",360));
        bad(b,t->t.putString("mode","SELL"));
    }
    public static void main(String[] args)throws IOException{
        ordinary();station();resale();saleLimit();elapsed();corrupt();
        System.out.printf("BIRCH_WORKS_OK checks=%d compressed=%d rejected=%d%n",checks,reads,rejected);
    }
}
