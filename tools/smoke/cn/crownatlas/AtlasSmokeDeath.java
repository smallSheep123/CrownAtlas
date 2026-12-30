package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static cn.crownatlas.AtlasSmoke.*;

/** Isolated-world regression using the unmodified Salt Cliff spawn preset.
 * Death, the vanilla respawn button and a new sailing
 * contract are the only transitions after the original departure. */
final class AtlasSmokeDeath {
    private ServerPlayer before;
    private volatile ServerPlayer reborn;
    private volatile boolean pending,back,signed,cancelled;
    private boolean dead,seen,pressed,shorePhoto,gate;
    private volatile SailOrder request;
    private volatile UUID next;
    private int ashore,ready;
    private long initial;

    void prepare(ServerPlayer p){
        if(before!=null)return;
        check(p.getRespawnPosition()==null&&!p.serverLevel().getLevelData().isHardcore()&&
                SeaBerth.start().equals(p.serverLevel().getSharedSpawnPos())&&
                SeaBerth.start().equals(p.blockPosition()),"fresh salt preset required");
        before=p;
        initial=VoyageBook.get(p.serverLevel()).coins(p.getUUID());
        log("DEATH_BEGIN spawn="+p.serverLevel().getSharedSpawnPos()+" personal="+p.getRespawnPosition()+" balance="+initial);
    }
    boolean pending(){return pending;}
    void start(){pending=true;}
    void respawn(ServerPlayer p){
        if(!pending||before==null||p==before||!before.getUUID().equals(p.getUUID()))return;
        reborn=p;
    }

    void sample(MinecraftServer host,UUID owner,UUID old,long purse){
        var p=host.getPlayerList().getPlayer(owner);
        check(p!=null&&host.getPlayerCount()==1&&host.isSingleplayerOwner(p.getGameProfile())&&
                p.serverLevel()==host.overworld(),"invalid death world");
        var l=p.serverLevel();
        var book=VoyageBook.get(l);
        check(purse==initial&&book.coins(owner)==initial,"unearned wage or lost balance");
        if(!dead){
            var v=book.find(old);
            check(before==p&&v!=null&&v.onDuty()&&v.owns(p)&&v.job==ShipRecord.Job.HAND&&v.load==1&&
                    v.course.progress()>130&&v.course.speed()>0&&book.occupied(7)&&
                    l.getEntity(old) instanceof Windship ship&&ship.aboard(p),"unexpected pre-death state");
            log("DEATH_OVERBOARD owner="+owner+" ship="+old+" cargo="+v.load+
                    " along="+v.course.progress()+" balance="+initial+" reserved7="+book.occupied(7));
            // Controlled lethal drowning damage. No direct kill, respawn,
            // inventory manipulation, world changes or relocation.
            check(p.hurt(p.damageSources().drown(),p.getMaxHealth()+8)&&p.isDeadOrDying(),
                    "death did not occur");
            dead=true;
            return;
        }
        if(reborn==null){
            check(p==before&&p.isDeadOrDying()&&book.assigned(p)&&book.occupied(7),"premature forfeiture");
            return;
        }
        check(p==reborn&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE&&
                !p.isInWaterOrBubble()&&!p.isPassenger()&&!p.getAbilities().flying&&
                SeaBerth.start().equals(l.getSharedSpawnPos())&&p.getRespawnPosition()==null&&l.dimension()==Level.OVERWORLD,
                "unexpected respawn");
        check(book.find(old)==null&&l.getEntity(old)==null,"previous ship not retired");
        if(!back){
            check(!book.assigned(p)&&!book.occupied(7)&&SeaBerth.start().equals(p.blockPosition()),
                    "locked contract, destination or wrong vanilla spawn "+p.position());
            log("DEATH_RESPAWN owner="+owner+" feet="+p.position()+" balance="+book.coins(owner)+
                    " reserved7="+book.occupied(7)+" contract="+book.assigned(p));
            back=true;
        }
        if(SeaBerth.gate(6).equals(p.blockPosition())&&p.onGround()&&p.getBlockStateOn().is(Blocks.STRIPPED_SPRUCE_LOG))
            gate=true;
        var op=request;
        if(op==null)return;
        check(gate&&!old.equals(next)&&l.getEntity(next) instanceof Windship ship&&ship.aboard(p),
                "new sailing did not go via gangway");
        var ship=(Windship)l.getEntity(next);
        var v=book.find(next);
        long revision=v.revision;
        Voyages.order(p,ship,op,revision,false);
        check(v.revision==revision+1&&book.coins(owner)==initial,"refused or charged new order "+op);
        if(op==SailOrder.HAND){
            check(v.owns(p)&&v.stage==ShipRecord.Stage.SIGNED&&v.job==ShipRecord.Job.HAND&&book.occupied(7),
                    "second job failed");
            signed=true;
        }else{
            check(signed&&v.free()&&!book.assigned(p)&&!book.occupied(7),"second cancellation failed");
            cancelled=true;
        }
        log("DEATH_ORDER cmd="+op+" ship="+next+" balance="+book.coins(owner)+" reserved7="+book.occupied(7));
        request=null;
    }
    boolean client(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.screen instanceof DeathScreen screen){
            mc.options.hideGui=false;
            if(!seen)seen=photo.test(mc,"death");
            if(!seen||pressed)return false;
            for(var child:screen.children())if(child instanceof Button b&&b.active&&b.visible&&
                    b.getMessage().equals(Component.translatable("deathScreen.respawn"))){
                pressed=true;b.onPress();break;
            }
            return false;
        }
        if(!pressed||!back||mc.screen!=null||mc.level==null||mc.player==null||request!=null)return false;
        var p=mc.player;
        p.setYRot(-90);p.setYHeadRot(-90);p.setXRot(4);
        if(!shorePhoto){
            if(++ashore>=28&&p.onGround()&&SeaBerth.start().equals(p.blockPosition()))
                shorePhoto=photo.test(mc,"respawn");
            return false;
        }
        var gateState=mc.level.getBlockState(SeaBerth.gate(6));
        if(!gateState.is(Blocks.SPRUCE_FENCE_GATE)||!gateState.getValue(BlockStateProperties.OPEN))return false;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&w.distanceToSqr(p)<400){
            if(next==null)next=w.getUUID();
            check(next.equals(w.getUUID()),"pier changed ship");
            if(w.frame().u(p.getX(),p.getZ())<-1.8)mc.options.keyUp.setDown(true);
            else if(p.onGround()&&w.aboard(p)&&++ready>=10){
                if(!signed)request=SailOrder.HAND;
                else if(!cancelled&&ready>=20)request=SailOrder.CANCEL;
                else if(cancelled&&ready>=30)return photo.test(mc,"resigned");
            }
            break;
        }
        return false;
    }

    int verify(ServerPlayer p,int photos){
        var book=VoyageBook.get(p.serverLevel());
        boolean pass=dead&&seen&&pressed&&back&&signed&&cancelled&&gate&&photos==4&&p==reborn&&
                p.isAlive()&&p.getHealth()>=p.getMaxHealth()&&!book.assigned(p)&&book.coins(p.getUUID())==initial;
        log("DEATH_END pass="+pass+" balance="+initial+" hp="+p.getHealth()+" newShip="+next+" photos="+photos);
        check(pass,"incomplete death test");
        return photos;
    }
}
