package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.msg;

/** The first bow in each marching file can warn a passer-by. This never
 * meets the captain, signs an allegiance, adds a soldier or grants sight. */
final class WestScout {
    static final int PERIOD=4;
    private static final String KEY="crownatlas:west_scout";
    private UUID order;
    private int actor;
    private long start,last;
    private double body,feet,prevBody,prevFeet;

    static int seconds(long open,long now){
        return now<0||open<=now||open-now>WestClash.MUSTER?0:(int)((open-now+19)/20);
    }
    static boolean marching(WestCampaign c,long now){
        return !c.locked()&&c.plan()==WestRoute.Plan.BATTLE&&c.phase()==WestCampaign.Phase.MARCH&&
                c.batch()!=null&&c.fight()!=null&&c.fight().ended()==0&&seconds(c.fight().opened(),now)>0;
    }
    static boolean neutral(WestCampaign c,SandFront front,UUID who,long now){
        return marching(c,now)&&c.fight().pledgedSide(who)==0&&!front.locked()&&
                (!WestTransfer.paired(front,c)||front.pledgedSide(who)==0);
    }
    // Keep just the last delivery receipt. Revisiting the bend, reloading
    // or replacing a locally displayed body cannot repeat the same shout.
    static boolean heard(CompoundTag root,UUID batch){
        var data=root.getCompound(Player.PERSISTED_NBT_TAG);
        return data.hasUUID(KEY)&&batch.equals(data.getUUID(KEY));
    }
    static boolean remember(CompoundTag root,UUID batch){
        if(root.contains(Player.PERSISTED_NBT_TAG)&&!root.contains(Player.PERSISTED_NBT_TAG,Tag.TAG_COMPOUND))return false;
        var data=root.getCompound(Player.PERSISTED_NBT_TAG);
        if(data.contains(KEY)&&(!data.hasUUID(KEY)||heard(root,batch)))return false;
        data.putUUID(KEY,batch);
        root.put(Player.PERSISTED_NBT_TAG,data);
        return true;
    }
    // Positive progress for both participants in the scout's direction.
    // A spectator standing still, passing head-on or glancing across the
    // road is not following. A gap or a changed body starts a fresh sample.
    boolean following(UUID batch,int id,long tick,double scout,double player){
        if(!batch.equals(order)||actor!=id||tick-last!=PERIOD||scout<prevBody-.1||player<prevFeet-.3||
                scout-prevBody>1.4||player-prevFeet>3.2){
            order=batch;actor=id;start=tick;body=scout;feet=player;
        }
        last=tick;prevBody=scout;prevFeet=player;
        return tick-start>=20&&scout-body>=1.5&&player-feet>=1.5;
    }
    private static boolean eligible(ServerPlayer p,WestCampaign c,long now){
        return p.isAlive()&&!p.isSleeping()&&!p.isSpectator()&&!p.isCreative()&&p.containerMenu==p.inventoryMenu&&
                neutral(c,SandFront.get(p.serverLevel()),p.getUUID(),now);
    }
    private static boolean scout(RoadFighter f){
        return f!=null&&(f.sandIndex()==2||f.sandIndex()==4)&&f.getMainHandItem().is(Items.BOW);
    }
    private static void warn(ServerPlayer p,WestCampaign c,RoadFighter f,long now){
        if(remember(p.getPersistentData(),c.batch()))
            p.sendSystemMessage(msg("scout.warn",SandColors.name(SandFront.side(f.sandIndex())),
                    seconds(c.fight().opened(),now)));
    }
    boolean ask(ServerPlayer p,WestCampaign c,RoadFighter f,long now){
        if(!scout(f)||!eligible(p,c,now))return false;
        if(heard(p.getPersistentData(),c.batch())){
            if(!WestArrows.quiver(p,c,f))p.sendSystemMessage(msg("hub"));
        }
        else warn(p,c,f,now);
        return true;
    }
    void watch(ServerPlayer p,WestCampaign c,long now){
        if(p.getX()<11336||p.getX()>11586||Math.abs(p.getZ()-7999)>14||p.isUsingItem()||
                !eligible(p,c,now)||heard(p.getPersistentData(),c.batch()))return;
        for(int i=2;i<=4;i+=2){
            var f=c.scene.fighter(i);
            if(!scout(f)||p.distanceToSqr(f)>8*8)continue;
            int sign=i==2?1:-1;
            if((f.getX()-p.getX())*sign<.4||p.getLookAngle().x*sign<.5||
                    !visible(p,c,f,8,.5))continue;
            if(following(c.batch(),f.getId(),now,sign*f.getX(),sign*p.getX()))warn(p,c,f,now);
            return;
        }
    }

    /** Only the directed, short-lived report is produced. No city history,
     * discovered terrain, stored enemy count or private pin is edited. */
    record Sight(WestCampaign column,RoadFighter body,int range,int seconds){
        SandLens.Face face(){return new SandLens.Face(body.getUUID(),body.getId());}
        Component reading(ServerPlayer p,Vec3 eye){
            int side=SandFront.side(body.sandIndex());
            return msg("scout.sight",SandColors.name(side),estimate(p,column,side,range,body),
                    Math.round(eye.distanceTo(body.getBoundingBox().getCenter())),seconds);
        }
    }
    static Sight sight(ServerPlayer p,Vec3 eye,int reach,long now){
        if(!WestColumn.near(p.getX(),p.getZ())||reach<8||reach>64)return null;
        var c=WestCampaign.get(p.serverLevel());
        if(!marching(c,now))return null;
        int range=SandLens.range(p,reach);
        var body=SandLens.identify(p,eye,range,c.scene::fighter);
        if(body==null||!c.scene.belongs(body)||body.isInvisible())return null;
        return new Sight(c,body,range,seconds(c.fight().opened(),now));
    }
    static Component report(ServerPlayer p,WestCampaign c,int side,long now){
        int view=Math.max(0,p.serverLevel().getServer().getPlayerList().getViewDistance()-1)*16;
        int reach=SandLens.range(p,Math.min(view,SurveyWalk.actorRadius(p)));
        int count=estimate(p,c,3-side,reach,null),left=seconds(c.fight().opened(),now);
        return count==0?msg("scout.uncertain",SandColors.name(side),left):
                msg("scout.opposite",SandColors.name(3-side),count,left);
    }
    // Count only bodies that pass their own sight tests. In the glass, a
    // narrow three-degree cone, never the full field of an unaided glance.
    private static int estimate(ServerPlayer p,WestCampaign c,int side,int reach,RoadFighter aimed){
        int seen=0;
        for(int i=0;i<WestCampaign.COUNT;i++){
            if(SandFront.side(i)!=side)continue;
            var f=c.scene.fighter(i);
            if(f!=null&&(aimed==f||visible(p,c,f,reach,aimed==null?.87:.99863)))seen++;
        }
        return BattleSight.estimate(seen);
    }
    private static boolean visible(ServerPlayer p,WestCampaign c,RoadFighter f,int reach,double dot){
        var l=p.serverLevel();
        if(reach<=0||!c.scene.belongs(f)||!RoadCompany.present(f,p.getUUID(),p)||f.isInvisible()||
                f.isInvisibleTo(p)||l.getEntity(f.getUUID())!=f)return false;
        var eye=p.getEyePosition();var at=f.getBoundingBox().getCenter();
        return eye.distanceToSqr(at)<=reach*reach&&p.getLookAngle().dot(at.subtract(eye).normalize())>=dot&&
                SurveyWalk.surveyed(p,f.position(),reach)&&SandLens.clear(p,eye,at)&&p.hasLineOfSight(f)&&
                l.getEntities(p,new AABB(eye,at).inflate(.02),e->e!=f&&e.isAlive()&&e.isPickable()&&
                        !e.isSpectator()&&!e.isInvisibleTo(p)&&e.getBoundingBox().clip(eye,at).isPresent()).isEmpty();
    }
}
