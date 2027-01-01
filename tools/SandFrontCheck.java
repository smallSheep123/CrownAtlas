package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandFront.*;

/** No level or game client. Exercise the same NBT, columns, fatigue and clock as the physical field. */
public final class SandFrontCheck {
    private static final long START=100,WAR=START+MUSTER,END=WAR+BATTLE,NEXT=END+REST;
    private static final UUID ADA=new UUID(1,1),BEN=new UUID(1,2),NEUTRAL=new UUID(1,3);
    private static int checks;
    private static void check(boolean condition){
        checks++;
        if(!condition)throw new AssertionError("check "+checks);
    }
    private static CompoundTag state(SandFront f){return f.save(new CompoundTag());}
    private static SandFront reopen(SandFront f)throws IOException{
        var tag=state(f);var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,bytes);
        var next=SandFront.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!next.locked()&&!next.isDirty()&&tag.equals(state(next)));return next;
    }
    private static CompoundTag row(CompoundTag t,int i){return t.getList("army",Tag.TAG_COMPOUND).getCompound(i);}
    private static void bad(SandFront good,Consumer<CompoundTag> edit){
        var data=state(good);
        edit.accept(data);
        var f=SandFront.read(data);
        check(f.locked()&&!f.isDirty()&&!f.step(NEXT,true,1)&&!f.join(ADA,1)&&!f.wound(good.batch(),0,0));
        check(state(f).equals(data)&&f.owner()==0&&f.phase()==Phase.PEACE);
    }
    private static SandFront start(){
        var f=new SandFront();
        check(!f.locked()&&!f.step(START,false,0)&&f.phase()==Phase.PEACE&&f.batch()==null);
        check(f.step(START,true,0)&&f.phase()==Phase.STANDOFF&&f.remaining(START)==1400);
        check(!f.step(START,true,0)&&!f.step(WAR-1,false,0)&&f.remaining(WAR-1)==1);
        check(f.owner()==0&&f.alive(1)==12&&f.alive(2)==12&&f.arrows(1)==32&&f.arrows(2)==32);
        return f;
    }
    private static void allegiance()throws IOException{
        var f=start();var id=f.batch();
        var cols=new HashSet<UUID>();
        for(int i=0;i<LIMIT;i++){
            cols.add(group(id,i));
            check(group(id,i).equals(group(id,i/6*6))&&side(i)==(i%6<3?1:2));
            check(bow(i)==(i%6==2||i%6==4)&&f.hp(i)==20&&f.spent(i)==0);
            check(SandField.inside(SandField.post(i))&&SandField.inside(SandField.approach(i)));
        }
        check(cols.size()==4&&group(null,1)==null&&side(MAX)==0&&!f.inCompany(24)&&!bow(-2));
        check(!f.join(null,2)&&!f.join(new UUID(0,0),2)&&!f.join(ADA,3)&&!f.withdraw(ADA));
        check(f.join(ADA,1)&&f.join(BEN,2)&&!f.join(ADA,1)&&!f.join(ADA,2));
        check(!f.opposing(id,3,ADA)&&!f.opposing(id,0,3)&&!f.wound(id,0,1)&&!f.shot(id,2,1));
        check(f.withdraw(ADA)&&!f.withdraw(ADA));
        f=reopen(f);
        check(f.allegiance(ADA)==-1&&f.sideOf(ADA)==0&&!f.join(ADA,2)&&f.join(ADA,1));
        check(f.step(WAR,true,0)&&f.phase()==Phase.WAR&&f.remaining(WAR)==1500);
        f=reopen(f);
        check(!f.withdraw(ADA)&&!f.join(NEUTRAL,2)&&f.batch().equals(id));
        for(int i=0;i<LIMIT;i++){
            for(int j=0;j<LIMIT;j++)check(f.opposing(id,i,j)==(side(i)!=side(j)));
            check(f.opposing(id,i,ADA)==(side(i)==2)&&f.opposing(id,i,BEN)==(side(i)==1));
            check(!f.opposing(id,i,NEUTRAL)&&!f.opposing(BEN,i,ADA));
        }
        check(f.wound(id,0,0)&&!f.wound(id,0,20)&&f.alive(1)==11&&!f.opposing(id,3,0)&&!f.opposing(id,0,BEN));
        for(int i=1;i<LIMIT;i++)if(side(i)==1)check(f.wound(id,i,0));
        f=reopen(f);
        check(f.step(WAR+29,true,1)&&f.phase()==Phase.TRUCE&&f.owner()==2&&f.remaining(WAR+29)==48000);
        f=reopen(f);
        check(f.allegiance(ADA)==0&&f.sideOf(BEN)==0&&!f.opposing(id,3,ADA)&&!f.wound(id,3,0)&&!f.shot(id,4,1));
        check(!f.step(WAR+29+REST-1,true,1)&&f.step(WAR+29+REST,true,1)&&f.phase()==Phase.STANDOFF);
        check(f.owner()==0&&f.alive(1)==12&&!f.batch().equals(id)&&f.join(ADA,2));
        check(f.step(WAR+29+REST+MUSTER,false,0)&&!f.wound(id,0,0)&&!f.shot(id,2,1));
    }
    private static void mixed()throws IOException{
        var f=start();var id=f.batch();
        check(f.step(WAR,true,0));
        for(int i=0;i<LIMIT;i++){
            var at=SandField.post(i);
            var bar=RoadReserve.gate(group(id,i),i%6);
            bar.advance(17,false);check(bar.commit(bow(i)));
            if(bow(i))check(!f.remember(id,i,at,bar)&&f.shot(id,i,1));
            check(!f.remember(BEN,i,at,bar)&&!f.remember(id,i,at.add(400,0,0),bar));
            check(f.remember(id,i,at,bar)&&!f.remember(id,i,at,bar));
            check(f.wound(id,i,19.5f)&&!f.wound(id,i,20)&&!f.wound(id,i,Float.NaN));
        }
        check(!f.wound(id,24,0)&&!f.wound(id,7,-1)&&!f.shot(id,2,1)&&!f.shot(id,2,3)&&!f.shot(id,3,1));
        check(!f.remember(id,0,new Vec3(Double.NaN,68,8209.5),f.effort(0)));
        check(!f.remember(id,0,SandField.center(),RoadReserve.gate(group(id,0),0)));
        check(!f.step(WAR,true,0));
        var early=reopen(f);
        check(early.step(WAR+100,false,0)&&early.spent(2)==1&&early.hp(3)==19.5f);
        f.step(WAR+63,true,0);
        f=reopen(f);
        check(f.step(WAR+100,false,0)&&state(f).equals(state(early)));
        for(int i=0;i<LIMIT;i++){
            var bar=f.effort(i);bar.raise();
            check(f.effort(i).canRaise()&&f.last(i).equals(SandField.post(i)));
            check(f.effort(i).points()==80&&f.effort(i).save()[2]==1&&f.spent(i)==(bow(i)?1:0));
        }
        check(f.step(WAR+200,false,0)&&!f.step(WAR+200,false,0)&&!f.step(WAR+199,true,0));
        f=reopen(f);
        check(f.hp(0)<19.5f&&f.hp(3)<19.5f&&f.spent(2)==2&&f.arrows(1)==24&&f.arrows(2)==24);
        for(int i=0;i<LIMIT;i++){
            check(f.effort(i).save()[2]==2&&f.effort(i).points()==80&&f.last(i).equals(SandField.post(i)));
            check(Arrays.equals(f.effort(i).save(),row(state(f),i).getLongArray("effort")));
        }
        for(int k=3;k<=8;k++)check(f.shot(id,2,k));
        check(!f.shot(id,2,9)&&f.spent(2)==8&&f.arrows(1)==18);
        check(f.wound(id,2,0)&&f.last(2)==null&&f.effort(2)==null&&!f.remember(id,2,SandField.center(),f.effort(4)));
        check(f.wound(id,4,0)&&f.arrows(2)==18);
        f=reopen(f);
        check(f.spent(2)==8&&f.hp(2)==0&&f.spent(4)==2&&f.hp(4)==0);
        check(f.step(END,true,2)&&f.owner()==2&&f.phase()==Phase.TRUCE);
        check(!f.remember(id,3,SandField.center(),f.effort(3))&&reopen(f).owner()==2);
    }
    private static void unattended()throws IOException{
        var start=start();
        var sparse=reopen(start);var ticks=reopen(start);
        check(sparse.step(END,false,0));
        for(long now=START;now<=END;now++){
            ticks.step(now,false,0);
            if(now%197==0)ticks=reopen(ticks);
        }
        check(state(sparse).equals(state(ticks))&&ticks.phase()==Phase.TRUCE&&ticks.owner()!=0);
        check(ticks.alive(1)==4&&ticks.alive(2)==4&&ticks.arrows(1)==0&&ticks.arrows(2)==0);
        // Damage to the leading shields changes which side secures the
        // road. Walking away must not reinstall a predetermined winner.
        for(int side=1;side<=2;side++){
            var changed=reopen(start);
            check(changed.step(WAR,true,0));
            for(int i=side==1?0:3;i<LIMIT;i+=6)check(changed.wound(changed.batch(),i,1));
            changed=reopen(changed);
            check(changed.step(END,false,0)&&changed.owner()==3-side&&changed.alive(side)==0);
            check(reopen(changed).owner()==3-side);
        }
        check(!ticks.step(END,false,1)&&!ticks.step(NEXT-1,true,0)&&ticks.remaining(NEXT-1)==1);
        check(ticks.step(NEXT,false,0)&&ticks.phase()==Phase.PEACE&&ticks.batch()==null&&ticks.owner()==0);
        var cleared=state(reopen(ticks));var first=state(sparse);
        var expected=state(new SandFront());
        expected.putInt("v",4);
        expected.put("campaign",new SandCampaign(new SandCampaign.Result(first.getUUID("world"),
                START,END,sparse.owner()),null).write());
        check(cleared.equals(expected));
        check(start.step(Long.MAX_VALUE-1,false,0)&&start.phase()==Phase.PEACE&&!start.step(Long.MAX_VALUE,true,0));
        for(int held=0;held<=2;held++){
            var near=start();
            check(near.step(WAR,true,0)&&near.step(END,true,held)&&near.owner()==held);
            check(near.alive(1)==12&&near.alive(2)==12&&near.arrows(1)==32&&near.arrows(2)==32);
            check(reopen(near).owner()==held);
        }
    }
    // Replay the same changes of authority at full tick rate and with the
    // server catching up only at each hand-off. Local damage is supplied to
    // both copies. Neither reload nor absence may duplicate a single attack.
    private static void handoffs()throws IOException{
        var random=new Random(0x5a4d75);
        for(int run=0;run<12;run++){
            var dense=start();var sparse=reopen(dense);
            var id=dense.batch();
            long now=WAR;
            check(dense.step(now,false,0)&&sparse.step(now,false,0));
            while(now<END&&dense.phase()==Phase.WAR){
                boolean local=random.nextBoolean();
                int held=local?random.nextInt(3):0;
                long end=Math.min(END,now+1+random.nextInt(227));
                if(local){
                    int i=random.nextInt(LIMIT);
                    float next=dense.hp(i)-.5f;
                    boolean hurt=next>=0;
                    check(dense.wound(id,i,next)==hurt&&sparse.wound(id,i,next)==hurt);
                    int spent=dense.spent(i)+1;
                    boolean shot=next>0&&bow(i)&&spent<=8;
                    check(dense.shot(id,i,spent)==shot&&sparse.shot(id,i,spent)==shot);
                }
                if(random.nextBoolean())sparse=reopen(sparse);
                for(long tick=now+1;tick<=end;tick++)dense.step(tick,local,held);
                sparse.step(end,local,held);
                check(state(dense).equals(state(sparse))&&!sparse.step(end,local,held));
                now=end;
            }
            check(reopen(sparse).phase()==Phase.TRUCE);
        }
    }
    private static void damaged()throws IOException{
        var f=start();check(f.join(ADA,1));
        bad(f,t->t.remove("v"));bad(f,t->t.putInt("v",2));bad(f,t->t.putBoolean("future",true));
        bad(f,t->t.putUUID("world",ADA));bad(f,t->t.putUUID("batch",BEN));
        bad(f,t->t.putLong("opened",Long.MAX_VALUE));bad(f,t->t.putLong("tick",START+1));
        bad(f,t->t.getList("army",Tag.TAG_COMPOUND).remove(4));
        bad(f,t->row(t,4).putFloat("hp",19));
        bad(f,t->t.getList("volunteers",Tag.TAG_COMPOUND).getCompound(0).putInt("side",3));
        bad(f,t->{var list=t.getList("volunteers",Tag.TAG_COMPOUND);list.add(list.getCompound(0).copy());});
        check(f.step(WAR+100,false,0));
        check(f.remember(f.batch(),0,SandField.post(0),f.effort(0)));
        bad(f,t->t.putInt("rounds",15));bad(f,t->row(t,2).putInt("spent",9));
        bad(f,t->row(t,3).putInt("spent",1));bad(f,t->row(t,2).putInt("spent",0));
        bad(f,t->row(t,0).putDouble("x",0));bad(f,t->row(t,0).remove("z"));
        bad(f,t->row(t,0).putFloat("hp",Float.NaN));bad(f,t->row(t,0).putFloat("hp",0));
        bad(f,t->row(t,0).putLongArray("effort",new long[]{101,0,1,0,0,0,0}));
        check(f.step(END,false,0));
        bad(f,t->t.putInt("owner",3-f.owner()));bad(f,t->t.putLong("tick",END-1));
        bad(f,t->t.putInt("holder",7));bad(f,t->t.putBoolean("observed",true));
        check(reopen(f).phase()==Phase.TRUCE);
    }
    public static void main(String[] args)throws Exception{
        allegiance();mixed();unattended();handoffs();damaged();
        System.out.println("SandFrontCheck OK checks="+checks+" roster=12v12 quiver=8 periods=15 packedNBT=true");
    }
}
