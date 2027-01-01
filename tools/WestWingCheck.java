package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class WestWingCheck {
    static final long START=16400,OPEN=17400,DEADLINE=16900;
    static final UUID HERO=new UUID(12,84),OTHER=new UUID(18,19);
    private static int checks;
    private static void check(boolean test,String name){
        checks++;
        if(!test)throw new AssertionError(name);
    }
    private static WestClash dispatch(UUID id,int side){
        var w=new WestClash(id,START);
        check(!w.issueWing(HERO,16600)&&w.join(HERO,side,16600),"need commission");
        check(!w.issueWing(OTHER,16700)&&!w.issueWing(HERO,16599),"identity and time");
        return w;
    }
    private static void rules(){
        var opposite=dispatch(OTHER,2);
        check(!opposite.issueWing(HERO,16870),"opposing officer");
        var late=dispatch(OTHER,1);
        check(!late.issueWing(HERO,DEADLINE+1)&&!late.wing(),"after fork");
        check(late.withdraw(HERO)&&!late.issueWing(HERO,16899),"withdrawn");
        var old=WestClash.read(OTHER,START,opposite.save());
        check(!old.wing()&&!old.save().contains("wingMask"),"legacy unchanged");
        var w=dispatch(OTHER,1);
        check(w.issueWing(HERO,DEADLINE)&&!w.issueWing(HERO,DEADLINE),"single order");
        check(w.withdraw(HERO)&&w.wing(),"no recall on leaving");
        check(!w.startedFighting(),"order not combat");
        w=WestClash.read(OTHER,START,w.save());
        check(w.wing()&&w.withdrawn(HERO),"keep order");
        int on=0;
        for(int i=0;i<24;i++)if(w.arrived(i))on++;
        check(on==21&&w.alive(1)==12&&w.alive(2)==12,"no new men");
        w.advance(OPEN,true,false);
        for(int i=18;i<=20;i++){
            check(!w.updated(i,5,0,WestMelee.post(i),null),"cannot hit absent rear");
            int entry=WestRoute.wingEntry(i);
            check(!w.enter(i,null)&&!w.enter(i,WestRoute.wingAt(i,entry-1)),"must cross");
            check(w.enter(i,WestRoute.wingAt(i,entry))&&!w.enter(i,WestMelee.post(i)),"one arrival");
            w=WestClash.read(OTHER,START,w.save());
            check(w.arrived(i)&&w.reunited()==(i==20),"partial arrival");
        }
        check(w.updated(20,15,0,WestMelee.post(20),null),"now attackable");
    }
    private static void continuity(){
        var ford=new SandFront();
        var c=new WestCampaign(new UUID(121,152));
        c.step(14400,ford);
        for(int i=14401;i<=16400;i++){
            ford.campaign(i,false,false,0);
            c.step(i,ford);
        }
        check(c.meet(HERO)&&c.fight().join(HERO,1,16675)&&c.fight().issueWing(HERO,16822),"captain");
        var saved=c.save(new CompoundTag());
        var read=WestCampaign.read(saved);
        check(!read.locked()&&read.fight().wing(),"march reload");
        for(int n=0;n<7;n++){
            var damaged=saved.copy();
            var clash=damaged.getCompound("clash");
            switch(n){
                case 0 ->clash.putLong("wingAt",16901);
                case 1 ->clash.putLong("wingAt",16674);
                case 2 ->clash.putInt("wingMask",8);
                case 3 ->clash.putInt("wingMask",1);
                case 4 ->clash.putInt("side",2);
                case 5 ->clash.remove("wingMask");
                default ->clash.getList("men",Tag.TAG_COMPOUND).getCompound(20).putFloat("hp",9);
            }
            var bad=WestCampaign.read(damaged);
            check(bad.locked()&&bad.save(new CompoundTag()).equals(damaged),"damaged "+n);
        }
        read.step(OPEN,ford);
        var w=read.fight();
        w.advance(OPEN+99,true,false);w.advance(OPEN+100,true,false);
        check(!w.arrived(18),"live needs coordinates");
        w.advance(OPEN+101,true,true);
        check(w.pact()&&w.ended()!=0,"ceasefire");
    }
    private static void away(){
        for(int k=0;k<300;k++){
            UUID id=new UUID(k+1,152);
            var a=dispatch(id,1);
            check(a.issueWing(HERO,16800),"request");
            var b=WestClash.read(id,START,a.save());
            a.advance(OPEN+1499,false,false);
            b.advance(OPEN+100,false,false);
            check(b.reunited(),"unseen entry");
            for(int i=18;i<=20;i++)check(b.hp(i)==20&&b.spent(i)==0,"first interval");
            b=WestClash.read(id,START,b.save());
            for(int n=101;n<=1499;n+=13)b.advance(OPEN+n,false,false);
            check(a.save().equals(b.save()),"same remote outcome "+k);
        }
    }
    public static void main(String[] args){
        rules();continuity();away();
        System.out.println("WEST_WING_OK checks="+checks+" catchups=300");
    }
}
