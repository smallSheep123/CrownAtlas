package cn.crownatlas;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;
import static java.lang.Math.*;

/** Regression for walking north without waiting for the party. Keep sampling
 * after the first lost body: a recreated fighter can reuse the same UUID. */
final class AtlasSmokeStride implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_stride_hires","regional_stride_ready",
            "regional_stride_north","regional_stride_roster");
    private static final AABB STREET=new AABB(-45,42,-165,45,130,90);
    private static final int[] GATES={14,-12,-110};
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final UUID[] identities=new UUID[GUARDS];
    private final int[] original=new int[GUARDS],ids=new int[GUARDS],lost=new int[GUARDS],
            rebuilt=new int[GUARDS],over=new int[GUARDS],streak=new int[GUARDS],longest=new int[GUARDS];
    private final Vec3[] last=new Vec3[GUARDS];
    private final double[] gap=new double[GUARDS],peak=new double[GUARDS],peakZ=new double[GUARDS];
    private double startZ,distance,largestStep;
    private Vec3 previous;
    private int gates,samples,jumps;
    private long lastTick;
    private boolean measuring,finished;
    private volatile int merchant=-1,near;
    private int phase,age,hires,held,reported=-1;
    private long token;
    private double from;
    private boolean ordered,closed;

    AtlasSmokeStride(ServerPlayer p){
        owner=p.getUUID();previous=p.position();
        var book=VoyageBook.get(p.serverLevel());
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.serverLevel().getDifficulty()==Difficulty.NORMAL&&
                p.getInventory().isEmpty()&&book.coins(owner)==6&&book.escorts.live(owner)==null,"expected fresh survival");
        Arrays.fill(ids,-1);Arrays.fill(original,-1);
    }
    @Override public List<String> frames(){return SHOTS;}
    private String summary(){
        return " original="+Arrays.toString(original)+" ids="+Arrays.toString(ids)+
                " gap="+Arrays.toString(gap)+" max="+Arrays.toString(peak)+" maxAtZ="+Arrays.toString(peakZ)+
                " over10="+Arrays.toString(over)+" longestOver10="+Arrays.toString(longest)+
                " missing="+Arrays.toString(lost)+" rebuilt="+Arrays.toString(rebuilt)+" jumps="+jumps;
    }
    private void guards(ServerPlayer p,Company c,boolean moving){
        int mask=0;
        var l=p.serverLevel();var party=VoyageBook.get(l).march.free;
        Arrays.fill(gap,-1);
        for(var f:l.getEntitiesOfClass(RoadFighter.class,STREET,g->g.isAlive()&&!g.raider())){
            int i=f.slot();
            check(i>=0&&i<GUARDS&&(mask&(1<<i))==0&&owner.equals(f.owner())&&f.freelance()&&
                    f.getHealth()==FULL&&c.hp[i]==FULL&&c.issue[i]==1&&!f.isInWall()&&
                    l.getEntity(f.getUUID())==f&&l.getEntity(f.getId())==f,"duplicate or invalid body "+i);
            mask|=1<<i;
            gap[i]=sqrt(p.distanceToSqr(f));
            if(identities[i]==null){
                identities[i]=f.getUUID();original[i]=ids[i]=f.getId();
                log("STRIDE_JOIN slot="+i+" id="+ids[i]+" uuid="+identities[i]+" gap="+gap[i]+" at="+p.position());
            }else if(ids[i]!=f.getId()){
                log("STRIDE_REBUILT slot="+i+" before="+ids[i]+" after="+f.getId()+" uuid="+f.getUUID()+
                        " player="+p.position()+" beforeFeet="+last[i]+" afterFeet="+f.position());
                ids[i]=f.getId();rebuilt[i]++;last[i]=null;
            }
            check(identities[i].equals(f.getUUID()),"guard identity changed "+i);
            if(last[i]!=null){
                var d=f.position().subtract(last[i]);
                if(d.horizontalDistance()>=.72||abs(d.y)>=1.15){
                    if(jumps++==0)log("STRIDE_JUMP slot="+i+" delta="+d+" id="+ids[i]+" player="+p.position());
                }
            }
            last[i]=f.position();
            if(moving){
                if(gap[i]>peak[i]){peak[i]=gap[i];peakZ[i]=p.getZ();}
                if(gap[i]>10){
                    over[i]++;longest[i]=max(longest[i],++streak[i]);
                }else streak[i]=0;
            }
        }
        for(int i=0;i<GUARDS;i++)if(identities[i]!=null&&(mask&(1<<i))==0){
            if(lost[i]++==0)log("STRIDE_MISSING slot="+i+" id="+ids[i]+" last="+last[i]+" at="+p.position()+summary());
            streak[i]=0;
        }
        near=party.gathered(p);
        check(near==Arrays.stream(gap).filter(d->d>=0&&d<=10).count(),"physical/roster mismatch "+near+summary());
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isSprinting()&&!p.isInWall()&&
                !p.isInWaterOrBubble()&&!p.getAbilities().mayfly&&p.getInventory().isEmpty(),"invalid pedestrian");
        long now=l.getGameTime();
        if(lastTick!=0)check(now==lastTick+1,"unsampled server ticks "+lastTick+" -> "+now);
        lastTick=now;
        var d=p.position().subtract(previous);
        check(d.horizontalDistance()<.72&&abs(d.y)<1.15,"discontinuous travel "+d);
        previous=p.position();
        if(l.getEntity(Wayfarer.stableId(l,EscortMarch.FARM)) instanceof Wayfarer a)merchant=a.getId();
        var book=VoyageBook.get(l);
        var c=book.escorts.live(owner);
        if(c==null){check(!measuring,"missing roster");return;}
        check(!book.locked()&&c.stage==Stage.HOME&&c.run==null&&c.dead==0&&c.delivered==0&&c.failed==0&&
                c.food==0&&c.hp[MULE]==0&&book.coins(owner)==6-c.count(),"unexpected job/purse");
        double z=p.getZ();
        if(!measuring&&z<=31){
            check(z>=30&&near==GUARDS,"unassembled start "+p.position()+summary());
            measuring=true;startZ=z;
        }
        boolean moving=measuring&&!finished;
        if(measuring)check(c.count()==GUARDS&&book.march.free.travelling(owner),"lost hires");
        guards(p,c,moving);
        if(!moving)return;
        check(abs(p.getX()-.5)<.6&&d.z<=.01,"off the northern street "+p.position()+" delta="+d);
        samples++;distance-=d.z;largestStep=max(largestStep,-d.z);
        if(gates<GATES.length&&z<=GATES[gates]){
            log("STRIDE_GATE z="+GATES[gates++]+" feet="+p.position()+" ticks="+samples+" near="+near+summary());
        }
        if(z<=-117.5){
            finished=true;
            log("STRIDE_FINISH feet="+p.position()+" ticks="+samples+" fromZ="+startZ+" metres="+distance+
                    " largestStep="+largestStep+" near="+near+summary());
        }
    }

    private void next(){phase++;age=0;}
    private static boolean talk(Minecraft mc,AtlasSmokeTrailWalk walk,int id){
        if(!(mc.level.getEntity(id) instanceof Wayfarer w)||!walk.face(mc,w.getX(),w.getY()+1.17,w.getZ())||
                !(mc.hitResult instanceof EntityHitResult ray)||ray.getEntity()!=w)return false;
        KeyMapping.click(mc.options.keyUse.getKey());
        return true;
    }
    private void press(EscortClient.Panel ui,Act action,int slot){
        var button=ui.button(action,slot);
        check(button!=null&&button.active&&button.visible,"unavailable "+action);
        int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
        token=ui.offer.token();
        check(x>=0&&x<ui.width&&y>=0&&y<ui.height&&ui.getChildAt(x,y).orElse(null)==button&&
                ui.mouseClicked(x,y,0),"covered order "+action);
        ui.mouseReleased(x,y,0);
        log("STRIDE_CLICK action="+action+" slot="+slot);
    }
    private void k(Minecraft mc){
        if(mc.screen==null&&age%15==1)KeyMapping.click(EscortClient.PARTY.getKey());
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null){
            check(phase!=9,"interrupted walk");return false;
        }
        var p=mc.player;
        if(phase!=9)walk.stop(mc);
        check(++age<(phase==9?880:420),"stride timeout phase="+phase+" at="+p.position()+" near="+near);
        var ui=mc.screen instanceof EscortClient.Panel menu&&menu.offer.token()!=token?menu:null;
        switch(phase){
            case 0->{if(age>20&&walk.go(mc,2.34,47.35,.35))next();}
            case 1->{if(talk(mc,walk,merchant))next();}
            case 2->{
                if(ui==null||age<6)break;
                var v=ui.offer;
                check(v.place()==Place.FARM&&v.actor()==merchant&&!v.following()&&!v.team().active()&&
                        v.team().count()==hires&&v.cash()==6-hires,"wrong farmer offer");
                if(hires<GUARDS){press(ui,Act.HIRE,hires++);age=0;}
                else{ui.onClose();next();}
            }
            case 3->{
                k(mc);
                if(ui==null||age<9)break;
                check(!ui.offer.following()&&ui.offer.place()==Place.FIELD&&ui.offer.gathered()==0&&
                        ui.offer.cash()==3&&ui.offer.team().count()==GUARDS,"wrong roster");
                if(capture.test(mc,SHOTS.get(0))){press(ui,Act.FOLLOW,0);ordered=true;next();}
            }
            case 4->{
                if(age<10)break;
                if(mc.screen!=null){
                    if(ui==null)break;
                    check(ui.offer.following(),"march refused");ui.onClose();
                }
                next();
            }
            // Join on the actual path walked after leaving Martin.
            case 5->{if(walk.go(mc,.5,42,.3))next();}
            case 6->{if(walk.go(mc,.5,34,.35)&&near==GUARDS&&p.onGround())next();}
            case 7->{
                k(mc);
                if(ui==null||age<9)break;
                check(ui.offer.following()&&ui.offer.gathered()==GUARDS&&ui.offer.cash()==3,"failed to assemble");
                if(capture.test(mc,SHOTS.get(1))){token=ui.offer.token();ui.onClose();next();}
            }
            case 8->{
                if(mc.screen==null&&age>8&&walk.face(mc,p.getX(),p.getEyeY()-3,-118)){
                    check(near==GUARDS&&abs(p.getX()-.5)<.4&&p.getZ()>33&&p.getZ()<35,"wrong line of departure");
                    from=p.getZ();
                    log("STRIDE_START feet="+p.position()+" yaw="+p.getYRot()+" gathered="+near);
                    mc.options.keyUp.setDown(true);next();
                }
            }
            case 9->{
                // Stay on W for the entire run. No camera drag, menu, screenshot,
                // waypoint helper or catch-up pause occurs between these points.
                check(mc.options.keyUp.isDown()&&!mc.options.keySprint.isDown()&&!mc.options.keyJump.isDown()&&
                        !mc.options.keyDown.isDown()&&!mc.options.keyLeft.isDown()&&!mc.options.keyRight.isDown()&&
                        !mc.options.keyShift.isDown()&&!mc.isPaused()&&mc.screen==null&&!p.isSprinting()&&
                        abs(Mth.wrapDegrees(p.getYRot()-180))<.2,"W interrupted at "+p.position());
                held++;
                if(p.getZ()<=-117.8){
                    walk.stop(mc);
                    check(from-p.getZ()>150&&held>=650&&held<=800,"not normal continuous walking "+held);
                    log("STRIDE_RELEASE held="+held+" metres="+(from-p.getZ())+" feet="+p.position());
                    next();
                }
            }
            case 10->{
                // Query K immediately at arrival, before any resting or photo.
                k(mc);
                if(ui==null)break;
                reported=ui.offer.gathered();
                check(ui.offer.following()&&ui.offer.team().count()==GUARDS&&ui.offer.cash()==3&&
                        ui.offer.place()==Place.FIELD,"unexpected endpoint K");
                log("STRIDE_K arrived="+reported+" roster="+ui.offer.team().count()+" afterTicks="+age);
                token=ui.offer.token();ui.onClose();next();
            }
            case 11->{
                if(mc.screen==null&&walk.face(mc,p.getX(),p.getEyeY()-1.14,p.getZ()+6)&&age>=18&&
                        capture.test(mc,SHOTS.get(2)))next();
            }
            case 12->{
                k(mc);
                if(ui==null||age<10)break;
                check(ui.offer.following()&&ui.offer.gathered()==GUARDS&&ui.offer.team().count()==GUARDS&&
                        ui.offer.cash()==3,"failed final K "+ui.offer.gathered());
                if(capture.test(mc,SHOTS.get(3))){ui.onClose();closed=true;next();}
            }
            case 13->{if(age>=8&&mc.screen==null)return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        var party=b.march.free;
        check(ordered&&closed&&hires==GUARDS&&b.coins(owner)==3&&b.escorts.live(owner).count()==GUARDS&&
                party.gathered(p)==GUARDS&&party.present()==GUARDS&&party.accompanied(p)&&reported==GUARDS&&
                abs(p.getX()-.5)<.6&&abs(p.getZ()+118)<1&&finished&&gates==GATES.length&&
                distance>=148&&distance<=150&&distance/samples>.19&&jumps==0&&
                Arrays.equals(ids,original)&&Arrays.stream(lost).sum()==0&&Arrays.stream(rebuilt).sum()==0,
                "north walk failed holds="+held+" metres="+distance+" immediate="+reported+summary());
        log("REGIONAL_STRIDE_OK held="+held+" samples="+samples+" metres="+distance+" speed="+distance/samples+
                " start=3/3 arrival="+reported+"/3 final="+party.gathered(p)+"/3 silver=3"+summary());
    }
}
