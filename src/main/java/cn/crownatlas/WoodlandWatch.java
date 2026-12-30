package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A single private-world sentry independent of the grain escort. Record
 * first posting and real wounds. Losing a loaded chunk, turning away or
 * an obstructed spawn can never produce a clearance. */
final class WoodlandWatch {
    private static final Vec3 POST=new Vec3(119.5,93,-597.5);
    private static final BlockPos BENCH=new BlockPos(72,101,-571);
    static final String KEY="crownatlas:grey_watch";
    private static final int SLOT=3;
    private static final float FULL=RoadFighter.HEALTH;
    // Accessed on the level thread only. Values hold no world, player or entity.
    private static final WeakHashMap<ServerLevel,WoodlandWatch> active=new WeakHashMap<>();
    private final UUID owner,run,body;
    private Vec3 home;
    private long alarm,retry,grace;
    private boolean returning;

    private static UUID run(UUID owner){
        return UUID.nameUUIDFromBytes(("crownatlas/grey_sentry/"+owner).getBytes(StandardCharsets.UTF_8));
    }
    static UUID id(ServerLevel l,ServerPlayer p){return RoadFighter.id(l,run(p.getUUID()),SLOT);}
    private WoodlandWatch(ServerLevel l,ServerPlayer p){
        owner=p.getUUID();run=run(owner);body=RoadFighter.id(l,run,SLOT);
        // Capture the login decision before waiting for the shelter chunk.
        returning=rejoin(p.getPersistentData(),owner,p.tickCount,p.distanceToSqr(POST));
    }
    static boolean shelter(ServerLevel l){
        return l.getChunkSource().hasChunk(BENCH.getX()>>4,BENCH.getZ()>>4)&&
                l.getBlockState(BENCH).is(Blocks.CRAFTING_TABLE)&&
                l.getBlockState(BENCH.below()).is(Blocks.SPRUCE_PLANKS);
    }
    // An absent record means an untouched post. Invalid or foreign records
    // disable the encounter without granting the hunter's proof.
    static float health(CompoundTag root,UUID owner){
        String key=Player.PERSISTED_NBT_TAG;
        if(owner==null||root.contains(key)&&!root.contains(key,Tag.TAG_COMPOUND))return Float.NaN;
        var saved=root.getCompound(key);
        if(!saved.contains(KEY))return FULL;
        var data=saved.getCompound(KEY);
        if(data.size()!=3||!data.contains("v",Tag.TAG_INT)||data.getInt("v")!=1||
                !data.hasUUID("owner")||!owner.equals(data.getUUID("owner"))||
                !data.contains("hp",Tag.TAG_FLOAT))return Float.NaN;
        float hp=data.getFloat("hp");
        return hp>=0&&hp<=FULL?hp:Float.NaN;
    }
    // Call only after a body has actually joined the level. A fresh record
    // uses the existing format, including when its health is still full.
    static boolean posted(CompoundTag root,UUID owner){
        if(!(health(root,owner)>0))return false;
        var saved=root.getCompound(Player.PERSISTED_NBT_TAG);
        if(saved.contains(KEY))return true;
        var data=new CompoundTag();
        data.putInt("v",1);data.putUUID("owner",owner);data.putFloat("hp",FULL);
        saved.put(KEY,data);root.put(Player.PERSISTED_NBT_TAG,saved);
        return true;
    }
    static boolean wound(CompoundTag root,UUID owner,float hp){
        var saved=root.getCompound(Player.PERSISTED_NBT_TAG);
        if(!saved.contains(KEY)||!(hp>=0&&hp<health(root,owner)))return false;
        saved.getCompound(KEY).putFloat("hp",hp);
        return hp==0;
    }
    static boolean cleared(ServerPlayer p){return health(p.getPersistentData(),p.getUUID())==0;}

    static boolean inRange(double d2,boolean active){
        return d2>=0&&d2<=(active?96*96:76*76);
    }
    static boolean rejoin(CompoundTag root,UUID owner,int age,double post2){
        return age>=0&&age<=50&&post2>=0&&post2<=24*24&&
                root.getCompound(Player.PERSISTED_NBT_TAG).contains(KEY)&&health(root,owner)>0;
    }
    static boolean admit(boolean returning,double gap2,boolean visible){
        return Double.isFinite(gap2)&&gap2>=(returning?2.5*2.5:16*16)&&(returning||!visible);
    }
    static Vec3 candidate(int i){
        if(i==0)return POST;
        double a=i*Math.PI/4,r=i<=8?1:3;
        return POST.add(Math.rint(r*Math.cos(a)),0,Math.rint(r*Math.sin(a)));
    }
    static boolean engage(double post2,double guard2,long now,long grace,long alarm){
        // During grace only a confirmed hit can have raised the alarm.
        if(now<grace&&now>=alarm)return false;
        return post2>=0&&post2<=(now<alarm?16*16:10*10)&&guard2>=0&&
                guard2<=RoadMelee.PURSUIT*RoadMelee.PURSUIT;
    }
    private RoadFighter current(ServerLevel l){
        return l.getEntity(body) instanceof RoadFighter f&&f.slot()==SLOT&&run.equals(f.run())&&
                owner.equals(f.owner())?f:null;
    }
    // Called synchronously from RoadFighter.hurt only after an authenticated
    // player or a currently engaged guard has actually inflicted damage.
    void report(RoadFighter f){
        if(!(f.level() instanceof ServerLevel l)||active.get(l)!=this||current(l)!=f||!RoadCamp.single(l)||
                !(l.getEntity(owner) instanceof ServerPlayer p)||p.hasDisconnected()||p.isRemoved())return;
        alarm=l.getGameTime()+80;
        if(wound(p.getPersistentData(),owner,f.getHealth()))
            p.displayClientMessage(Waystation.msg("hunt.clear"),false);
    }
    private void retire(ServerLevel l){
        var f=current(l);
        if(f!=null&&!f.isRemoved()&&f.isAlive()){f.atWoodland(null);f.discard();}
        active.remove(l);
    }
    static void tick(ServerLevel l,ServerPlayer p){
        var watch=active.get(l);
        if(watch!=null&&(p==null||!watch.owner.equals(p.getUUID()))){watch.retire(l);watch=null;}
        if(p==null)return;
        if(!inRange(p.distanceToSqr(POST),watch!=null&&watch.home!=null)||!p.isAlive()||p.isRemoved()||
                p.isSpectator()||p.hasDisconnected()||p.level()!=l||!RoadCamp.single(l)||
                !(l.getChunkSource().getGenerator() instanceof MapGenerator)){
            if(watch!=null)watch.retire(l);
            return;
        }
        if(watch==null){
            if(!(health(p.getPersistentData(),p.getUUID())>0))return;
            active.put(l,watch=new WoodlandWatch(l,p));
        }
        watch.order(l,p);
    }
    private void order(ServerLevel l,ServerPlayer p){
        long now=l.getGameTime();
        var f=current(l);
        if(f==null){
            if(p.distanceToSqr(POST)>24*24)returning=false;
            if(now<retry)return;
            retry=now+10;
            float hp=health(p.getPersistentData(),owner);
            if(!(hp>0)){retire(l);return;}
            if(!shelter(l))return;
            f=spawn(l,p,hp);
            if(f==null)return;
            if(!posted(p.getPersistentData(),owner)){retire(l);return;}
            grace=returning?now+40:0;
            returning=false;
        }
        if(!f.isAlive()||f.isRemoved())return;
        if(!l.isPositionEntityTicking(f.blockPosition()))return;
        boolean contact=!p.isCreative()&&engage(p.distanceToSqr(POST),p.distanceToSqr(f),now,grace,alarm)&&
                RoadFooting.loaded(l,f.position(),p.position(),1)&&f.hasLineOfSight(p);
        if(contact)alarm=now+80;
        var target=VoyageBook.get(l).march.free.target(p,f,contact);
        f.order(p,home,target,false);
    }
    private RoadFighter spawn(ServerLevel l,ServerPlayer p,float hp){
        // Only a known survivor may take the outer ring if the player
        // occupies his post on login. Never let a vertical gap alone count
        // as safe spacing. The ordinary entity collision checks still apply.
        for(int i=0;i<(returning?17:9);i++){
            var choice=candidate(i);
            if(!l.isPositionEntityTicking(BlockPos.containing(choice)))continue;
            var at=StreetLifeGround.footing(l,choice.x,choice.y,choice.z);
            if(at==null)continue;
            double gap2=at.subtract(p.position()).horizontalDistanceSqr();
            if(!admit(returning,gap2,!returning&&StreetLifeGround.visible(l,at)))continue;
            var f=RoadFighter.spawn(l,run,owner,SLOT,true,at,60,hp);
            if(f!=null){
                home=at;f.atWoodland(this);
                f.setCustomName(Waystation.msg("hunt.guard"));
                return f;
            }
        }
        return null;
    }
}
