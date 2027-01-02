package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestScout.*;

/** No client or live save. The real sight rays and countdown are measured
 * by regional_west_scout; keep the clock, identity and continuity here. */
public final class WestScoutCheck {
    private static final UUID ROAD=new UUID(213,1),WHO=new UUID(213,2),ALT=new UUID(213,3);
    private static int checks;
    private static void test(boolean yes,String message){
        if(!yes)throw new AssertionError("scout "+checks+" "+message);
        checks++;
    }
    private static CompoundTag disk(CompoundTag t)throws IOException{
        var bytes=new ByteArrayOutputStream();NbtIo.writeCompressed(t,bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static void campaign(boolean early)throws IOException{
        var f=new SandFront();var c=new WestCampaign(ROAD);
        int start=early?118:16000,call=start+400,war=start+1400;
        f.step(start,true,0);c.step(call,f);
        var batch=c.batch();
        for(long tick=call-1;tick<=war;tick++){
            boolean live=tick>=call&&tick<war;
            test(marching(c,tick)==live&&neutral(c,f,WHO,tick)==live,"phase");
            test(seconds(war,tick)==(live?(war-tick+19)/20:0),"clock");
        }
        test(!c.met(WHO)&&f.sideOf(WHO)==0&&c.fight().ally(WHO)==0,"free choice");
        var book=c.save(new CompoundTag());
        var root=new CompoundTag();
        root.putString("legacy","yes");
        var data=new CompoundTag();data.putInt("silver",6);root.put(Player.PERSISTED_NBT_TAG,data);
        test(!heard(root,batch)&&remember(root,batch)&&heard(root,batch)&&!remember(root,batch),"single delivery");
        var again=WestCampaign.read(disk(book));
        var loaded=disk(root);
        test(!again.locked()&&heard(loaded,again.batch())&&!remember(loaded,batch)&&
                !heard(loaded,ALT)&&remember(loaded,ALT)&&!heard(loaded,batch)&&
                loaded.getCompound(Player.PERSISTED_NBT_TAG).size()==2&&
                loaded.getCompound(Player.PERSISTED_NBT_TAG).getInt("silver")==6&&
                loaded.getString("legacy").equals("yes"),"one receipt after reload");
        test(c.save(new CompoundTag()).equals(book)&&again.save(new CompoundTag()).equals(book),"changed army");
        test(f.join(WHO,1)&&!neutral(c,f,WHO,call)&&f.withdraw(WHO)&&!neutral(c,f,WHO,call),"other pledge");
        test(c.fight().join(ALT,2,call+20)&&!neutral(c,f,ALT,call+32)&&c.fight().withdraw(ALT)&&
                !neutral(c,f,ALT,call+42),"resigned soldier");
        c.step(war,f);test(!marching(c,war-1),"already at war");
    }
    private static void steps(){
        for(int i:new int[]{2,4}){
            int sign=i==2?1:-1;
            for(int k=0;k<6;k++){
                var tracker=new WestScout();
                for(int t=300;t<=324;t+=PERIOD){
                    if(t==316&&k==3)continue;
                    var at=WestRoute.at(i,WestRoute.Plan.BATTLE,t);
                    double x=sign*at.x,player=k==1?42:k==2?-t*.16:x-4;
                    boolean ok=tracker.following(k==4&&t==316?ALT:ROAD,k==5&&t==316?2:1,t,x,player);
                    test(ok==(k==0&&t>=320),"following "+i+"/"+k+"/"+t);
                }
            }
        }
        var eye=new Vec3(11460.5,77.6,7992.5);
        var target=WestRoute.at(15,WestRoute.Plan.BATTLE,850);
        var end=eye.add(target.add(0,1.2,0).subtract(eye).normalize().scale(64));
        var shot=SandLens.aim(eye,end,new AABB(target.x-.3,target.y,target.z-.3,target.x+.3,target.y+1.8,target.z+.3));
        var half=eye.lerp(target.add(0,1.2,0),.5);
        var wall=new AABB(half,half).inflate(.5);
        test(shot!=null&&shot.exact()&&SandLens.obstructs(eye,shot,wall)&&
                !SandLens.obstructs(eye,shot,wall.move(2,0,0)),"foreground");
        for(int n=0;n<=12;n++)test(BattleSight.estimate(n)<=n&&n-BattleSight.estimate(n)<=1,"invented soldiers");
    }
    public static void main(String[] args)throws Exception{
        campaign(true);campaign(false);steps();
        for(int t:new int[]{2400,14400}){
            var c=new WestCampaign(ROAD);c.step(t,new SandFront());
            test(!marching(c,t)&&!marching(c,t+280),"non-battle");
        }
        var bad=new CompoundTag();bad.putString(Player.PERSISTED_NBT_TAG,"old");
        var copy=bad.copy();test(!remember(bad,ROAD)&&copy.equals(bad),"overwrote old player");
        System.out.println("WEST_SCOUT_OK checks="+checks+" early=true late=true reload=true naturalSlots=2,4");
    }
}
