package cn.crownatlas;

import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_G;

/** Standalone Salt Cliff trials. Only the empty sea before the encounter is
 * skipped in a closed, authenticated QA save. All input after reload is local
 * player motion, camera direction and actual G press/release events. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeMooring {
    static final int SHOTS=5;
    private static final String[] VIEWS={"far","near","cast","haul","after"};
    private final String test;
    private final boolean fishing;
    private final int side,station;
    private final AtlasSmokeBearing bearing=new AtlasSmokeBearing();
    private boolean shoreView,gripView,extraPending;
    private int pointing,hauling;
    int shots(){return SHOTS+(fishing?2:1);}
    int range(){return fishing?750:350;}
    private UUID hull,target;
    private double previous,firstSeen,retired;
    private int ticks,seen,full,armed,safe,negative,casts,reels,credits,after;
    private long payout=-1;
    private int step=-1;
    private volatile boolean wrong,pressed,repeat;
    private volatile int rejected;
    private int frames,walk,settled,shots,postFrames,clientId=-1;
    private boolean pending,watching,sawSafe;
    private double firstClient;
    private static volatile AtlasSmokeMooring recording;
    private final long[] times=new long[16384];
    private long lastFrame,total,worst;

    static boolean matches(String s){return s.equals("mooring_skiff")||s.equals("mooring_drift");}
    AtlasSmokeMooring(String name){
        test=name;
        fishing=name.equals("mooring_skiff");
        side=fishing?1:-1;
        station=fishing?4657:1852;
    }
    void prepare(CompoundTag entry,CompoundTag player){
        var v=new ShipRecord(entry);
        check(v.onDuty()&&v.job==ShipRecord.Job.HAND&&v.run==1&&v.course.from()==6&&v.course.to()==7&&
                v.load==1&&v.delivered==0&&v.course.progress()>=130&&v.course.progress()<250,"unexpected outbound trip");
        hull=v.id;
        var f=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        var pos=player.getList("Pos",Tag.TAG_DOUBLE);
        double x=pos.getDouble(0),z=pos.getDouble(2),u=f.u(x,z),w=f.v(x,z);
        check(f.covers(x,z,0)&&abs(pos.getDouble(1)-67)<.02,"not on original deck");
        v.course=v.course.order(false,2,0,false);
        int n=0;
        while(v.course.progress()<station-(fishing?610:200)){
            v.course=v.course.tick();
            check(!v.course.anchor()&&++n<12000,"cannot reach the test leg");
            v.sailingTicks++;
        }
        f=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        pos.set(0,DoubleTag.valueOf(f.wx(u,w)));
        pos.set(2,DoubleTag.valueOf(f.wz(u,w)));
        entry.merge(v.write());
        var loaded=new ShipRecord(entry);
        // ShipRecord always anchors on read. The normal server unanchors
        // HAND once aboard and has 110 m to reach full speed before sampling.
        check(loaded.id.equals(hull)&&loaded.run==1&&loaded.load==1&&loaded.customer.equals(v.customer)&&
                loaded.course.equals(v.course.halt())&&loaded.sailingTicks==v.sailingTicks,"invalid skipped passage");
        log("MOOR_APPROACH test="+test+" offlineTicks="+n+" along="+v.course.progress()+" feet="+u+","+w);
    }

    // Server side, once per real tick. No orders, transactions or entity writes.
    int earned(){return credits;}
    void sample(ServerPlayer p,Windship ship,ShipRecord v,long money,long before){
        double along=v.course.progress(),gap=station-along;
        if(abs(gap)<=90){
            check(v.course.speed()==.5&&abs(along-previous-.5)<1e-5&&ship.aboard(p),
                    "interrupted at "+along+" previous="+previous+" speed="+v.course.speed());
            full++;
        }
        previous=along;
        ticks++;
        var level=p.serverLevel();
        var near=level.getEntitiesOfClass(MooringTarget.class,ship.getBoundingBox().inflate(100));
        check(near.size()<=1,"duplicate targets");
        var t=near.isEmpty()?null:near.get(0);
        bearing.sample(level,ship,t,fishing,gap);
        if(t!=null){
            check(t.source()==ship&&t.fishing()==fishing&&t.side()==side&&abs(gap)<80&&abs(t.getY()-64)<.01,
                    "wrong encounter at "+along);
            if(target==null){
                target=t.getUUID();firstSeen=gap;
                var point=SailingLane.between(6,7).at(station);
                var f=ShipFrame.of(point.x(),point.z(),point.yaw());
                check(abs(f.u(t.getX(),t.getZ())-side*17.5)<.01&&abs(f.v(t.getX(),t.getZ()))<.01&&
                        firstSeen>=76,"target position or spawn range "+gap);
                log("MOOR_SIGHT test="+test+" gap="+gap+" target="+target+" at="+t.position());
            }
            check(target.equals(t.getUUID())&&retired==0,"target respawned or changed");
            seen++;
            var f=ship.frame();
            double u=side*f.u(p.getX(),p.getZ());
            int current=t.step();
            if(wrong&&!pressed&&u<2.5){
                check(current==-1&&money==before,"inboard G armed or paid");
                negative++;
                rejected=negative;
            }
            if(t.armed()){
                check(pressed&&!fishing&&gap>=16&&gap<=26.5&&u>=2.5,"invalid early request "+gap);
                armed++;
            }
            if(current>=0&&!t.safe()){
                check(pressed&&u>=2.5&&abs(f.v(p.getX(),p.getZ())-.6)<1.25,"tow without gunwale input");
                check(current==step+1||step==-1&&current==1,"skipped or restarted rope "+step+" -> "+current);
                if(step<0)check(abs(gap)<17.6,"outside the cast window "+gap);
                step=current;
                if(current<12)casts++;else reels++;
            }
            if(t.safe()){
                check(fishing&&step>=34,"premature sail");
                safe++;
            }
        }else if(target!=null&&retired==0){
            check(level.getEntity(target)==null&&step>=34&&(!fishing||safe>0&&gap<=-77),
                    "lost target before completion at "+gap);
            retired=gap;
        }
        if(money!=before){
            check(money==before+1&&pressed&&repeat&&step>=34&&(fishing?safe>0:retired!=0),
                    "unexpected payment "+before+" -> "+money+" step="+step);
            if(credits==0){
                credits=1;
                payout=ticks;
                log("MOOR_PAID test="+test+" gap="+gap+" coins="+before+"->"+money+" step="+step);
            }
            after++;
        }else check(credits==0&&safe==0&&retired==0,"missing or reversed reward");
        check(gap>78||target!=null||gap>=76,"target missing");
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent e){
        var m=recording;
        if(m==null||e.phase!=TickEvent.Phase.END)return;
        long now=System.nanoTime();
        if(m.lastFrame!=0){
            long dt=now-m.lastFrame;
            m.total+=dt;m.worst=max(m.worst,dt);
            m.times[m.frames++%m.times.length]=dt;
        }
        m.lastFrame=now;
    }
    private void key(Minecraft mc,String reason,double gap,double u,double w){
        check(mc.screen==null&&MooringClient.CAST.matches(GLFW_KEY_G,0),"G binding lost");
        AtlasSmokeMap.key(mc,GLFW_KEY_G);
        log("MOOR_G test="+test+" action="+reason+" gap="+gap+" u="+u+" v="+w);
    }
    private void look(Minecraft mc,double dx,double dz,float pitch){
        float yaw=(float)toDegrees(atan2(-dx,dz));
        mc.player.setYRot(yaw);mc.player.setYHeadRot(yaw);mc.player.setXRot(pitch);
    }
    private boolean walk(Minecraft mc,ShipFrame f,double u,double w,double destination,double fore){
        if(hypot(u-destination,w-fore)<.31)return false;
        var p=mc.player;
        look(mc,f.wx(side*destination,fore)-p.getX(),f.wz(side*destination,fore)-p.getZ(),10);
        mc.options.keyUp.setDown(true);
        check(++walk<(fishing?112:65),"walk blocked at "+u+","+w);
        settled=0;
        return true;
    }
    private void photo(Minecraft mc,BiPredicate<Minecraft,String> shot,double gap,float tow){
        if(!pending)log("MOOR_VIEW test="+test+" view="+VIEWS[shots]+" gap="+gap+" tow="+tow);
        pending=!shot.test(mc,test+"_"+VIEWS[shots]);
        if(!pending)shots++;
    }

    boolean client(Minecraft mc,UUID id,double along,BiPredicate<Minecraft,String> shot){
        var p=mc.player;
        Windship ship=null;
        Wayfarer eye=null,mate=null;
        MooringTarget t=null;
        for(var e:mc.level.entitiesForRendering()){
            if(e instanceof Windship s&&id.equals(s.getUUID()))ship=s;
            if(e instanceof Wayfarer w){
                if(w.getUUID().equals(bearing.eye))eye=w;
                if(w.getUUID().equals(bearing.mate))mate=w;
            }
            if(e instanceof MooringTarget a){
                check(t==null,"duplicate client targets");
                t=a;
            }
        }
        check(ship!=null&&ship.aboard(p),"missing live deck");
        var f=ship.frame();
        double gap=station-along,u=side*f.u(p.getX(),p.getZ()),w=f.v(p.getX(),p.getZ());
        if(!watching&&gap<91){recording=this;watching=true;}
        float tow=t==null?-1:t.tow(1);
        if(pending)photo(mc,shot,gap,tow);
        if(t!=null&&t.source()==ship){
            check(t.fishing()==fishing&&t.side()==side,"wrong visible target");
            if(clientId<0){clientId=t.getId();firstClient=gap;}
            check(clientId==t.getId(),"replaced client target");
            sawSafe|=t.safe();
        }
        if(fishing&&!shoreView){
            check(gap>310,"no lookout pointing towards the wreck");
            if(walk(mc,f,u,w,.65,3.55)||eye==null)return false;
            var rock=SeaOutlook.byId(17);
            double ax=eye.getX()-p.getX(),az=eye.getZ()-p.getZ();
            double dx=rock.x()+.5-p.getX(),dz=rock.z()+.5-p.getZ();
            double scale=hypot(ax,az)/max(1,hypot(dx,dz));
            look(mc,ax+scale*dx,az+scale*dz,6);
            if(eye.activity()==Wayfarer.Activity.WORK&&eye.getMainHandItem().is(Items.SPYGLASS))pointing++;
            else pointing=0;
            if(extraPending||pointing>=7){
                extraPending=!shot.test(mc,test+"_point");
                shoreView=!extraPending;
            }
            return false;
        }
        if(!gripView&&!pending&&shots==3&&mate!=null&&(extraPending||tow>=.94f&&tow<1.52f)&&
                (extraPending||mate.activity()==Wayfarer.Activity.WORK&&mate.getMainHandItem().is(Items.LEAD))){
            look(mc,mate.getX()-p.getX(),mate.getZ()-p.getZ(),13);
            if(++hauling>=3){
                extraPending=!shot.test(mc,test+"_mate");
                gripView=!extraPending;
            }
            return false;
        }
        // Walk across the real beam before the approach. On the fishing leg
        // stay inboard for the negative test and only then approach the rail.
        if(!pressed){
            double destination=fishing&&rejected<10?1.70:3.08;
            if(walk(mc,f,u,w,destination,.6))return false;
        }
        if(t!=null&&t.source()==ship){
            double dx=t.getX()-p.getX(),dz=t.getZ()-p.getZ();
            look(mc,dx,dz,(float)toDegrees(atan2(p.getEyeY()-66,hypot(dx,dz))));
            settled++;
            if(settled>3&&!pressed){
                if(fishing&&!wrong&&gap<=14.5){
                    check(u<2.3&&gap>10,"negative test missed");
                    wrong=true;
                    key(mc,"inboard",gap,u,w);
                }else if((fishing?rejected>=10:gap<=22.5)&&u>=2.5){
                    check(fishing?abs(gap)<=16:gap>18,"missed G window "+gap);
                    pressed=true;
                    key(mc,fishing?"cast":"early",gap,u,w);
                }
            }
            if(pressed&&!repeat&&tow>=.45&&tow<1.3){
                repeat=true;
                key(mc,"repeat",gap,u,w);
            }
            if(!pending){
                boolean take=switch(shots){
                    case 0 -> settled>=4&&gap<=57&&gap>=38;
                    case 1 -> gap<=24&&gap>=16;
                    case 2 -> tow>=.50&&tow<1;
                    case 3 -> tow>=1.52&&tow<1.95;
                    case 4 -> fishing&&t.safe()&&++postFrames>=6;
                    default -> false;
                };
                if(take)photo(mc,shot,gap,tow);
            }
        }else if(!fishing&&clientId>=0&&t==null&&shots==4&&!pending&&++postFrames>=6){
            photo(mc,shot,gap,tow);
        }
        check(gap>-45||shots==SHOTS,"missed view "+shots+" gap="+gap+" pressed="+pressed+" repeat="+repeat);
        if(gap>=-91)return false;
        recording=null;
        check(t==null&&clientId>=0&&mc.level.getEntity(clientId)==null&&firstClient>=50&&sawSafe==fishing&&
                frames>0&&walk>0&&shots==SHOTS&&pressed&&repeat&&wrong==fishing,"partial client trial");
        return true;
    }

    void verify(ServerPlayer p,long before){
        check(gripView&&(!fishing||shoreView)&&!extraPending,"missing crew view");
        bearing.verify(fishing);
        var level=p.serverLevel();
        check(level.getEntity(hull) instanceof Windship ship&&ship.aboard(p)&&
                target!=null&&level.getEntity(target)==null&&retired!=0&&full>=359&&seen>100&&
                casts>=11&&reels>=23&&after>80&&ticks-payout>=80&&credits==1&&
                (fishing?negative>=10&&armed==0&&safe>50:negative==0&&armed>=2&&safe==0)&&
                VoyageBook.get(level).coins(p.getUUID())==before+1,"incomplete encounter "+test);
        int n=min(times.length,frames);
        Arrays.sort(times,0,n);
        log(String.format(Locale.ROOT,
                "MOOR_END test=%s fullTicks=%d sight=%.2f clientSight=%.2f removed=%.2f active=%d walk=%d denied=%d armed=%d cast=%d reel=%d safe=%d paid=%d balance=%d after=%d frames=%d sampled=%d fps=%.1f p50ms=%.2f p95ms=%.2f maxms=%.2f includesScreenshots=true",
                test,full,firstSeen,firstClient,retired,seen,walk,negative,armed,casts,reels,safe,credits,before+credits,after,
                frames,n,frames*1e9/total,times[(n-1)/2]/1e6,times[(int)((n-1)*.95)]/1e6,worst/1e6));
    }
}
