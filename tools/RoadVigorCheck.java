package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;

/** Deterministic check of the adapter's production state, attached to a real
 * compressed Forge player payload. Does not emulate damage or award events. */
public final class RoadVigorCheck {
    private static final UUID A=new UUID(36,1),B=new UUID(36,2);
    private static final UUID RUN=new UUID(36,3),OTHER=new UUID(36,4);
    private static int checks,reloads;
    private static void check(boolean pass,String reason){if(!pass)throw new AssertionError(reason);checks++;}
    private static CompoundTag roundTrip(CompoundTag input)throws Exception{
        var buf=new ByteArrayOutputStream();
        NbtIo.writeCompressed(input,buf);
        var copy=NbtIo.readCompressed(new ByteArrayInputStream(buf.toByteArray()));
        check(input.equals(copy),"NBT did not survive");reloads++;
        return copy;
    }
    private static void blade()throws Exception{
        var root=new CompoundTag();
        var profile=RoadEffort.profile(root,A,true);
        var bar=new RoadEffort(A,RUN,profile,0);
        check(bar.points()==100&&!bar.tired(),"initial");
        for(int i=0;i<5;i++){
            check(bar.swing()&&bar.swing(),"paid sweep");
            int balance=100-20*(i+1);
            check(bar.points()==balance,"sweep charged twice");
            for(int t=1;t<=16;t++){
                bar.advance(i*16+t,true);
                if(t==1)bar.miss();
            }
            check(bar.points()==balance,"busy regenerated or double animation");
        }
        check(bar.tired()&&!bar.swing()&&bar.points()==0,"unpaid swing");
        profile=RoadEffort.profile(roundTrip(root),A,false);
        bar=new RoadEffort(A,RUN,profile,90000);
        for(int i=0;i<=4;i++)bar.advance(90000+i,false);
        check(bar.points()==0,"offline or delay recovery");
        for(int t=5;t<=14;t++){
            bar.advance(90000+t,false);
            bar.advance(90000+t,false);
            check(bar.points()==2*(t-4),"duplicate rest");
        }
        check(bar.swing()&&bar.points()==0,"recovered swing");
        bar.advance(140000,false);
        check(bar.points()==0,"unobserved time");
        for(int t=1;t<=120;t++)bar.advance(140000+t,false);
        check(bar.points()==100,"recovery cap");
        bar.miss();bar.miss();
        check(bar.points()==80,"air swing");
        check(RoadEffort.award(profile,RUN,false)==0,"credit without damage");
    }
    private static void counter(boolean field)throws Exception{
        var root=new CompoundTag();
        var profile=RoadEffort.profile(root,A,true);
        var bar=field?RoadEffort.field(A,profile,973):new RoadEffort(A,RUN,profile,973);
        var track=profile.getCompound(field?"field":"fight");
        var blade=new RoadVigor.BladeAnimation();
        check(bar.shield(OTHER,5)==5&&bar.points()==92,"shield impact");
        for(long t=974;t<=1060;t++)bar.advance(t,false);
        check(bar.points()==100&&bar.swing(),"fresh counter");
        for(float damage:new float[]{6,1,1})check(bar.hit(damage,bar.swing(),0)==damage,"native sweep");
        for(int i=1;i<=3;i++){
            bar.advance(1060+i,true);
            blade.observe(bar,i-2,false);
            check(track.getLong("seq")==2&&bar.points()==80&&track.getInt("steps")==0,"charged counter animation "+i);
        }
        bar.advance(1070,true);blade.observe(bar,-1,false);
        bar.advance(1071,true);blade.observe(bar,0,false);
        check(bar.points()==60&&track.getLong("seq")==3,"two-frame air swing");
        bar.advance(1080,true);blade.observe(bar,0,false);
        check(bar.points()==40&&track.getLong("seq")==4,"first frame observed at zero");
        bar.advance(1090,true);blade.observe(bar,-1,true);
        bar.advance(1091,true);blade.observe(bar,0,false);
        check(bar.points()==40&&track.getLong("seq")==4,"exempt click became an air swing");
        bar.advance(1092,true);blade.observe(bar,1,false);
        bar.advance(1093,true);blade.observe(bar,0,false);
        var saved=RoadEffort.profile(roundTrip(root),A,false).getCompound(field?"field":"fight");
        check(saved.getInt("points")==20&&saved.getLong("seq")==5,"next air swing missing");
    }
    private static void block()throws Exception{
        var root=new CompoundTag();
        var profile=RoadEffort.profile(root,A,true);
        var bar=new RoadEffort(A,RUN,profile,1);
        var fighter=new RoadReserve(RUN,3);
        fighter.advance(1,true);
        fighter.raise();
        check(fighter.points()==100&&fighter.save()[2]==0,"raising a shield counted as an impact");
        for(int i=1;i<=12;i++){
            // A melee source followed by distinct projectiles in the same tick.
            var contact=i==1?A:new UUID(36,100+i);
            check(bar.shield(contact,10)==10&&bar.shield(contact,10)==10&&bar.points()==100-8*i,"shield duplicate");
            check(fighter.shield(1,contact,10)==10&&fighter.shield(1,contact,10)==10&&
                    fighter.points()==bar.points()&&fighter.save()[2]==i,"fighter contact "+i);
        }
        check(bar.shield(OTHER,10)==4&&bar.points()==4&&bar.tired(),"partial block");
        check(bar.shield(OTHER,5)==2&&bar.points()==4,"repeated block");
        check(fighter.shield(1,OTHER,10)==4&&fighter.shield(1,OTHER,5)==2&&
                fighter.points()==4&&fighter.save()[2]==13,"exhausted fighter shield");
        fighter=RoadReserve.restore(RUN,3,fighter.save());
        fighter.advance(600,true);
        check(fighter.points()==4&&fighter.save()[2]==13,"reloading restored shield stamina");
        check(fighter.shield(601,A,5)==2&&fighter.save()[2]==14,"same attacker on a later tick");
        for(int t=2;t<300;t++)bar.advance(t,true);
        check(bar.points()==4,"guard restored");
        check(RoadEffort.award(profile,RUN,false)==0,"guard earned a rank");
    }
    private static void delayedCut(boolean field){
        for(int delay=0;delay<=2;delay++)for(int start=-1;start<=0;start++){
            var profile=RoadEffort.profile(new CompoundTag(),A,true);
            var bar=field?RoadEffort.field(A,profile,883):new RoadEffort(A,RUN,profile,883);
            var receipt=profile.getCompound(field?"field":"fight");
            var blade=new RoadVigor.BladeAnimation();
            check(bar.swing()&&bar.hit(6,bar.swing(),0)==6,"charged direct cut");
            for(int dt=0;dt<12;dt++){
                int frame=dt-delay+start;
                boolean moving=dt>=delay&&frame<6;
                bar.advance(883+dt,moving);
                blade.observe(bar,moving?frame:1,false);
            }
            bar.advance(895,false);
            check(receipt.getLong("seq")==1&&bar.points()>=80,
                    "one cut charged twice delay="+delay+" frame="+start+" receipt="+receipt);
            if(delay==2&&start==-1)check(bar.points()==80&&receipt.getInt("steps")==0,"press cadence");
            check(bar.swing()&&receipt.getLong("seq")==2,"next attack not charged");
            bar.advance(896,true);blade.observe(bar,0,false);
            bar.advance(897,true);blade.observe(bar,-1,false);
            bar.advance(898,true);blade.observe(bar,0,false);
            check(receipt.getLong("seq")==3,"next air cut was forgiven");
            bar.advance(899,true);blade.observe(bar,-1,false);
            check(receipt.getLong("seq")==4,"air cut created another free animation");
            bar.advance(900,true);bar.swing();
            for(int t=901;t<=903;t++){
                bar.advance(t,true);
                blade.observe(bar,t==903?0:1,false);
            }
            check(receipt.getLong("seq")==6,"stale strike forgave a later miss");
        }
    }
    private static void bowAndRun()throws Exception{
        var root=new CompoundTag();
        var profile=RoadEffort.profile(root,A,true);
        var bar=new RoadEffort(A,RUN,profile,0);
        for(int t=1;t<=19;t++){
            bar.advance(t,true);bar.sprint();bar.sprint();
        }
        check(bar.points()==100,"early sprint charge");
        profile=RoadEffort.profile(roundTrip(root),A,false);
        bar=new RoadEffort(A,RUN,profile,50000);
        bar.sprint();check(bar.points()==80,"stride reset");
        for(int i=0;i<4;i++){
            for(int j=1;j<=20;j++)bar.advance(50000+20*i+j,true);
            check(bar.release()&&bar.points()==60-20*i,"paid arrow");
        }
        boolean full=bar.release();
        check(!full&&bar.points()==0,"unpaid arrow");
        for(int i=1;i<=70;i++)bar.advance(50080+i,false);
        check(bar.points()==100&&bar.hit(10,full,0)==4.5f,"flight adopted recovered strength");
        check(RoadEffort.award(profile,RUN,true)==0,"woods reward");
    }
    private static void training()throws Exception{
        var otherWorld=new CompoundTag();
        var world=new CompoundTag();
        var siblings=new CompoundTag();
        siblings.putString("othermod:coat","linen");world.put(Player.PERSISTED_NBT_TAG,siblings);
        check(RoadEffort.profile(world,A,false)==null&&siblings.size()==1,"read created data");
        var profile=RoadEffort.profile(world,A,true);
        var old=new RoadEffort(A,RUN,profile,0);
        old.hit(3,true,0);
        check(RoadEffort.award(profile,OTHER,false)==0,"wrong job");
        check(RoadEffort.profile(world,B,true)==null,"foreign owner");
        var next=new RoadEffort(A,OTHER,profile,1);
        check(next.points()==100&&RoadEffort.award(profile,RUN,false)==0&&
                RoadEffort.award(profile,OTHER,false)==0,"aborted job transferred");
        for(int i=0;i<4;i++){
            var run=new UUID(36,300+i);
            var bar=new RoadEffort(A,run,profile,20);
            var damage=bar.hit(10,true,RoadEffort.rank(profile));
            check(Math.abs(damage-(10+.4*i))<.00001,"rank damage");
            // Kill credit is not needed, but a damaging hit and actual hard
            // delivery must both be present and refer to this run.
            check(RoadEffort.rank(profile)==i,"rank before delivery");
            world=roundTrip(world);
            profile=RoadEffort.profile(world,A,false);
            check(RoadEffort.award(profile,run,false)==(i<3?i+1:0),"rank increment or cap");
            check(RoadEffort.award(profile,run,false)==0,"repeat delivery");
            var replay=new RoadEffort(A,run,profile,21);
            replay.hit(5,true,RoadEffort.rank(profile));
            check(RoadEffort.award(profile,run,false)==0,"reloaded old contract");
        }
        var respawn=new CompoundTag();
        respawn.put(Player.PERSISTED_NBT_TAG,world.getCompound(Player.PERSISTED_NBT_TAG).copy());
        check(RoadEffort.rank(RoadEffort.profile(roundTrip(respawn),A,false))==3,"lost rank on respawn");
        check(respawn.getCompound(Player.PERSISTED_NBT_TAG).getString("othermod:coat").equals("linen"),"other mod tag");
        check(RoadEffort.rank(RoadEffort.profile(otherWorld,A,true))==0,"rank copied between worlds");
    }
    public static void main(String[] args)throws Exception{
        blade();counter(false);counter(true);block();delayedCut(false);delayedCut(true);bowAndRun();training();
        System.out.printf("ROAD_VIGOR_OK checks=%d binary=%d cap=3 maxGain=12%% hits=45%% shield=40%%%n",checks,reloads);
    }
}
