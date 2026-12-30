package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import static cn.crownatlas.WoodlandWatch.*;

/** No running world, registry, commands or live player needed. */
public final class WoodlandWatchCheck {
    private static int checks,saves;
    private static final UUID OWNER=new UUID(123,456),STRANGER=new UUID(123,457);
    private static final String P=Player.PERSISTED_NBT_TAG;
    private static void check(boolean pass,String why){
        if(!pass)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag disk(CompoundTag root)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(root,out);
        var read=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        check(root.equals(read),"record changed on disk");
        saves++;
        return read;
    }
    private static void reject(CompoundTag data,String why){
        var before=data.copy();
        check(Float.isNaN(health(data,OWNER))&&!posted(data,OWNER)&&!rejoin(data,OWNER,1,4)&&
                !wound(data,OWNER,0)&&before.equals(data),why);
    }
    private static void nearbyLogin(CompoundTag existing)throws IOException{
        var loaded=disk(existing);
        float hp=health(loaded,OWNER);
        check(hp>0&&posted(loaded,OWNER)&&health(loaded,OWNER)==hp,"login healed guard");
        check(!rejoin(loaded,STRANGER,1,4)&&!rejoin(loaded,OWNER,90,4)&&
                !rejoin(loaded,OWNER,2,25*25),"rest on regular approach or foreign save");
        for(double distance:new double[]{0,1,2,4,5,10,16}){
            check(rejoin(loaded,OWNER,2,distance*distance),"lost known guard "+distance);
            check(!admit(false,distance*distance,true),"first sight spawn");
            check(admit(false,distance*distance,false)==(distance>=16),"initial proximity");
        }
        // Even if the returning traveller stands on the sentry's exact post,
        // a real, distinct position is available on flat open ground. Live
        // terrain, water and entity collision are checked separately in-world.
        for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++){
            var p=candidate(0).add(x*.25,0,z*.25);
            boolean room=false;
            for(int i=0;i<17;i++){
                var at=candidate(i);
                double gap=at.subtract(p).horizontalDistanceSqr();
                if(!admit(true,gap,true))continue;
                check(gap>=4&&at.distanceToSqr(candidate(0))<=9,"unsafe return");
                room=true;break;
            }
            check(room,"no free return position");
        }
        check(!admit(true,3.99,false)&&!admit(true,Double.NaN,true)&&
                !admit(false,Double.POSITIVE_INFINITY,false),"invalid landing");
        long now=125;
        for(int i=0;i<40;i++){
            check(!engage(9,9,now+i,now+40,0),"struck during login");
            check(engage(9,9,now+i,0,0),"first meeting got free rest");
            check(engage(9,9,now+i,now+40,now+80),"first blow left immunity");
        }
        check(engage(9,9,now+40,now+40,0)&&!engage(289,9,now+2,now+40,now+80),"rest/leash");
    }
    private static void pressure(){
        var press=new Press();
        for(int t=0;t<96;t++){
            check(press.step(t,Pose.OPEN,0,2.3,false,false)==(t%24<6),"unbounded press");
            check(!press.step(t,Pose.OPEN,0,2.3,false,false),"repeat order");
        }
        for(int age=-1;age<=16;age++){
            check(new Press().step(60,Pose.WINDUP,age,2.4,true,false)==(age>=0&&age<4),
                    "moved through locked finish");
            check(!new Press().step(60,Pose.WINDUP,age,2.4,true,true),"walked through a guard");
            check(!new Press().step(60,Pose.RECOVERY,age,2.4,true,false),"walked during recovery");
        }
        var interrupted=new Press();
        check(interrupted.step(15,Pose.OPEN,0,1.8,false,false),"stationary contact");
        check(!interrupted.step(16,Pose.OPEN,0,1.8,false,true)&&
                !interrupted.step(17,Pose.OPEN,0,1.8,false,false),"resumed broken advance");
        check(interrupted.step(39,Pose.OPEN,0,2.9,true,false),"ignored exposed swing");
        for(double gap:new double[]{-1,0,1.32,3.201,Double.NaN,Double.POSITIVE_INFINITY})
            check(!new Press().step(0,Pose.OPEN,0,gap,true,false),"invalid press range");
        check(!new Press().step(0,Pose.OPEN,0,2.9,false,false),"advanced on an idle player out of reach");
        check(!new Press().step(0,Pose.GUARD,0,1.8,true,false),"abandoned guard");
        check(!new Press().step(0,Pose.WINDUP,0,2.9,true,false),"extended a committed attack");
    }
    public static void main(String[] args)throws Exception{
        pressure();
        var root=new CompoundTag();
        check(health(root,OWNER)==20&&root.isEmpty(),"scouting writes data");
        for(float h:new float[]{0,7,20,25,-1,Float.NaN,Float.POSITIVE_INFINITY})
            check(!wound(root,OWNER,h)&&root.isEmpty(),"invalid damage");
        check(!rejoin(root,OWNER,1,0)&&root.isEmpty(),"unposted guard on login");
        var persistent=new CompoundTag();
        persistent.putInt("other",18);root.put(P,persistent);
        check(posted(root,OWNER)&&health(root,OWNER)==20,"first posting");
        nearbyLogin(root);
        check(!wound(root,OWNER,14.5f)&&health(root,OWNER)==14.5f,"wound");
        nearbyLogin(root);
        root=disk(root);
        var before=root.copy();
        check(!wound(root,OWNER,19)&&!wound(root,STRANGER,0)&&root.equals(before),"stale or foreign body");
        check(Float.isNaN(health(root,STRANGER)),"owner");
        check(!wound(root,OWNER,3.5f)&&health(root,OWNER)==3.5f,"second wound");
        var bad=root.copy();bad.putInt(P,0);reject(bad,"broken persisted root");
        bad=root.copy();bad.getCompound(P).putInt(KEY,0);reject(bad,"broken namespace");
        bad=root.copy();bad.getCompound(P).getCompound(KEY).putDouble("v",1.1);reject(bad,"wrong version type");
        bad=root.copy();bad.getCompound(P).getCompound(KEY).putInt("hp",0);reject(bad,"wrong health type");
        bad=root.copy();bad.getCompound(P).getCompound(KEY).putBoolean("other",true);reject(bad,"future version");
        for(String key:new String[]{"v","owner","hp"}){
            bad=root.copy();bad.getCompound(P).getCompound(KEY).remove(key);reject(bad,"missing "+key);
        }
        for(float h:new float[]{-1,21,Float.NaN,Float.NEGATIVE_INFINITY}){
            bad=root.copy();bad.getCompound(P).getCompound(KEY).putFloat("hp",h);reject(bad,"invalid health");
        }
        check(wound(root,OWNER,0),"clear once");
        root.getCompound(P).putBoolean("crownatlas:grey_arrows",true);
        var clone=new CompoundTag();clone.put(P,disk(root).getCompound(P).copy());
        check(health(clone,OWNER)==0&&clone.getCompound(P).getInt("other")==18,"respawn");
        check(!posted(clone,OWNER)&&!rejoin(clone,OWNER,2,4)&&health(clone,OWNER)==0,"revived on login");
        before=clone.copy();
        for(int i=0;i<=20;i++)check(!wound(clone,OWNER,i)&&before.equals(clone),"duplicate clearance");
        check(inRange(76*76,false)&&!inRange(76*76+.01,false)&&inRange(96*96,true)&&!inRange(96*96+.01,true),"hysteresis");
        check(!inRange(-1,false)&&!inRange(Double.NaN,true),"invalid range");
        check(engage(100,100,80,0,80)&&!engage(101,100,80,0,80),"detour");
        check(engage(256,256,79,0,80)&&!engage(257,256,79,0,80)&&!engage(200,400,79,0,80),"pursuit");
        System.out.println("WOODLAND_WATCH_CHECK_OK checks="+checks+" saves="+saves);
    }
}
