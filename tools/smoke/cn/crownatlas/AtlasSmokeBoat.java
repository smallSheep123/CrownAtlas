package cn.crownatlas;

import cn.crownatlas.AtlasSmokeField.Mark;
import cn.crownatlas.AtlasSmokeViews.View;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;

/** Optional QA-only voyage. The server supplies one normal oak boat. Once
 * mounted, all propulsion comes from the client's forward key and vanilla
 * vehicle packets. Water, obstacle and distance checks use server positions. */
final class AtlasSmokeBoat {
    private final ServerPlayer captain;
    private final Boat boat;
    private final View view;
    private final int id;
    private Vec3 first,last;
    private int ticks,paddles,collisions,dry,submerged,wrongSeat,cm;
    private double metres,largest,health;

    AtlasSmokeBoat(ServerPlayer p,Mark mark){
        captain=p;view=mark.view();
        var level=p.serverLevel();
        check(!p.isPassenger()&&p.position().distanceToSqr(mark.position())<.06,"invalid embarkation");
        boat=new Boat(level,view.x(),view.y(),view.z());
        boat.setYRot(view.yaw());
        check(!level.getBlockCollisions(boat,boat.getBoundingBox()).iterator().hasNext()&&
                level.addFreshEntity(boat),"boat launch obstructed");
        id=boat.getId();
        p.setGameMode(GameType.ADVENTURE);
        p.getAbilities().flying=false;
        p.onUpdateAbilities();
        check(boat.interact(p,InteractionHand.MAIN_HAND).consumesAction()&&aboard(p),"cannot board");
        log("BOARD view="+view.name()+" id="+id+" boat="+boat.position()+" yaw="+boat.getYRot());
    }
    boolean aboard(Player p){
        return p.getVehicle() instanceof Boat ride&&ride.getId()==id&&ride.getControllingPassenger()==p;
    }
    void begin(ServerPlayer p){
        check(p==captain&&aboard(p)&&!p.getAbilities().flying,"not controlling launch");
        first=last=boat.position();
        health=p.getHealth();
        cm=p.getStats().getValue(Stats.CUSTOM.get(Stats.BOAT_ONE_CM));
    }
    void step(ServerPlayer p){
        if(first==null||p!=captain)return;
        ticks++;
        if(!aboard(p)||p.getAbilities().flying||!boat.isAlive())wrongSeat++;
        if(boat.getPaddleState(0)&&boat.getPaddleState(1))paddles++;
        var at=boat.position();
        double stride=at.subtract(last).horizontalDistance();
        largest=Math.max(largest,stride);
        metres+=stride;last=at;
        if(p.isUnderWater()||boat.isUnderWater())submerged++;
        if(!p.level().getFluidState(BlockPos.containing(at.x,view.y()-1,at.z)).is(FluidTags.WATER))dry++;
        if(boat.horizontalCollision||p.level().getBlockCollisions(boat,boat.getBoundingBox().deflate(.015))
                .iterator().hasNext()||p.level().getBlockCollisions(p,p.getBoundingBox().deflate(.015)).iterator().hasNext())
            collisions++;
        if(ticks%40==1)log("ROW name="+view.name()+" tick="+ticks+" xyz="+at+" metres="+metres+
                " strokes="+paddles+" collisions="+collisions);
    }
    boolean finish(ServerPlayer p){
        check(p==captain&&first!=null,"voyage not started");
        double yaw=Math.toRadians(view.yaw());
        var d=boat.position().subtract(first);
        double forward=d.z*Math.cos(yaw)-d.x*Math.sin(yaw);
        double drift=d.x*Math.cos(yaw)+d.z*Math.sin(yaw);
        int ridden=p.getStats().getValue(Stats.CUSTOM.get(Stats.BOAT_ONE_CM))-cm;
        boolean pass=aboard(p)&&wrongSeat==0&&dry==0&&submerged==0&&collisions==0&&paddles>0&&
                forward>=view.walk()*.19&&Math.abs(drift)<Math.max(2,forward*.04)&&p.getHealth()>=health;
        log("BOAT name="+view.name()+" pass="+pass+" id="+id+" W="+view.walk()+" serverTicks="+ticks+
                " distance="+metres+" forward="+forward+" drift="+drift+" boatCm="+ridden+
                " maxStep="+largest+" strokes="+paddles+" collision="+collisions+" dry="+dry+
                " submerged="+submerged+" lostSeat="+wrongSeat+" end="+boat.position()+" hp="+p.getHealth());
        first=null;
        return pass;
    }
    void leave(ServerPlayer p){
        check(p==captain&&!p.isPassenger()&&boat.getPassengers().isEmpty(),"failed to disembark");
        boat.discard();
        log("ASHORE name="+view.name()+" id="+id+" shift=true removed="+boat.isRemoved());
    }
}
