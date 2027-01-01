package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandFront.side;

/** Run with the original WestWing, WestStandard and WestRally checks. */
public final class WestFlagCheck {
    static final UUID BATCH=new UUID(182,5),HERO=new UUID(1,7),OTHER=new UUID(3,6);
    static final long START=16400,OPEN=17400,AT=OPEN+40;
    private static int n,reloads,rejected;
    static void require(boolean state,String action){
        n++;
        if(!state)throw new AssertionError(action+" #"+n);
    }
    private static CompoundTag disk(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);reloads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static WestClash again(WestClash w)throws IOException{
        var copy=WestClash.read(BATCH,START,disk(w.save()));
        require(copy.save().equals(w.save()),"changed roster");return copy;
    }
    private static WestClash army(int side,boolean wing){
        var w=new WestClash(BATCH,START);
        require(w.join(HERO,side,START+60),"pledge");
        if(wing)require(w.issueWing(HERO,START+110),"split");
        w.advance(OPEN,true,false);
        return w;
    }
    private static int replacement(int side){return side==1?6:9;}
    private static void roles(int side)throws IOException{
        int origin=WestFlag.original(side);
        var name=Component.translatable("journey.crownatlas.west.banner");
        var w=again(army(side,false));
        require(!w.save().contains("flag")&&!w.relieve(HERO,origin,AT),"uninjured or old save");
        require(w.updated(origin,14,0,null,null)&&!w.relieve(OTHER,origin,AT)&&
                !w.relieve(HERO,origin,OPEN-1)&&!w.relieve(HERO,WestFlag.original(3-side),AT)&&
                !w.fall(origin,WestRoute.CENTER,AT)&&w.relieve(HERO,origin,AT),"living handoff");
        w=again(w);
        require(!w.relieve(HERO,origin,AT+1)&&!w.carries(OTHER,AT+1)&&w.carries(HERO,AT+1)&&
                !w.displays(origin,AT+1)&&!w.pass(OTHER,replacement(side),AT+9),"single carrier");
        for(int i=-1;i<=24;i++){
            var a=again(w);
            boolean eligible=i>=6&&i<24&&side(i)==side&&!SandFront.bow(i);
            require(a.pass(HERO,i,AT+9)==eligible,"role "+i);
            if(!eligible)continue;
            a=again(a);
            int visible=0;
            for(int j=0;j<24;j++)if(a.displays(j,AT+10)){
                require(WestStandard.bearer(side(j)+2,j%6,name),"wrong shoulder "+j);visible++;
            }
            require(visible==2&&a.bearer(side)==i&&!a.displays(origin,AT+10)&&
                    !a.pass(HERO,i,AT+18)&&!a.relieve(HERO,origin,AT+30),"one flag per army");
        }
        var late=again(w);
        require(!late.pass(HERO,replacement(side),AT+160)&&late.displays(origin,AT+160),"expired");
        require(w.withdraw(HERO)&&!again(w).pass(HERO,replacement(side),AT+10),"withdrew");
    }
    private static void pickup(int side)throws IOException{
        int origin=WestFlag.original(side),next=replacement(side);
        var w=army(side,false);
        var pos=WestMelee.post(origin);
        require(w.updated(origin,0,0,pos,null)&&!w.fall(origin,Vec3.ZERO,AT)&&
                !w.fall(origin,pos,OPEN-1)&&w.fall(origin,pos,AT)&&!w.fall(origin,pos,AT+1),"one real fall");
        w=again(w);
        require(w.flag().drop().equals(pos)&&!w.recover(HERO,AT-1,AT+8)&&!w.recover(HERO,AT,AT+8)&&
                !w.recover(OTHER,AT,AT+9)&&!w.recover(HERO,AT+111,AT+120)&&w.recover(HERO,AT+110,AT+119),
                "ten ticks within the original window");
        w=again(w);
        require(!w.recover(HERO,AT,AT+9)&&w.pass(HERO,next,AT+119+159)&&again(w).bearer(side)==next,
                "last handoff tick");
    }
    private static void rout(int side,boolean pass)throws IOException{
        int source=WestFlag.original(side),next=replacement(side);
        var w=army(side,false);
        require(w.updated(source,12,0,null,null),"hurt");
        if(pass)require(w.relieve(HERO,source,AT)&&w.pass(HERO,next,AT+10),"transfer");
        // Identical losses. Four or five remaining, officer down, gap >= 3.
        int keep=4;
        for(int i=0;i<24;i++)if(side(i)==side&&i!=next){
            if(i!=source&&!WestColumn.captain(i)&&keep-->0)continue;
            require(w.updated(i,0,0,null,null),"casualty");
        }
        require(w.alive(side)==5&&w.hp(next)>0&&w.hp(source)==0,"roster");
        w=again(w);w.advance(AT+20,true,false);
        require(w.withdrawing()==(pass?0:side),"saved flag must matter");
        if(pass){
            require(w.updated(next,0,0,null,null)&&!w.fall(next,WestRoute.CENTER,AT+22),"no second standard");
            w.advance(AT+23,true,false);
        }
        var last=again(w);
        require(last.ended()>0&&last.winner()==3-side&&last.withdrawing()==side&&
                last.alive(side)==(pass?4:5),"read after genuine rout");
    }
    private static void campaign()throws IOException{
        var f=new SandFront();var c=new WestCampaign(new UUID(7,182));
        c.step(14400,f);
        for(int t=14401;t<=START;t++){f.campaign(t,false,false,0);c.step(t,f);}
        var w=c.fight();
        require(c.meet(HERO)&&w.join(HERO,1,16600)&&w.issueWing(HERO,16720),"mobilise");
        c.step(OPEN,f);
        require(w.updated(1,0,0,null,null)&&w.fall(1,WestMelee.post(1),AT)&&
                w.recover(HERO,AT,AT+9)&&!w.pass(HERO,19,AT+18),"must wait for northern file");
        require(w.enter(19,WestMelee.post(19))&&w.pass(HERO,19,AT+35),"entered file");
        var tag=disk(c.save(new CompoundTag()));
        var copy=WestCampaign.read(tag);
        require(!copy.locked()&&copy.fight().bearer(1)==19&&copy.fight().arrived(19),"both choices survived");
        for(int k=0;k<10;k++){
            var bad=tag.copy();var roster=bad.getCompound("clash");var flag=roster.getCompound("flag");
            switch(k){
                case 0->flag.putInt("next",0);
                case 1->flag.putInt("next",5);
                case 2->flag.putInt("next",8);
                case 3->flag.putLong("raised",AT-1);
                case 4->flag.putLong("taken",AT+120);
                case 5->flag.putDouble("x",Double.NaN);
                case 6->flag.putDouble("z",7900);
                case 7->roster.putInt("wingMask",0);
                case 8->roster.getList("men",Tag.TAG_COMPOUND).getCompound(1).putFloat("hp",18);
                default->flag.putLong("start",OPEN-1);
            }
            var rejectedBook=WestCampaign.read(bad);
            require(rejectedBook.locked()&&rejectedBook.save(new CompoundTag()).equals(bad),"bad flag "+k);rejected++;
        }
        w.advance(OPEN+1499,false,false);
        for(int t=1;t<1500;t++)copy.fight().advance(OPEN+t,false,false);
        require(copy.fight().save().equals(w.save()),"distant battle after transfer");
    }
    public static void main(String[] args)throws IOException{
        for(int i=1;i<=2;i++){roles(i);pickup(i);rout(i,false);rout(i,true);}
        campaign();
        System.out.println("WEST_FLAG_OK checks="+n+" compressed="+reloads+" corrupt="+rejected+" sides=2");
    }
}
