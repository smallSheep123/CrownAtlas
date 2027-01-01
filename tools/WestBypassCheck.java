package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestBypass.*;
import static cn.crownatlas.WestRoute.Plan;

/** Budget, route and campaign ownership without a client. Physical walking
 * and asking the officer are exercised separately by regional_west_bypass. */
public final class WestBypassCheck {
    private static final UUID HERO=new UUID(147,1),WORLD=new UUID(147,2);
    private static int checks,loads,first,tail;
    private static double ranks=Double.MAX_VALUE,armies=ranks,road=ranks;
    private static void check(boolean condition,String label){
        checks++;if(!condition)throw new AssertionError("west bypass "+label);
    }
    private static CompoundTag data(WestCampaign c){return c.save(new CompoundTag());}
    private static WestCampaign reload(WestCampaign c)throws IOException{
        var out=new ByteArrayOutputStream();var t=data(c);NbtIo.writeCompressed(t,out);
        var read=WestCampaign.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!read.locked()&&t.equals(data(read)),"same state across reload");
        loads++;return read;
    }
    private static WestCampaign march(UUID world,SandFront f){
        var c=new WestCampaign(world);
        c.step(16400,f);
        check(c.plan()==Plan.BATTLE&&c.fight().opened()==17400,"original deployment");
        return c;
    }
    private static double horizontal(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
    private static void geometry()throws IOException{
        var f=new SandFront();f.step(16000,true,0);
        var c=march(WORLD,f);
        var run=identity(c.batch());
        check(!run.equals(identity(march(HERO,f).batch())),"foreign company");
        long start=c.fight().opened();
        check(at(0,c,start-221)==null&&at(-1,c,start)==null&&at(SIZE,c,start)==null,"absent");
        var lead=new Vec3[SIZE];var file=new Vec3[SIZE];
        var line=CoachMotion.route(134,123);
        var strike=new RoadEngagement(RoadEngagement.Site.WEST,c.batch());
        check(c.scene.bypass.marching()&&!c.scene.bypass.inCompany(SIZE)&&
                !c.scene.bypass.hostile(null,null),"neutral command");
        for(int i=0;i<WestCampaign.COUNT;i++)check(!run.equals(SandFront.group(c.batch(),i)),"distinct run");
        int past=0;
        for(long now=start-220;now<=start-220+WestRoute.duration(Plan.DETOUR);now++){
            c.step(now,f);
            if(now==start+320||now==start+750){
                c=reload(c);
                check(identity(c.batch()).equals(run)&&c.scene.vacant()&&!c.met(HERO)&&
                        !c.scene.bypass.asked(HERO),"transient witness");
            }
            for(int i=0;i<SIZE;i++){
                var p=at(i,c,now);
                check(p!=null&&c.scene.bypass.inCompany(i)&&!WestMelee.inside(p)&&
                        !strike.member(BANNER,i,run),"no soldier, effort or arena slot");
                if(file[i]!=null)check(horizontal(file[i],p)<=.16001,"single step");
                file[i]=p;
                for(int j=0;j<i;j++)ranks=Math.min(ranks,horizontal(p,file[j]));
                for(int j=0;j<WestCampaign.COUNT;j++)armies=Math.min(armies,horizontal(p,
                        WestRoute.at(j,Plan.BATTLE,(int)(now-c.started()))));
                // Measure to the surveyed coach axis even through bends.
                double lo=0,hi=278;
                for(int k=0;k<16;k++){
                    double s=(lo+hi)/2;
                    if(line.at(134,s).x()>p.x)lo=s;else hi=s;
                }
                var axis=line.at(134,lo);
                var yaw=Math.toRadians(axis.yaw());
                double offset=(p.x-axis.x())*Math.cos(yaw)+(p.z-axis.z())*Math.sin(yaw);
                road=Math.min(road,-offset);
                if(p.x>11427&&p.x<11480)check(Math.abs(p.z-7992.5)<.001,"on the northern shelf");
                if(lead[i]==null&&p.x>=11460.5){
                    lead[i]=p;
                    if(i==0)first=(int)(now-start);
                    if(i==SIZE-1)tail=(int)(now-start);
                    past++;
                }
            }
        }
        check(past==SIZE&&Math.abs(first-447)<=2&&tail-first>=64,"officer and file pass "+first+"/"+tail);
        check(road>1.05&&ranks>1.2&&armies>11,"separate from road and forces "+road+"/"+ranks+"/"+armies);
        check(c.fight().ally(HERO)==0&&RoadEngagement.west(c,HERO,true)==null,"no enlistment");
        c.step(start+WestClash.LIMIT+WestCampaign.CAMP,f);
        check(age(c,start+5500)==-1,"closed");
        for(long t:new long[]{WestCampaign.FIRST,WestCampaign.FIRST+WestCampaign.PERIOD}){
            var other=new WestCampaign(WORLD);other.step(t,new SandFront());
            check(other.fight()==null&&at(0,other,t+500)==null,"no extra companies in peacetime");
        }
    }
    private static void balance()throws IOException{
        var f=new SandFront();f.step(16000,true,0);
        int wheat=0,copper=0;
        for(int trial=1;trial<=48;trial++){
            var id=new UUID(147,trial);
            var c=march(id,f);var original=march(id,f);
            original.step(18900,f);
            for(long tick=16400;tick<=18900;tick+=25){
                c.step(tick,f);
                if(tick==17700)c=reload(c);
                for(int i=0;i<SIZE;i++)at(i,c,tick);
                check(!c.scene.attended(c.batch())&&c.scene.vacant(),"no phantom local authority");
            }
            check(data(original).equals(data(c))&&c.fight().alive(1)+c.fight().alive(2)<=24,"unaltered casualties");
            if(c.fight().winner()==1)wheat++;
            if(c.fight().winner()==2)copper++;
        }
        check(wheat>0&&copper>0,"each side can win");
        System.out.println("WEST_BYPASS_OUTCOMES wheat="+wheat+" copper="+copper+" draws="+(48-wheat-copper));
    }
    private static void capacity(){
        for(int here=0;here<=SIZE;here++)for(int other=0;other<=40;other++)for(int added=0;added<=4;added++){
            int left=room(here+other,here,added);
            check(left>=0&&left+here<=SIZE&&left+added<=WestColumn.ADD_LIMIT,"entry pacing");
            int used=other+here+WestCampaign.COUNT;
            check(used+left<=Math.max(used,WestColumn.ROAD_BUDGET),"always reserve battle capacity");
        }
        check(room(3,0,0)==4&&room(7,4,0)==1&&room(8,0,0)==0,"fully occupied scene");
    }
    public static void main(String[] args)throws IOException{
        capacity();geometry();balance();
        System.out.printf(java.util.Locale.ROOT,
                "WEST_BYPASS_OK checks=%d loads=%d crossing=%d/%d road=%.3f file=%.3f armies=%.3f%n",
                checks,loads,first,tail,road,ranks,armies);
    }
}
