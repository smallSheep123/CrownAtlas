package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;

import static cn.crownatlas.RugStall.*;
import static cn.crownatlas.RugStall.Result.*;

/** Real shop price, private wallet, persistent player data and house deed. */
public final class RugStallCheck {
    private static final UUID OWNER=new UUID(118,1),OTHER=new UUID(118,2);
    private static int checks,handed;
    private static void check(boolean ok,String text){
        checks++;
        if(!ok)throw new AssertionError(text);
    }
    private static CompoundTag roundTrip(CompoundTag data)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(data,out);
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static boolean give(){handed++;return true;}

    public static void main(String[] args)throws IOException{
        int floor=Atlas.at(-10,37).y();
        check(SettlementPlan.get(0).rotation==0&&SAMPLE.equals(new BlockPos(-10,floor+2,36)),"striped booth");
        check(!HouseSite.contains(SAMPLE),"sample belongs to private dwelling");
        var b=new VoyageBook();
        var root=new CompoundTag();
        var prior=new CompoundTag();
        prior.putString("other","untouched");
        root.put(Player.PERSISTED_NBT_TAG,prior);
        var seen=new Quote(OWNER,0,20,6);
        check(trade(b,OWNER,root,100,20,false,null,RugStallCheck::give)==OFFER,"standing offer");
        check(trade(b,OWNER,root,100,27,true,null,RugStallCheck::give)==CHANGED,"blind confirmation");
        check(trade(b,OWNER,root,100,27,true,seen,()->false)==FULL,"no room");
        check(trade(b,OTHER,root,100,27,true,seen,RugStallCheck::give)==CHANGED,"different customer");
        check(trade(b,OWNER,root,100,20,true,seen,RugStallCheck::give)==CHANGED,"no time passed");
        check(trade(b,OWNER,root,100,221,true,seen,RugStallCheck::give)==CHANGED,"expired price");
        check(trade(b,OWNER,root,13000,27,true,seen,RugStallCheck::give)==CLOSED,"night");
        check(trade(b,OWNER,root,24000,27,true,seen,RugStallCheck::give)==CHANGED,"next day");
        check(!b.isDirty()&&b.coins(OWNER)==6&&!sold(root,100)&&handed==0,"rejection changed stock");
        b.credit(OWNER,-5);
        check(trade(b,OWNER,root,100,27,true,seen,RugStallCheck::give)==CHANGED,"old purse");
        check(trade(b,OWNER,root,100,27,true,new Quote(OWNER,0,20,1),RugStallCheck::give)==POOR,"too poor");
        check(b.coins(OWNER)==1&&!sold(root,100)&&handed==0,"shortfall changed stock");
        b.credit(OWNER,5);
        check(trade(b,OWNER,root,100,27,true,seen,RugStallCheck::give)==PAID,"first sale");
        check(trade(b,OWNER,root,100,28,true,seen,RugStallCheck::give)==SOLD,"repeat");
        check(b.coins(OWNER)==4&&handed==1&&sold(root,101),"first receipt");
        b=VoyageBook.read(roundTrip(b.save(new CompoundTag())));
        root=roundTrip(root);
        check(!b.locked()&&b.coins(OWNER)==4&&b.coins(OTHER)==6&&
                "untouched".equals(root.getCompound(Player.PERSISTED_NBT_TAG).getString("other")),"reload");
        check(trade(b,OWNER,root,820,51,false,null,RugStallCheck::give)==SOLD,"sold after restart");
        check(!sold(root,23000)&&day(23000)==day(24001),"dawn stock");
        var tomorrow=new Quote(OWNER,1,100,4);
        check(trade(b,OWNER,root,23999,108,true,tomorrow,RugStallCheck::give)==PAID,"next opening");
        for(long clock:new long[]{0,100,23000,23999,24000,36000})
            check(trade(b,OWNER,root,clock,112,true,tomorrow,RugStallCheck::give)==SOLD,"rewind "+clock);
        check(handed==2&&b.coins(OWNER)==2,"daily limit");
        var invalid=root.copy();
        invalid.getCompound(Player.PERSISTED_NBT_TAG).putInt(STAMP,1);
        check(trade(b,OWNER,invalid,48350,123,true,new Quote(OWNER,2,110,2),RugStallCheck::give)==CLOSED,"bad stock");
        check(handed==2&&b.coins(OWNER)==2,"bad stock debit");

        var site=new BlockPos(-16,83,45);
        var home=b;
        check(!HouseInterior.permitted(List.of(site),c->home.allowsHouse(OWNER,c)),"rug granted purchase");
        home.credit(OWNER,28);
        var offer=home.house.offer(home,OWNER,140);
        check(home.house.buy(home,OWNER,offer,150)&&home.coins(OWNER)==0,"shared wallet");
        check(HouseInterior.permitted(List.of(site),c->home.allowsHouse(OWNER,c)),"owned room");
        for(var denied:List.of(SAMPLE,new BlockPos(0,83,36),new BlockPos(-17,84,47),HouseSite.sign()))
            check(!HouseInterior.permitted(List.of(denied),c->home.allowsHouse(OWNER,c)),"restricted "+denied);
        check(!HouseInterior.permitted(List.of(site),c->home.allowsHouse(OTHER,c)),"other owner");
        System.out.println("RUG_STALL_OK checks="+checks+" sold="+handed+" wallet="+home.coins(OWNER));
    }
}
