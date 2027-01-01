package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static net.minecraft.world.level.block.Blocks.*;

/** The standards are for this one encounter. Reading a banner never enlists
 * a player, and no choice survives the battle as a permanent allegiance. */
final class SandColors {
    private SandColors(){}
    private record Offer(UUID batch,int side,int stance,long until){}
    private record Seen(UUID batch,Phase phase){}
    private record Tap(int side,boolean sneak,long tick){}
    private static final Map<ServerPlayer,Tap> taps=new WeakHashMap<>();
    private static final Map<ServerPlayer,Offer> offers=new WeakHashMap<>();
    private static final Map<ServerPlayer,Seen> seen=new WeakHashMap<>();
    static void register(){MinecraftForge.EVENT_BUS.addListener(SandColors::touch);}
    static boolean guard(int x,int y,int z){
        var c=SandField.center();
        double dx=x+.5-c.x,dz=z+.5-c.z;
        return Math.abs(y-c.y)<=20&&dx*dx+dz*dz<=96*96;
    }
    static boolean flagBlocks(BlockPos pos){
        if(SandArms.shelter(pos))return true;
        for(int side=1;side<=2;side++){
            var base=SandField.flag(side);
            if(pos.getZ()!=base.getZ())continue;
            int h=pos.getY()-base.getY(),x=pos.getX()-base.getX();
            if(x==0&&h>=0&&h<=6||x>=1&&x<=3&&h>=3&&h<=5)return true;
        }
        return false;
    }
    static void paint(Painter p){
        SandArms.paint(p);
        for(int side=1;side<=2;side++){
            var base=SandField.flag(side);
            int x=base.getX(),y=base.getY(),z=base.getZ();
            if(!p.intersects(x,z,x+3,z))continue;
            p.set(x,y,z,side==1?MOSSY_STONE_BRICKS:CUT_RED_SANDSTONE);
            p.box(x,y+1,z,x,y+5,z,STRIPPED_DARK_OAK_LOG);
            p.set(x,y+6,z,LANTERN);
            // Fly the cloth to the east. Keep the road, the choice of banner,
            // and the spectator's line of sight through the centre all clear.
            var cloth=side==1?LIME_WOOL:ORANGE_WOOL;
            var trim=side==1?YELLOW_WOOL:BROWN_WOOL;
            p.box(x+1,y+3,z,x+2,y+5,z,cloth);
            p.set(x+1,y+4,z,trim);
            p.set(x+2,y+4,z,side==1?trim:WHITE_WOOL);
            p.set(x+3,y+5,z,cloth);
            p.set(x+3,y+(side==1?3:4),z,cloth);
        }
    }
    static int at(BlockPos hit){
        for(int side=1;side<=2;side++){
            var b=SandField.flag(side);
            if(hit.getX()==b.getX()&&hit.getZ()==b.getZ()&&hit.getY()>=b.getY()&&hit.getY()<=b.getY()+5)
                return side;
        }
        return 0;
    }
    private static boolean real(ServerLevel level,int side){
        var b=SandField.flag(side);
        return level.isPositionEntityTicking(b)&&level.getBlockState(b).is(side==1?MOSSY_STONE_BRICKS:CUT_RED_SANDSTONE)&&
                level.getBlockState(b.above()).is(STRIPPED_DARK_OAK_LOG)&&
                level.getBlockState(b.offset(1,5,0)).is(side==1?LIME_WOOL:ORANGE_WOOL);
    }
    static Component msg(String key,Object...args){return Component.translatable("journey.crownatlas.sand."+key,args);}
    private static Component name(int side){return Waystation.msg((side==1?RealmAtlas.WHEAT:RealmAtlas.COPPER).key);}
    static Component result(int owner){
        if(owner!=1&&owner!=2)return msg("tie");
        return msg("outcome",name(owner),Waystation.town(owner==1?123:135));
    }
    private static boolean local(ServerLevel l){
        return l.dimension()==Level.OVERWORLD&&l.getChunkSource().getGenerator() instanceof MapGenerator&&RoadCamp.single(l);
    }
    static void notice(ServerLevel l){
        if(!local(l))return;
        var p=l.players().get(0);
        if(p.isRemoved()||!p.isAlive()||p.isPassenger()||p.isSpectator()||
                p.distanceToSqr(SandField.center())>68*68)return;
        var f=SandFront.get(l);
        if(f.locked()||f.batch()==null||f.phase()==Phase.PEACE)return;
        var old=seen.get(p);
        if(old!=null&&old.batch.equals(f.batch())&&old.phase==f.phase())return;
        if(f.phase()==Phase.STANDOFF&&!f.scene.active())return;
        seen.put(p,new Seen(f.batch(),f.phase()));
        if(f.phase()==Phase.STANDOFF){
            if(real(l,1)&&real(l,2)){
                p.sendSystemMessage(msg("call"));
                if(SandArms.open(l))p.sendSystemMessage(msg("store"));
            }
            p.sendSystemMessage(muster(f,l.getGameTime()));
        }else if(f.phase()==Phase.WAR)p.sendSystemMessage(msg("go"));
        else if(f.phase()==Phase.TRUCE&&f.remaining(l.getGameTime())>0){
            p.sendSystemMessage(result(f.owner()));
            SandArms.notice(p,f,l.getGameTime());
        }
    }
    private static Component muster(SandFront f,long now){
        return msg("muster",f.alive(1),f.alive(2),(f.remaining(now)+19)/20);
    }
    private static void touch(PlayerInteractEvent.RightClickBlock e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!p.isAlive()||p.isRemoved()||p.isSpectator()||
                p.isSleeping()||p.hasDisconnected()||p.isPassenger())return;
        int side=at(e.getPos());
        var product=SandArms.product(e.getPos());
        var l=p.serverLevel();
        if((side==0&&product==null)||!local(l)||l.players().get(0)!=p||
                (product!=null?!SandArms.open(l):!real(l,side))||
                !ReedGateDesk.clear(p,p.getEyePosition(),e.getPos()))return;
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
        if(e.getHand()!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty())return;
        var f=SandFront.get(l);
        long now=l.getGameTime();
        int target=product==null?side:-product.ordinal()-1;
        var last=taps.put(p,new Tap(target,p.isShiftKeyDown(),now));
        if(last!=null&&last.sneak==p.isShiftKeyDown()&&last.side==target&&now>=last.tick&&now-last.tick<5)return;
        var old=offers.remove(p);
        if(product!=null){SandArms.browse(p,product,now);return;}
        SandArms.cancelSale(p);
        if(f.locked()||f.batch()==null||f.remaining(now)<=0){p.sendSystemMessage(msg("invalid"));return;}
        if(f.phase()==Phase.TRUCE){
            if(!SandArms.claim(p,f,side,now))p.sendSystemMessage(result(f.owner()));
            return;
        }
        SandArms.cancelPay(p);
        if(f.phase()==Phase.WAR){p.sendSystemMessage(msg("war",f.alive(1),f.alive(2)));return;}
        if(f.phase()!=Phase.STANDOFF||!f.scene.active()){
            p.sendSystemMessage(msg("invalid"));return;
        }
        var who=p.getUUID();
        int stance=f.allegiance(who);
        if(stance!=0&&Math.abs(stance)!=side){p.sendSystemMessage(msg("locked"));return;}
        if(stance!=side&&ReedGateDesk.occupied(p,VoyageBook.get(l))){
            p.sendSystemMessage(Waystation.msg("coach.busy"));return;
        }
        // Two distinct input states stop a held use button from repeatedly
        // choosing the side or joining an encounter the visitor never saw.
        if(p.isShiftKeyDown()&&old!=null&&old.batch.equals(f.batch())&&old.stance==stance&&
                old.side==side&&now<=old.until){
            boolean leave=stance==side;
            boolean ok=leave?f.withdraw(who):f.join(who,side);
            p.sendSystemMessage(!ok?msg("invalid"):leave?msg("neutral"):msg("stand",name(side)));
            return;
        }
        if(p.isShiftKeyDown()){p.sendSystemMessage(msg("look"));return;}
        offers.put(p,new Offer(f.batch(),side,stance,now+360));
        p.sendSystemMessage(muster(f,now));
        if(stance!=side)p.sendSystemMessage(msg("terms",SandWages.WIN,SandWages.OTHER));
        p.sendSystemMessage(msg(stance==side?"leave":"choose",name(side)));
    }
}
