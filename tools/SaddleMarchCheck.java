package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.EscortLedger.*;

/** Real guard issues, wounds and compressed player data. No persistent
 * road fighters, additional purses, saved path or client are needed. */
public final class SaddleMarchCheck {
    private static final UUID OWNER=new UUID(46,1),OTHER=new UUID(46,2);
    private static final String BASE=Player.PERSISTED_NBT_TAG;
    private static int checks,compressed;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag round(CompoundTag tag)throws IOException{
        var buffer=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,buffer);
        var loaded=NbtIo.readCompressed(new ByteArrayInputStream(buffer.toByteArray()));
        check(tag.equals(loaded),"compressed bytes");
        compressed++;return loaded;
    }
    private static void hire(VoyageBook b,int slot){
        var c=b.escorts.view(OWNER);
        check(b.escorts.act(b,OWNER,Place.FARM,Act.HIRE,slot,c.revision,b.coins(OWNER),0,2,true)==Answer.OK,"hire");
    }
    private static void outing(int mask)throws IOException{
        var b=new VoyageBook();b.credit(OWNER,35);
        for(int i=0;i<GUARDS;i++)if((mask&(1<<i))!=0)hire(b,i);
        var c=b.escorts.live(OWNER);
        var roster=FreeMarchRoster.start(b,OWNER,c.revision);
        int chosen=Integer.numberOfTrailingZeros(mask);
        var key=roster.hire(chosen);
        var prior=new CompoundTag();
        prior.putInt("other:marker",23);
        var kept=new CompoundTag();kept.putString("crownatlas:unrelated","keep");prior.put(BASE,kept);
        var player=prior.copy();
        var outing=new SaddleMarch();
        var original=new Vec3(42.25,83.5,39.75);
        check(!outing.update(player,c,true,false)&&prior.equals(player),"no mounted trip");
        outing.tracked=true;
        for(int i=0;i<GUARDS;i++){
            if((mask&(1<<i))==0)continue;
            var hire=roster.hire(i);
            var feet=original.add(0,0,i);
            outing.remember(hire,feet,true);
            outing.remember(hire,feet.add(1,1,0),false);
            outing.remember(hire,new Vec3(Double.NaN,1,1),true);
            check(outing.known(hire)&&outing.known(c,i),"lost on dismount");
            check(outing.returnPoint(hire,feet.add(32.001,0,0),32)==null,"spawn at distant rider");
            check(outing.returnPoint(hire,feet.add(32,0,0),32)==feet,"changed last dry step");
            check(outing.returnPoint(new FreeMarchRoster.Hire(OTHER,i,hire.issue()),feet,32)==null,"wrong leader");
            check(outing.returnPoint(new FreeMarchRoster.Hire(OWNER,i,hire.issue()+1),feet,32)==null,"replacement");
        }
        check(!outing.update(player,c,false,true)&&prior.equals(player),"nearby troops");
        long cash=b.coins(OWNER);
        var before=b.save(new CompoundTag());
        check(outing.update(player,c,true,false)&&SaddleMarch.waiting(player,c),"outside leash");
        check(!outing.update(player,c,true,false)&&!outing.update(player,c,false,false)&&
                SaddleMarch.waiting(player,c),"early release or hearing a second warning");
        check(before.equals(b.save(new CompoundTag()))&&cash==b.coins(OWNER),"trip changed the account");
        check(!SaddleMarch.waiting(player,new Company(OTHER))&&!SaddleMarch.waiting(player,null),"wrong roster");
        check(!outing.update(player,c,false,true)&&!outing.apart&&prior.equals(player),"physical reunion");
        check(outing.update(player,c,true,false),"second separation");
        check(roster.damage(key,7.25f)==FreeMarchRoster.Change.WOUNDED,"record wound");
        outing.update(player,c,true,false);
        player=round(player);
        b=VoyageBook.read(round(b.save(new CompoundTag())));
        c=b.escorts.live(OWNER);
        check(!b.locked()&&b.coins(OWNER)==cash&&c.hp[chosen]==7.25f&&c.count()==Integer.bitCount(mask)&&
                SaddleMarch.waiting(player,c),"loss after relog");
        outing.clear();
        check(!outing.known(key)&&!outing.tracked&&!outing.apart&&SaddleMarch.waiting(player,c),"local coordinates leaked");
        var wrong=player.copy();
        wrong.getCompound(BASE).getCompound(SaddleMarch.KEY).putUUID("owner",OTHER);
        check(!SaddleMarch.waiting(wrong,c),"owner mismatch");
        var refreshed=player.copy();
        SaddleMarch.assembled(refreshed,c);
        check(prior.equals(refreshed)&&b.coins(OWNER)==cash,"free return at farm");
        var recruits=FreeMarchRoster.start(b,OWNER,c.revision);
        check(recruits.damage(key,0)==FreeMarchRoster.Change.DEAD&&!SaddleMarch.waiting(player,c),"fallen soldier");
        hire(b,chosen);
        check(!SaddleMarch.waiting(player,c)&&c.issue[chosen]>key.issue(),"new hire inherited old order");
        var damaged=prior.copy();damaged.putString(BASE,"future");
        var unknown=player.copy();
        unknown.getCompound(BASE).getCompound(SaddleMarch.KEY).putInt("v",2);
        for(var originalTag:new CompoundTag[]{unknown,damaged,wrong}){
            var test=originalTag.copy();outing.clear();outing.tracked=true;
            outing.update(test,c,true,false);SaddleMarch.assembled(test,c);
            check(test.equals(originalTag)&&!SaddleMarch.waiting(test,c),"changed foreign profile");
        }
    }
    public static void main(String...args)throws IOException{
        var farm=EscortTrail.HIRER;
        var here=new Vec3(farm.x(),farm.y(),farm.z());
        check(SaddleMarch.farm(here)&&SaddleMarch.farm(here.add(0,0,14))&&!SaddleMarch.farm(here.add(0,0,14.001))&&
                !SaddleMarch.farm(here.add(0,15,0))&&!SaddleMarch.farm(new Vec3(Double.NaN,0,0)),"farm radius");
        for(int mask=1;mask<(1<<GUARDS);mask++)outing(mask);
        System.out.println("SADDLE_MARCH_OK checks="+checks+" compressed="+compressed+" livingMasks=7");
    }
}
