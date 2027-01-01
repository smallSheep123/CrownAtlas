package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import static cn.crownatlas.DeckArrow.*;

/** A live-fire lesson in the open-water exercise. It never spawns projectiles
 * or changes their aim. Only a bow released by a passenger on the actual
 * packet can put a mark on either of its two moving escorts. */
final class CapeRange {
    private CapeRange(){}
    private record Cast(UUID who,UUID packet,long time,int tick,boolean underway){}
    private record Flight(Cast cast,int previous,Vec3 tip,boolean underway){}
    private record Hint(UUID boat,int tick){}
    private static final Map<ServerPlayer,Cast> loose=new WeakHashMap<>();
    private static final Map<AbstractArrow,Flight> flying=new WeakHashMap<>();
    private static final Map<ServerPlayer,Hint> announced=new WeakHashMap<>();

    static void register(){
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST,CapeRange::release);
        bus.addListener(EventPriority.LOWEST,CapeRange::launched);
        RiverDuel.register();
    }
    private static Component msg(String key){
        return Component.translatable("journey.crownatlas.cape_range."+key);
    }
    static CompoundTag record(ServerPlayer p){
        var root=p.getPersistentData();
        if(root.contains(Player.PERSISTED_NBT_TAG)&&!root.contains(Player.PERSISTED_NBT_TAG,Tag.TAG_COMPOUND))
            return null;
        return root.getCompound(Player.PERSISTED_NBT_TAG);
    }
    static int progress(ServerPlayer p){return marks(record(p),p.getUUID());}
    private static boolean target(LakeLaunch t){
        return t!=null&&!t.locked()&&t.offshore()&&t.raid()<0&&t.tick()>=CapeConvoy.FORM&&t.tick()<CapeConvoy.BREAK;
    }
    static void present(LakeLaunch t,ServerPlayer p,Windship hull,int lane){
        if(!t.offshore()||t.raid()>=0||lane==0){
            hull.setTargetBoard(0);return;
        }
        if(t.guard()>=0){
            hull.setTargetBoard(CapeGuard.board(t.guard(),lane,t.tick()));return;
        }
        int score=progress(p);
        boolean window=target(t);
        hull.setTargetBoard(!window?0:score>0&&(score&bit(lane))!=0?2:1);
        if(lane!=1||!t.owns(p.getUUID()))return;
        if(!t.sailing()||t.tick()!=CapeConvoy.FORM&&t.tick()!=CapeConvoy.START-1)return;
        var previous=announced.get(p);
        if(previous!=null&&previous.boat.equals(t.ship())&&previous.tick==t.tick())return;
        announced.put(p,new Hint(t.ship(),t.tick()));
        for(var item:p.getInventory().items)if(item.is(Items.BOW)){
            if(!window||score!=BOTH)p.sendSystemMessage(msg(!window?score==BOTH?"again":"start":"now"));
            break;
        }
    }
    private static boolean onDeck(ServerPlayer p,LakeLaunch t){
        return target(t)&&t.owns(p.getUUID())&&p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.serverLevel().getEntity(t.ship()) instanceof Windship main&&main.lake()&&!main.wing()&&
                !main.isRemoved()&&main.aboard(p);
    }
    private static void release(ArrowLooseEvent event){
        if(!(event.getEntity() instanceof ServerPlayer p))return;
        loose.remove(p);
        if(!event.hasAmmo()||!event.getBow().is(Items.BOW)||event.getCharge()<0||
                BowItem.getPowerForTime(event.getCharge())<.1f)return;
        var l=p.serverLevel();
        if(l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator)||
                !RoadCamp.single(l)||p.getZ()<15500||p.getZ()>16000||p.getX()<5400||p.getX()>5700)return;
        var t=LakeLaunch.savedSouth(l);
        if(onDeck(p,t))loose.put(p,new Cast(p.getUUID(),t.ship(),l.getGameTime(),t.tick(),t.sailing()));
    }
    private static void launched(EntityJoinLevelEvent e){
        if(e.loadedFromDisk()||!(e.getLevel() instanceof ServerLevel l)||
                !(e.getEntity() instanceof AbstractArrow arrow)||!(arrow.getOwner() instanceof ServerPlayer p))return;
        var cast=loose.remove(p);
        if(cast==null||p.level()!=l||cast.time!=l.getGameTime()||arrow.tickCount!=0||
                arrow.position().distanceToSqr(p.getEyePosition())>.25||!cast.who.equals(p.getUUID()))return;
        flying.put(arrow,new Flight(cast,cast.tick,arrow.position(),cast.underway));
    }
    /** Called after both the original arrow physics and the packet have moved.
     * In these 400 ticks all four ships move due south without yaw change. */
    static void tick(ServerLevel l){
        if(flying.isEmpty())return;
        var iter=flying.entrySet().iterator();
        while(iter.hasNext()){
            var entry=iter.next();
            var arrow=entry.getKey();
            if(arrow==null||arrow.isRemoved()){iter.remove();continue;}
            if(arrow.level()!=l)continue;
            var f=entry.getValue();var c=f.cast;
            var t=LakeLaunch.savedSouth(l);
            long age=l.getGameTime()-c.time;
            if(age<0||age>18||!(arrow.getOwner() instanceof ServerPlayer p)||!p.getUUID().equals(c.who)||
                    !onDeck(p,t)||!c.packet.equals(t.ship())||t.tick()<f.previous||t.tick()>f.previous+1||
                    arrow.isInWater()||arrow.position().distanceToSqr(f.tip)>64){
                iter.remove();continue;
            }
            var to=arrow.position();
            boolean moving=f.underway&&t.sailing();
            var main=(Windship)l.getEntity(t.ship());
            double dz=CapeConvoy.at(t.tick()).z()-CapeConvoy.at(f.previous).z();
            if(blocked(main,f.tip.add(0,0,dz),to)){
                iter.remove();continue;
            }
            boolean hit=false;
            for(int lane=1;lane<=2;lane++){
                if(!(l.getEntity(LakeWings.identity(t.ship(),lane)) instanceof Windship wing)||
                        wing.isRemoved()||wing.wingLane()!=lane||wing.targetBoard()==0)continue;
                var contact=cross(lane,CapeConvoy.wing(f.previous,lane).frame(),wing.frame(),f.tip,to);
                if(contact==null)continue;
                hit=true;
                arrow.discard();
                l.sendParticles(ParticleTypes.CRIT,contact.x,contact.y,contact.z,12,.22,.22,.22,.12);
                if(validFlight(c.tick,f.previous,t.tick(),age,moving)){
                    if(t.guard()>=0){CapeGuard.contact(t,p,wing,lane,c.tick);break;}
                    var book=record(p);
                    if(credit(book,c.who,lane)){
                        p.getPersistentData().put(Player.PERSISTED_NBT_TAG,book);
                        wing.setTargetBoard(2);
                        boolean both=marks(book,c.who)==BOTH;
                        p.sendSystemMessage(msg(both?"double":"first"));
                        if(both)p.sendSystemMessage(CapeGuard.msg("invite"));
                    }
                }else p.displayClientMessage(msg("stop"),true);
                break;
            }
            if(hit)iter.remove();
            else entry.setValue(new Flight(c,t.tick(),to,moving));
        }
    }
    private static boolean blocked(Windship deck,Vec3 from,Vec3 to){
        for(var part:deck.getParts())if(part.canBeCollidedWith()){
            var box=part.getBoundingBox();
            if(box.contains(from)||box.clip(from,to).isPresent())return true;
        }
        return false;
    }
}
