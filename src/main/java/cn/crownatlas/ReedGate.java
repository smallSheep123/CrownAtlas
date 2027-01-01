package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** One server-side witness for now. The witness owns no combatant, no escort
 * contract and no legal claim on the gate just by passing through its arch. */
final class ReedGate {
    private static final int[] SLOTS={0,1,3,5};
    // Wayside.toll faces north on the south spur. Keep the central road and
    // both payment posts clear. The rendering of the two flags is independent
    // of whoever owns the checkpoint this season.
    private static final class Yard {
        static final BlockPos CENTRE=new BlockPos(1109,Atlas.at(1109,80).y()+1,80);
        static final Vec3 ARCH=Vec3.atBottomCenterOf(CENTRE.north(5));
    }
    static BlockPos center(){return Yard.CENTRE;}
    static BlockPos post(int side){
        if(side!=1&&side!=2)throw new IllegalArgumentException("banner");
        return center().offset(side==1?-3:3,1,-4);
    }
    static boolean inside(Vec3 at){
        var arch=Yard.ARCH;
        return RoadFooting.finite(at)&&Math.abs(at.y-arch.y)<=5&&at.distanceToSqr(arch)<=20*20;
    }
    static boolean occupies(Vec3 at){
        var arch=Yard.ARCH;
        return RoadFooting.finite(at)&&Math.abs(at.x-arch.x)<2.45&&
                Math.abs(at.z-arch.z)<2.4&&Math.abs(at.y-arch.y)<1.1;
    }
    static Vec3 muster(int slot,int owner){
        if(ReedFront.side(slot)==0||owner!=1&&owner!=2)throw new IllegalArgumentException("gate post");
        boolean inside=ReedFront.side(slot)==owner;
        return Yard.ARCH.add(slot==0||slot==3?-1.45:1.45,0,inside?5:-5);
    }
    static boolean intact(ServerLevel level){
        // Do not dispatch troops to a missing or rebuilt bridgehead, nor
        // request a chunk just to find out whether a player can see it.
        return level.isPositionEntityTicking(center())&&level.isPositionEntityTicking(post(1))&&
                level.isPositionEntityTicking(post(2))&&level.isPositionEntityTicking(center().north(5))&&
                level.getBlockState(center().offset(0,6,-5)).is(Blocks.GOLD_BLOCK)&&
                !level.getBlockState(post(1)).isAir()&&!level.getBlockState(post(2)).isAir();
    }
    static boolean active(ServerLevel level){
        return ReedFront.get(level).scene.ready;
    }

    private final ReedFront front;
    private final RoadFighter[] guards=new RoadFighter[6];
    private UUID batch,witness;
    private boolean ready;
    private long retry;
    ReedGate(ReedFront front){this.front=front;}

    static void tick(ServerLevel level){
        if(level.dimension()!=Level.OVERWORLD)return;
        var front=ReedFront.get(level);
        if(front.locked())return;
        ServerPlayer player=RoadCamp.single(level)?level.players().get(0):null;
        front.scene.advance(level,player,level.getGameTime());
    }

    private boolean belongs(RoadFighter f){
        return f!=null&&batch!=null&&batch.equals(f.run())&&batch.equals(front.batch())
                &&ReedFront.side(f.slot())!=0&&guards[f.slot()]==f&&witness.equals(f.owner());
    }
    boolean hostile(RoadFighter f,Entity target){
        if(!ready||!belongs(f))return false;
        if(target instanceof ServerPlayer p)return witness.equals(p.getUUID())&&!p.isCreative()&&!p.isSpectator()
                &&inside(p.position())&&front.opposing(batch,f.slot(),witness);
        return target instanceof RoadFighter other&&belongs(other)&&front.opposing(batch,f.slot(),other.slot());
    }
    float incoming(RoadFighter f,float amount){
        return belongs(f)?front.incoming(f.slot(),amount):amount;
    }
    void hit(RoadFighter f,ServerPlayer player,float before){
        if(ready&&belongs(f)&&witness.equals(player.getUUID()))
            front.witness(witness,batch,f.slot(),before,f.getHealth());
    }
    /** Called synchronously by RoadFighter.hurt, before any unload or a
     * second hit this tick. Missing bodies and abandoned chunks do not die. */
    void report(RoadFighter f){
        if(!belongs(f))return;
        front.wound(batch,f.slot(),f.getHealth());
        front.remember(batch,f.slot(),f.position(),f.effort());
    }

    private void release(){
        ready=false;
        for(int slot:SLOTS){
            var f=guards[slot];
            if(f!=null){
                if(!f.isRemoved()){report(f);f.discard();}
                guards[slot]=null;
            }
        }
        batch=witness=null;
    }

    private boolean assembled(ServerLevel level,ServerPlayer p){
        if(batch==null||!batch.equals(front.batch())||!witness.equals(p.getUUID()))return false;
        for(int slot:SLOTS){
            var f=guards[slot];
            if(front.hp(slot)==0)continue;
            if(f==null||!RoadCompany.present(f,witness,p)||level.getEntity(f.getUUID())!=f||
                    !level.isPositionEntityTicking(f.blockPosition()))return false;
        }
        return true;
    }
    private Vec3 findFooting(ServerPlayer p,int slot,Vec3[] assigned){
        var level=p.serverLevel();
        var home=muster(slot,front.owner());
        boolean defending=ReedFront.side(slot)==front.owner();
        var saved=front.last(slot);
        var body=RoadCompany.FIGHTER.get().getDimensions();
        candidate:for(int n=saved==null?0:-1;n<3;n++){
            var spot=n<0?saved:home.add(0,0,(defending?1:-1)*n);
            if(!level.isPositionEntityTicking(BlockPos.containing(spot)))continue;
            var at=StreetLifeGround.footing(level,spot.x,spot.y,spot.z);
            if(at==null||Math.abs(at.y-spot.y)>.601||p.distanceToSqr(at)<1||
                    n>=0&&p.tickCount>60&&p.distanceToSqr(at)<24*24&&StreetLifeGround.visible(level,at))continue;
            // A fresh approach can be occupied by passing travellers. Keep
            // checking back along this same file before staging any actors.
            var space=body.makeBoundingBox(at);
            var shoulder=space.deflate(.095,0,.095); // same saved-formation tolerance as RoadCompany.add
            for(var feet:assigned)if(feet!=null&&shoulder.intersects(body.makeBoundingBox(feet)))continue candidate;
            if(level.getEntitiesOfClass(LivingEntity.class,space,e->e.isAlive()&&!e.isSpectator()).isEmpty())return at;
        }
        return null;
    }
    private void admit(ServerPlayer p,long now){
        if(now<retry)return;
        // Decide all four feet before the first spawn packet. An observer
        // blocking the last file must not see three soldiers blink in/out.
        var feet=new Vec3[guards.length];
        for(int slot:SLOTS)if(front.hp(slot)>0){
            feet[slot]=findFooting(p,slot,feet);
            if(feet[slot]==null){retry=now+20;return;}
        }
        batch=front.batch();witness=p.getUUID();
        for(int slot:SLOTS)if(feet[slot]!=null){
            boolean defending=ReedFront.side(slot)==front.owner();
            var f=RoadFighter.spawn(p.serverLevel(),batch,witness,slot,slot>=3,feet[slot],defending?180:0,
                    front.hp(slot),front.effort(slot));
            if(f==null){
                // Never let a failed spawn turn two-versus-two into a
                // smaller fight or hand the observer a free victory.
                release();retry=now+20;return;
            }
            guards[slot]=f;
            f.atGate(this);
            f.gear(slot==0||slot==5?1:0);
            f.setCustomName(Component.translatable("journey.crownatlas.front."+(f.gateSide()==1?"red":"bay")));
        }
        ready=true;
    }

    private int holding(ServerPlayer p){
        int holder=!p.isCreative()&&p.onGround()&&!p.isPassenger()&&occupies(p.position())?front.sideOf(witness):0;
        for(int slot:SLOTS){
            var f=guards[slot];
            if(f==null||!f.isAlive()||!f.onGround()||!occupies(f.position()))continue;
            if(holder!=0&&holder!=f.gateSide())return 0;
            holder=f.gateSide();
        }
        return holder;
    }
    private LivingEntity enemy(ServerPlayer player,RoadFighter self){
        if(!inside(self.position()))return null;
        LivingEntity best=null;
        double limit=RoadMelee.PURSUIT*RoadMelee.PURSUIT;
        for(int i=0;i<=SLOTS.length;i++){
            LivingEntity foe=i==SLOTS.length?player:guards[SLOTS[i]];
            if(foe==null||foe==self||!foe.isAlive()||!hostile(self,foe))continue;
            double d=self.distanceToSqr(foe);
            if(d>=limit||!RoadFooting.loaded(player.serverLevel(),self.position(),foe.position(),1)
                    ||!self.hasLineOfSight(foe))continue;
            best=foe;limit=d;
        }
        return best;
    }
    private void orders(ServerPlayer p,long now){
        boolean fighting=front.phase()==Phase.WAR;
        for(int slot:SLOTS){
            var f=guards[slot];
            if(f==null||!f.isAlive())continue;
            f.gateEnemy(!p.isCreative()&&front.opposing(batch,slot,witness));
            var post=muster(slot,front.owner());
            var goal=fighting?new Vec3(post.x,post.y,Yard.ARCH.z):post;
            f.order(p,goal,fighting?enemy(p,f):null,false);
            if(fighting&&f.isAlive()&&now%10==0)report(f);
        }
    }
    private void standDown(ServerPlayer p,long now){
        ready=false;
        // Allow visible survivors to retire on foot. Do not give these
        // temporary actors a second skirmish or make a new truce roster.
        for(int slot:SLOTS){
            var f=guards[slot];
            if(f==null||!f.isAlive())continue;
            f.gateEnemy(false);
            boolean lost=f.gateSide()!=front.owner();
            var to=muster(slot,front.owner()).add(0,0,lost?-11:0);
            if(lost&&now%10==0&&!StreetLifeGround.visible(p.serverLevel(),f.position())){
                f.discard();guards[slot]=null;
            }else if(f.distanceToSqr(to)>.15||now%20==0)f.order(p,to,null,lost);
        }
    }
    private void advance(ServerLevel level,ServerPlayer p,long now){
        boolean local=p!=null&&p.isAlive()&&!p.isSpectator()&&!p.hasDisconnected()&&
                p.distanceToSqr(Yard.ARCH)<(batch==null?100*100:110*110)&&intact(level);
        if(front.phase()==Phase.PEACE&&!local)return;
        if(batch!=null&&(!local||!witness.equals(p.getUUID())||!batch.equals(front.batch()))){
            if(p!=null&&p.isDeadOrDying()&&witness.equals(p.getUUID()))front.withdraw(witness);
            release();
        }
        if(front.phase()==Phase.STANDOFF&&front.supplied()==0)
            front.supply(front.batch(),ReedPledge.side(level,front.batch()));
        if(ready&&!assembled(level,p))release();
        // First settle unseen time using the *previous* authority. Only
        // the complete surviving roster can own the next interval.
        front.step(now,ready,ready?holding(p):0);
        if(batch!=null&&!batch.equals(front.batch()))release();
        if(!local)return;
        if(front.phase()==Phase.TRUCE){
            if(batch!=null)standDown(p,now);
            return;
        }
        if(!ready)admit(p,now);
        if(ready)orders(p,now);
    }
}
