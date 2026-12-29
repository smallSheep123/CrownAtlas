package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.Freight.*;

public final class HarbourGoodsCheck {
    private static int checks;
    private static final UUID PLAYER=new UUID(3,16);
    private static void check(boolean result){if(!result)throw new AssertionError("dispatch "+checks);checks++;}
    private static VoyageBook restore(VoyageBook b){
        var saved=b.save(new CompoundTag());
        var restored=VoyageBook.read(saved.copy());
        check(!restored.locked()&&restored.save(new CompoundTag()).equals(saved));
        return restored;
    }
    private static void bad(CompoundTag saved){
        var book=VoyageBook.read(saved);
        check(book.locked()&&saved.equals(book.save(new CompoundTag())));
        check(book.goods.empty()&&book.trade(PLAYER,0,6,Good.SALT,0,Cord.RED)==Result.AWAY);
    }
    private static long sale(VoyageBook b,Good g,Cord cord,int to,long now){
        b.atMarket(now);
        long rev=b.market().revision;
        check(b.trade(PLAYER,rev,g.home,g,0,cord)==Result.BOUGHT);
        var lot=b.market().pack(PLAYER).get(0);
        check(b.trade(PLAYER,b.market().revision,to,g,lot.serial(),Cord.GREEN)==
                (to==g.home?Result.RETURNED:Result.SOLD));
        var cash=b.coins(PLAYER);
        check(b.trade(PLAYER,rev+1,to,g,lot.serial(),cord)==Result.STALE&&b.coins(PLAYER)==cash);
        return lot.serial();
    }
    public static void main(String[] args){
        int cases=0;
        for(var g:GOODS)for(var cord:CORDS){
            int p=g.buyer;
            var b=new VoyageBook();
            b.atMarket(TURN*7);
            check(b.save(new CompoundTag()).getInt("version")==1);
            var id=sale(b,g,cord,p,TURN*7);
            b=restore(b);
            var lot=b.goods.first(p);
            check(b.coins(PLAYER)==9&&b.goods.size()==1&&lot.good()==g&&lot.cord()==cord&&lot.serial()==id);
            check(b.save(new CompoundTag()).getInt("version")==3&&b.goods.held(g,p)==1);
            var saved=b.save(new CompoundTag());
            var copy=saved.copy();
            copy.remove(HarbourGoods.KEY);bad(copy);
            copy=saved.copy();copy.putInt("version",2);bad(copy);
            copy=saved.copy();var rows=copy.getCompound(HarbourGoods.KEY).getList("jobs",Tag.TAG_COMPOUND);
            rows.add(rows.getCompound(0).copy());bad(copy);
            copy=saved.copy();copy.getCompound(HarbourGoods.KEY).getList("jobs",Tag.TAG_COMPOUND)
                    .getCompound(0).putLong("serial",b.market().revision);bad(copy);
            check(!b.goods.complete(g.home,id)&&!b.goods.complete(p,id+1));
            b.atMarket(TURN*8);
            check(b.market().counter(g,p).units()==1&&b.goods.held(g,p)==1);
            check(b.goods.complete(p,id)&&!b.goods.complete(p,id)&&b.coins(PLAYER)==9);
            b=restore(b);
            check(b.goods.empty()&&b.save(new CompoundTag()).getInt("version")==2);
            b.atMarket(TURN*9);check(b.market().counter(g,p).units()==0);
            sale(b,g,cord,g.home,TURN*9);check(b.goods.empty()&&b.coins(PLAYER)==8);
            int off=FIRST;
            while(off==p||off==g.home)off++;
            sale(b,g,cord,off,TURN*9);check(b.goods.empty()&&b.coins(PLAYER)==9);
            cases++;
        }
        var day=new VoyageBook();
        long a=sale(day,Good.AMBER,Cord.RED,7,50);
        long b=sale(day,Good.SALT,Cord.BLUE,7,70);
        check(day.goods.size()==2&&day.goods.first(7).serial()==a);
        check(!day.goods.complete(7,b));
        check(!day.goods.distant(7,90,true)&&!day.goods.distant(7,2649,true));
        check(!day.goods.distant(7,2650,false));
        check(!day.goods.distant(7,2800,true)&&!day.goods.distant(7,3039,true));
        check(day.goods.distant(7,3040,true)&&day.goods.first(7).serial()==b);
        day=restore(day);
        check(!day.goods.distant(7,3800,true)&&day.goods.distant(7,4040,true));
        check(day.coins(PLAYER)==12&&day.goods.empty());
        for(int p=4;p<=8;p++){
            var h=HarbourPlan.ALL[p];
            for(int u=-50;u<=31;u++)for(int v=135;v<=206;v++){
                check(!HarbourGoods.clear(h,h.x(u,v)+.5,h.z(u,v)+.5));
                check(HarbourGoods.clear(h,h.x(u+210,v)+.5,h.z(u+210,v)+.5));
            }
        }
        System.out.println("HARBOUR_GOODS_OK goods="+cases+" checks="+checks+" shores=5 absent=240 snapshots=36");
    }
}
