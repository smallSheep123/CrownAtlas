package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** One server-side witness for now. The witness owns no combatant, no escort
 * contract and no legal claim on the gate just by passing through its arch. */
final class ReedGate {
    // Visit every possible body on release, even if the new batch has only four.
    private static final int[] SLOTS=ReedField.ALL;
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
        if(ReedFront.formationSide(slot)==0||owner!=1&&owner!=2)throw new IllegalArgumentException("gate post");
        if(ReedField.reserve(slot))return ReedField.post(Yard.ARCH,slot,owner);
        boolean inside=ReedFront.formationSide(slot)==owner;
        // The centre line clears both files of infantry and both gate piers.
        if(ReedFront.bowSlot(slot))return Yard.ARCH.add(0,0,inside?7.25:-7.25);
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
    private final RoadFighter[] guards=new RoadFighter[ReedField.LIMIT];
    private UUID batch,witness;
    private boolean ready;
    private long retry;
    ReedGate(ReedFront front){this.front=front;}

    static void tick(ServerLevel level){
        if(level.dimension()!=Level.OVERWORLD)return;
        var front=ReedFront.get(level);
        if(front.locked())return;
        ServerPlayer player=RoadCamp.single(level)?level.players().get(0):null;
        long now=level.getGameTime();
        ReedDispatch.tick(front,player,now);
        front.scene.advance(level,player,now);
        if(front.batch()!=null)ReedPatrol.get(level).march.tick(level,front,player,now);
    }

    private boolean belongs(RoadFighter f){
        return f!=null&&batch!=null&&batch.equals(f.run())&&batch.equals(front.batch())
                &&ReedFront.formationSide(f.slot())==f.gateSide()&&guards[f.slot()]==f&&witness.equals(f.owner());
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
        // Arrow handoff reports synchronously, not at the next ten-tick checkpoint.
        if(f.arrowsSpent()>front.spent(f.slot()))front.shot(batch,f.slot(),f.arrowsSpent());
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
    private Vec3 findFooting(ServerPlayer p,int slot,Vec3[] assigned,boolean called){
        var level=p.serverLevel();
        var home=ReedCommand.target(slot,front.owner(),front.orderSide());
        boolean defending=ReedFront.formationSide(slot)==front.owner();
        var saved=front.last(slot);
        boolean arriving=ReedField.reserve(slot)&&saved==null&&front.phase()==Phase.STANDOFF;
        if(arriving)home=ReedField.approach(Yard.ARCH,slot,front.owner());
        var body=RoadCompany.FIGHTER.get().getDimensions();
        candidate:for(int n=saved==null?0:-1;n<3;n++){
            var spot=n<0?saved:arriving?home.add(n==0?0:n==1?1.1:-1.1,0,0):
                    ReedFront.bowSlot(slot)?home.add(n==0?0:n==1?1:-1,0,0):
                    home.add(0,0,(defending?1:-1)*n);
            if(!level.isPositionEntityTicking(BlockPos.containing(spot)))continue;
            var at=StreetLifeGround.footing(level,spot.x,spot.y,spot.z);
            if(at==null||Math.abs(at.y-spot.y)>.601||p.distanceToSqr(at)<1||
                    !called&&!front.field()&&n>=0&&p.tickCount>60&&p.distanceToSqr(at)<24*24&&StreetLifeGround.visible(level,at))continue;
            // A fresh approach can be occupied by passing travellers. Keep
            // checking back along this same file before staging any actors.
            var space=body.makeBoundingBox(at);
            var shoulder=space.deflate(.095,0,.095); // same saved-formation tolerance as RoadCompany.add
            for(var feet:assigned)if(feet!=null&&shoulder.intersects(body.makeBoundingBox(feet)))continue candidate;
            if(level.getEntitiesOfClass(LivingEntity.class,space,e->e.isAlive()&&!e.isSpectator()).isEmpty())return at;
        }
        return null;
    }
    private RoadFighter spawn(ServerPlayer p,int slot,Vec3 at,float hp){
        boolean defending=ReedFront.formationSide(slot)==front.owner();
        var f=RoadFighter.spawnGate(p.serverLevel(),batch,witness,slot,at,defending?180:0,hp,
                front.effort(slot),this,front.spent(slot));
        if(f==null)return null;
        if(!ReedFront.bowSlot(slot))f.gear(ReedField.mail(slot)?1:0);
        String unit=f.gateSide()==1?"red":"bay";
        if(ReedField.reserve(slot))unit="field."+unit;
        f.setCustomName(Component.translatable("journey.crownatlas.front."+unit+(ReedFront.bowSlot(slot)?"Bow":"")));
        return f;
    }
    boolean callBows(ServerPlayer p,UUID id,int side){
        var level=p.serverLevel();long now=level.getGameTime();
        if(!ready||!assembled(level,p)||guards[2]!=null||guards[4]!=null||
                !front.canCall(p.getUUID(),id,side,now))return false;
        // This pair is an explicit, visible reinforcement. Keep the original
        // four in place and commit neither archer if either spot is blocked.
        var at=new Vec3[guards.length];
        at[2]=findFooting(p,2,at,true);
        at[4]=findFooting(p,4,at,true);
        if(at[2]==null||at[4]==null)return false;
        var red=spawn(p,2,at[2],20);
        if(red==null)return false;
        var bay=spawn(p,4,at[4],20);
        if(bay==null||!front.callBows(p.getUUID(),id,side,now)){
            red.discard();
            if(bay!=null)bay.discard();
            return false;
        }
        guards[2]=red;guards[4]=bay;return true;
    }
    boolean massWest(ServerPlayer p,UUID id,int side){
        var l=p.serverLevel();
        if(!ready||!assembled(l,p)||!p.getUUID().equals(witness)||!batch.equals(id)||
                !front.mayOrder(witness,id,side,l.getGameTime()))return false;
        var lead=guards[ReedCommand.west(side)];var rear=guards[ReedCommand.east(side)];
        if(!ReedCommand.clear(l,front.owner(),side,lead,rear))return false;
        return front.massWest(witness,id,side,l.getGameTime(),lead.getUUID(),rear.getUUID());
    }
    private void admit(ServerPlayer p,long now){
        if(now<retry)return;
        // Decide the entire formation before the first spawn packet.
        var feet=new Vec3[guards.length];
        for(int slot:SLOTS)if(front.hp(slot)>0){
            feet[slot]=findFooting(p,slot,feet,false);
            if(feet[slot]==null){retry=now+20;return;}
        }
        batch=front.batch();witness=p.getUUID();
        for(int slot:SLOTS)if(feet[slot]!=null){
            var f=spawn(p,slot,feet[slot],front.hp(slot));
            if(f==null){
                // A partial deployment must not decide a fight.
                release();retry=now+20;return;
            }
            guards[slot]=f;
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
    private LivingEntity enemy(ServerPlayer player,RoadFighter self,long now,boolean committed){
        if(!inside(self.position()))return null;
        LivingEntity best=null;
        // Leave room for the front file's opening. A held rank can still
        // defend itself when charged; it does not pursue a distant target.
        double limit=committed?RoadMelee.PURSUIT*RoadMelee.PURSUIT:3.4*3.4;
        for(int i=0;i<=SLOTS.length;i++){
            LivingEntity foe=i==SLOTS.length?player:guards[SLOTS[i]];
            if(foe==null||foe==self||!foe.isAlive()||!hostile(self,foe))continue;
            double d=self.distanceToSqr(foe);
            if(d>=limit||!RoadFooting.loaded(player.serverLevel(),self.position(),foe.position(),1)
                    ||!self.hasLineOfSight(foe))continue;
            best=foe;limit=d;
        }
        int target=front.priority(self.slot(),now);
        if(target>=0){
            var flank=guards[target];
            if(flank!=null&&flank!=best&&flank.isAlive()&&hostile(self,flank)&&
                    ReedCommand.prefer(limit,self.distanceToSqr(flank))&&
                    RoadFooting.loaded(player.serverLevel(),self.position(),flank.position(),1)&&
                    self.hasLineOfSight(flank))return flank;
        }
        // First volley down the open centre. If a fighter closes, prefer the
        // immediate threat. The archer still tests the whole arc before firing.
        if(limit>6.25*6.25&&self.arrowsSpent()==0&&self.getMainHandItem().is(Items.BOW)){
            var rear=guards[self.slot()==2?4:2];
            if(rear!=null&&hostile(self,rear)&&self.distanceToSqr(rear)<16*16&&
                    RoadFooting.loaded(player.serverLevel(),self.position(),rear.position(),1)&&self.hasLineOfSight(rear))
                return rear;
        }
        return best;
    }
    private void orders(ServerPlayer p,long now){
        boolean fighting=front.phase()==Phase.WAR;
        int deployed=front.orderSide();
        for(int slot:SLOTS){
            var f=guards[slot];
            if(f==null||!f.isAlive())continue;
            f.gateEnemy(!p.isCreative()&&front.opposing(batch,slot,witness));
            var post=ReedCommand.target(slot,front.owner(),deployed);
            boolean moving=!fighting&&deployed!=0&&ReedFront.side(slot)==deployed;
            if(moving&&slot==ReedCommand.east(deployed)){
                int lead=ReedCommand.west(deployed);
                if(guards[lead].distanceToSqr(ReedCommand.target(lead,front.owner(),deployed))>.5*.5)
                    post=muster(slot,front.owner());
            }
            boolean committed=fighting&&front.committed(slot,now);
            var goal=committed&&!f.getMainHandItem().is(Items.BOW)?new Vec3(post.x,post.y,Yard.ARCH.z):post;
            f.order(p,goal,fighting?enemy(p,f,now,committed):null,false);
            if(moving&&f.distanceToSqr(goal)<.5*.5){
                float yaw=deployed==front.owner()?180:0;
                f.setYRot(net.minecraft.util.Mth.approachDegrees(f.getYRot(),yaw,24));
                f.setYHeadRot(f.getYRot());
            }
            if(f.isAlive()&&now%10==0&&(fighting||front.field()&&!f.position().equals(front.last(slot))))report(f);
        }
    }
    private void standDown(ServerPlayer p,long now){
        if(ready)for(var f:guards)if(f!=null)f.standDownBow();
        ready=false;
        // Allow visible survivors to retire on foot. Do not give these
        // temporary actors a second skirmish or make a new truce roster.
        for(int slot:SLOTS){
            var f=guards[slot];
            if(f==null||!f.isAlive())continue;
            f.gateEnemy(false);
            boolean lost=f.gateSide()!=front.owner();
            boolean leaving=ReedField.reserve(slot);
            var to=leaving?ReedField.approach(Yard.ARCH,slot,front.owner()):
                    muster(slot,front.owner()).add(0,0,lost?-11:0);
            if((lost||leaving)&&now%10==0&&!StreetLifeGround.visible(p.serverLevel(),f.position())){
                f.discard();guards[slot]=null;
            }else if(f.distanceToSqr(to)>.15||now%20==0)f.order(p,to,null,lost||leaving);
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
