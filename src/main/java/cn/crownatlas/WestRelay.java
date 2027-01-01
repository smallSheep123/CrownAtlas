package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestRoute.Plan;
import static cn.crownatlas.WestCampaign.Phase;

/** The passenger can pass on one personal observation at Sandford West.
 * It does not become a live locator, map reveal or second order ledger. */
final class WestRelay {
    static final int LIFE=2400,PERIOD=4;
    private static final String KEY="crownatlas:west_relay";
    private static final double STAND_X=11601.5;
    private UUID witness,batch;
    private int body;
    private long first,last;
    private double startX,previousX;

    record Note(UUID owner,UUID batch,boolean river,long seen,int west,boolean filed){
        Component realm(){return Waystation.msg((river?RealmAtlas.RIVER:RealmAtlas.WHEAT).key);}
        CompoundTag tag(){
            var tag=new CompoundTag();
            tag.putInt("version",1);tag.putUUID("owner",owner);tag.putUUID("batch",batch);
            tag.putBoolean("river",river);tag.putLong("seen",seen);tag.putInt("west",west);
            tag.putBoolean("filed",filed);
            return tag;
        }
        boolean save(CompoundTag root){
            if(root.contains(Player.PERSISTED_NBT_TAG)&&!root.contains(Player.PERSISTED_NBT_TAG,Tag.TAG_COMPOUND))
                return false;
            var data=root.getCompound(Player.PERSISTED_NBT_TAG);
            data.put(KEY,tag());
            root.put(Player.PERSISTED_NBT_TAG,data);
            return true;
        }
    }

    // The deterministic batch ID includes the world ID and departure time.
    // Never infer a sighting from elapsed time or from a distant company.
    static Note note(CompoundTag root,UUID who,WestCampaign c,long now){
        if(c.locked()||c.batch()==null||c.phase()==Phase.IDLE||c.plan()==Plan.PASS)return null;
        var tag=root.getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY);
        long seen=tag.getLong("seen");
        int west=tag.getInt("west");
        if(seen<c.started()||now<seen||now-seen>=LIFE||west<120||west>176)return null;
        var n=new Note(who,c.batch(),c.plan()==Plan.BATTLE,seen,west,tag.getBoolean("filed"));
        return n.tag().equals(tag)?n:null;
    }

    static boolean shelf(Vec3 p){
        return p.x>=11426.5&&p.x<=11480.5&&Math.abs(p.z-7992.5)<1.25&&p.y>=71&&p.y<=85;
    }
    static boolean facing(Vec3 eye,Vec3 look,Vec3 at,boolean glass){
        var ray=at.subtract(eye);
        return ray.lengthSqr()>0&&look.dot(ray.normalize())>=(glass?.9986:.94);
    }

    // Four consecutive samples of one visible entity. Entity rematerialisation,
    // an interrupted sight line or losing the eastbound motion starts over.
    boolean crossing(UUID who,UUID order,int id,long now,Vec3 feet){
        if(!shelf(feet)){witness=null;return false;}
        if(!who.equals(witness)||!order.equals(batch)||body!=id||now-last!=PERIOD||
                feet.x<previousX||feet.x-previousX>1.2){
            witness=who;batch=order;body=id;first=now;startX=feet.x;
        }
        last=now;previousX=feet.x;
        return now-first>=3*PERIOD&&feet.x-startX>=1;
    }

    private static boolean visible(ServerPlayer p,RoadFighter f,boolean river){
        if(f==null||!RoadCompany.present(f,f.owner(),p)||f.isInvisible()||f.isInvisibleTo(p)||!shelf(f.position()))return false;
        // The Riveroath column has no flag. Identify the actual officer
        // whose directions were requested. Wheatfield uses the cloth hoist.
        if(river){
            if(f.sandIndex()!=0||f.gateSide()!=WestBypass.BANNER)return false;
        }else if(f.sandIndex()!=1||f.slot()!=1||f.gateSide()!=3||f.getCustomName()==null||
                !(f.getCustomName().getContents() instanceof TranslatableContents t)||
                !t.getKey().equals("journey.crownatlas.west.banner"))return false;
        var l=p.serverLevel();var eye=p.getEyePosition();
        var at=river?f.getEyePosition():f.position().add(-.55,3.25,0);
        int range=Math.min(28,SurveyWalk.actorRadius(p));
        range=Math.min(range,(l.getServer().getPlayerList().getViewDistance()-1)*16);
        range=Math.min(range,l.getServer().getScaledTrackingDistance(RoadCompany.FIGHTER.get().clientTrackingRange()*16));
        return range>0&&eye.distanceToSqr(at)<=range*range&&f==l.getEntity(f.getUUID())&&
                facing(eye,p.getLookAngle(),at,p.isScoping())&&SurveyWalk.surveyed(p,f.position(),range)&&
                ChartSight.loaded((x,z)->l.getChunkSource().getChunkNow(x,z)!=null,eye.x,eye.z,at.x,at.z)&&
                p.hasLineOfSight(f)&&l.clip(new ClipContext(eye,at,ClipContext.Block.OUTLINE,ClipContext.Fluid.ANY,p))
                .getType()==HitResult.Type.MISS;
    }

    void observe(ServerPlayer p,WestCampaign c,long now){
        if(p.getX()<11398||p.getX()>11509||Math.abs(p.getZ()-7992.5)>29||p.isSleeping()||p.isPassenger()||
                c.phase()==Phase.IDLE||c.plan()==Plan.PASS)return;
        boolean river=c.plan()==Plan.BATTLE;
        var who=p.getUUID();
        if(river?!c.scene.bypass.asked(who):c.phase()!=Phase.MARCH)return;
        var f=river?c.scene.bypass.fighter(0):c.scene.fighter(1);
        if(f==null||!shelf(f.position())||note(p.getPersistentData(),who,c,now)!=null||!visible(p,f,river))return;
        if(!crossing(who,c.batch(),f.getId(),now,f.position()))return;
        var n=new Note(who,c.batch(),river,now,(int)Math.round(STAND_X-f.getX()),false);
        if(n.save(p.getPersistentData()))p.sendSystemMessage(WestCampaign.msg("relay.saw",n.realm()));
    }

    static Note ask(CompoundTag root,UUID who,WestCampaign c,int from,int to,long now){
        if(from!=134||to!=123)return null;
        var n=note(root,who,c,now);
        if(n==null||n.filed)return n;
        return new Note(who,n.batch,n.river,n.seen,n.west,true).save(root)?n:null;
    }
    // Called only after the original coach's distance, identity, sight and
    // conversation token checks. A reread never renews the observation.
    static void desk(ServerPlayer p,int from,int to){
        if(from!=134||to!=123||!RoadCamp.single(p.serverLevel()))return;
        long now=p.level().getGameTime();
        var n=ask(p.getPersistentData(),p.getUUID(),WestCampaign.get(p.serverLevel()),from,to,now);
        if(n!=null)p.sendSystemMessage(n.filed?WestCampaign.msg("relay.read",(now-n.seen)/20,n.west,n.realm()):
                WestCampaign.msg("relay.filed"));
    }
}
