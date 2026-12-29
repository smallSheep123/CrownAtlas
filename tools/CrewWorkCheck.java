package cn.crownatlas;

import io.netty.buffer.Unpooled;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;

import static cn.crownatlas.ShipRecord.Job.*;
import static cn.crownatlas.ShipRecord.Stage.*;

/** Independent of the game clock. These checks cover wages in the
 * production ledger and the client's read-only offer, not motion or input. */
public final class CrewWorkCheck {
    private static final UUID PERSON=new UUID(33,1),OTHER=new UUID(33,2);
    private static int checks,roundtrips;
    private CrewWorkCheck(){}
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static ShipRecord assigned(ShipRecord.Job job){
        var v=new ShipRecord(6);
        v.commission(PERSON,job,7);
        v.stage=SAILING;
        return v;
    }
    private static void place(ShipRecord v,double fraction,long time){
        var lane=SailingLane.between(6,7);
        double s=lane.length()*fraction;
        var p=lane.at(s);
        v.course=new VesselCourse(6,7,s,p.x(),p.z(),p.yaw(),0,0,false,0,true);
        v.sailingTicks=time;
        v.stage=fraction==1?ARRIVAL:SAILING;
    }
    private static ShipRecord load(ShipRecord v,int bits){
        var t=v.write();t.putInt("extraHands",bits);
        return new ShipRecord(t);
    }
    private static void rejected(CompoundTag t){
        try{new ShipRecord(t);throw new AssertionError("accepted invalid credit");}
        catch(IllegalArgumentException expected){checks++;}
    }
    private static VoyageBook roundtrip(VoyageBook v)throws Exception{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(v.save(new CompoundTag()),out);
        var copy=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!copy.locked(),"valid wages locked");
        roundtrips++;
        return copy;
    }
    private static void wire(){
        for(var task:ShipWatch.Task.values())for(int i=0;i<8;i++)for(int t=0;t<=60;t++){
            var view=new CrewWork.View(task,i,12345678901L+t,t,i+1,t%2==0);
            var b=new FriendlyByteBuf(Unpooled.buffer());
            try{
                view.write(b);b.writeInt(0x7a8);
                check(view.equals(CrewWork.View.read(b))&&b.readInt()==0x7a8&&!b.isReadable(),"offer packet");
            }finally{b.release();}
        }
    }
    private static void rejectedCases(){
        var v=assigned(HAND);
        var ordinary=v.write();
        check(!ordinary.contains("extraHands")&&new ShipRecord(ordinary).assist.pay()==0,"legacy NBT");
        for(int bad:new int[]{1,256,-1,Integer.MAX_VALUE,Integer.MIN_VALUE}){
            var t=ordinary.copy();t.putInt("extraHands",bad);rejected(t);
        }
        var text=ordinary.copy();text.putString("extraHands","1");rejected(text);
        place(v,0,59);check(!CrewWork.valid(1,v),"partial help");
        place(v,0,60);check(CrewWork.valid(1,v)&&!CrewWork.valid(2,v),"unreachable slot");
        place(v,0,120);check(!CrewWork.valid(3,v),"impossible distance");
        place(v,1.0/8-1e-6,7500);
        check(load(v,2).assist.pay()==1,"reverse across border lost wages");
        var passenger=assigned(PASSAGE);place(passenger,1,40000);
        for(int bits=1;bits<=255;bits++)check(!CrewWork.valid(bits,passenger),"passenger gained pay");
        var berth=new ShipRecord(6);berth.sailingTicks=9000;
        check(!CrewWork.valid(1,berth),"unissued work");
    }
    private static void payroll(ShipRecord.Job job,int base)throws Exception{
        var sample=assigned(job);
        place(sample,1,41000);
        for(int mask=0;mask<=255;mask++){
            var v=load(sample,mask);
            check(v.assist.pay()==Integer.bitCount(mask)&&v.wage()==base+Integer.bitCount(mask),"mixed wages");
            check(new ShipRecord(v.write()).wage()==v.wage(),"wage after NBT");
        }
        var b=new VoyageBook();
        var v=new ShipRecord(6);
        check(b.offer(v)&&b.bookPassage(v,PERSON,job,7),"hire");
        for(int i=0;i<8;i++){
            place(v,(i+.5)/8,4200L*(i+1));
            var credits=new CompoundTag();
            credits.putInt("extraHands",(2<<i)-1);
            v.assist.load(credits,v);
            b=roundtrip(b);v=b.contract(PERSON);
            check(v!=null&&v.assist.pay()==i+1&&v.wage()==0&&b.coins(PERSON)==6,"advance wages");
            check(!b.settle(v,PERSON)&&!b.settle(v,OTHER),"settled at sea");
        }
        place(v,1,40000);
        b=roundtrip(b);v=b.contract(PERSON);
        check(!b.settle(v,OTHER)&&b.settle(v,PERSON)&&!b.settle(v,PERSON),"double pay");
        check(b.coins(PERSON)==6+base+8&&v.assist.pay()==0&&v.free(),"final wages");
        check(b.bookPassage(v,PERSON,job,6)&&v.assist.pay()==0,"new voyage inherited tally");
        v.stage=SAILING;v.sailingTicks=240;
        var credits=new CompoundTag();
        credits.putInt("extraHands",1);
        v.assist.load(credits,v);
        check(b.forfeit(v,PERSON)&&b.coins(PERSON)==6+base+8,"abandoned work paid");
        b=roundtrip(b);
        check(b.contract(PERSON)==null&&b.coins(PERSON)==6+base+8&&b.coins(OTHER)==6,"balance after save");
    }
    public static void main(String[] args)throws Exception{
        wire();rejectedCases();
        payroll(HAND,4);payroll(CAPTAIN,6);payroll(WATCH,5);
        System.out.println("CrewWorkCheck PASS checks="+checks+" NBT="+roundtrips+" payMasks=768");
    }
}
