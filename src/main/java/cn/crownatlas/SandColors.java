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
    // The flagstone and the pole are distinct choices. A change in stance,
    // plan or battle also invalidates a previously previewed confirmation.
    record Offer(UUID batch,int side,int stance,boolean stone,int proposal,long at){
        boolean matches(UUID id,int banner,int joined,boolean base,int plan,long now){
            return batch.equals(id)&&side==banner&&stance==joined&&stone==base&&proposal==plan&&
                    now>=at&&now-at<=360;
        }
    }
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
    // The innermost cloth at the foot of the flag is within vanilla
    // interaction range even from the shared observation point.
    static BlockPos hem(int side){return SandField.flag(side).offset(1,3,0);}
    private static boolean real(ServerLevel level,int side){
        var b=SandField.flag(side);
        return level.isPositionEntityTicking(b)&&level.getBlockState(b).is(side==1?MOSSY_STONE_BRICKS:CUT_RED_SANDSTONE)&&
                level.getBlockState(b.above()).is(STRIPPED_DARK_OAK_LOG)&&
                level.getBlockState(b.offset(1,5,0)).is(side==1?LIME_WOOL:ORANGE_WOOL);
    }
    static Component msg(String key,Object...args){return Component.translatable("journey.crownatlas.sand."+key,args);}
    static Component name(int side){return Waystation.msg((side==1?RealmAtlas.WHEAT:RealmAtlas.COPPER).key);}
    static Component result(int owner){
        if(owner!=1&&owner!=2)return msg("tie");
        return msg("outcome",name(owner),Waystation.town(owner==1?123:135));
    }
    private static boolean local(ServerLevel l){
        return l.dimension()==Level.OVERWORLD&&l.getChunkSource().getGenerator() instanceof MapGenerator&&RoadCamp.single(l);
    }
    static void describeRelief(ServerPlayer p,SandFront f){
        if(f.nextRelief())p.sendSystemMessage(msg("relief.kept",name(f.incumbent())));
        else if(f.relief()&&(f.phase()==Phase.STANDOFF||f.phase()==Phase.WAR))
            p.sendSystemMessage(msg("relief.march",name(f.incumbent())));
        else if(f.agreed()&&f.incumbent()!=0)p.sendSystemMessage(msg("relief.parley"));
        else if(f.relief()&&f.phase()==Phase.TRUCE)p.sendSystemMessage(msg("relief.small"));
    }

    static void notice(ServerLevel l){
        if(!local(l))return;
        var p=l.players().get(0);
        if(p.isRemoved()||!p.isAlive()||p.isSpectator()||
                p.distanceToSqr(SandField.center())>68*68)return;
        var f=SandFront.get(l);
        if(f.locked()||f.batch()==null||f.phase()==Phase.PEACE)return;
        var old=seen.get(p);
        long now=l.getGameTime();
        boolean repeat=old!=null&&old.batch.equals(f.batch())&&old.phase==f.phase();
        // An owned horse can hear the field order while passing. Never
        // treat a passenger as a recruit or open the on-foot trade menu.
        if((repeat||p.isPassenger())&&f.phase()==Phase.STANDOFF&&f.scene.active())
            WestCampaign.dawnNotice(p,f,now);
        if(p.isPassenger())return;
        boolean sponsor=f.reserve.sponsor(p.getUUID(),f.sideOf(p.getUUID()));
        if(repeat){
            if(sponsor&&f.phase()==Phase.WAR&&now==f.tick()+SandReserve.AUTO&&
                    f.reserve.signalTick()<0&&f.reserve.survivors())p.sendSystemMessage(msg("reserve.sent"));
            return;
        }
        if(f.phase()==Phase.STANDOFF&&!f.scene.active())return;
        seen.put(p,new Seen(f.batch(),f.phase()));
        if(f.phase()!=Phase.WAR||old==null||!old.batch().equals(f.batch()))describeRelief(p,f);
        if(f.phase()==Phase.STANDOFF){
            if(real(l,1)&&real(l,2)){
                p.sendSystemMessage(msg("call"));
                if(SandArms.open(l))p.sendSystemMessage(msg(SandArms.supplied(l)?"cloth.store":"store"));
                if(SandArms.counter(l,SandArms.RACK))p.sendSystemMessage(msg("glass.rack"));
            }
            p.sendSystemMessage(muster(f,now));
            WestCampaign.dawnNotice(p,f,now);
            SandWagon.brief(p,f);
            if(sponsor)p.sendSystemMessage(msg("reserve.accepted"));
        }else if(f.phase()==Phase.WAR){
            p.sendSystemMessage(msg("go"));
            if(f.allegiance(p.getUUID())==0&&WestTransfer.pledge(f,WestCampaign.get(l),p.getUUID())==0)
                p.sendSystemMessage(msg("pact.hint"));
            if(f.sideOf(p.getUUID())!=0&&f.dressing()==null)p.sendSystemMessage(msg("aid.hint"));
            if(sponsor&&f.reserve.remaining(now)>0)p.sendSystemMessage(waiting(f,now));
            if(sponsor&&f.reserve.canFlank(p.getUUID(),f.sideOf(p.getUUID()),now))
                p.sendSystemMessage(msg("flank.hint"));
        }
        else if(f.phase()==Phase.TRUCE&&f.remaining(l.getGameTime())>0){
            p.sendSystemMessage(f.agreed()?msg("pact.done"):result(f.owner()));
            SandArms.notice(p,f,l.getGameTime());
            if(SandArms.supplied(l)&&!f.locked()&&!VoyageBook.get(l).fleece.filled(f)){
                p.sendSystemMessage(msg("cloth.order"));
                SandWagon.notice(p,f,l.getGameTime());
            }
        }
    }
    private static Component muster(SandFront f,long now){
        return msg("muster",f.alive(1),f.alive(2),(f.remaining(now)+19)/20);
    }
    private static Component waiting(SandFront f,long now){
        return msg("reserve.waiting",(f.reserve.remaining(now)+19)/20);
    }
    private static void touch(PlayerInteractEvent.RightClickBlock e){
        if(!(e.getEntity() instanceof ServerPlayer p)||!p.isAlive()||p.isRemoved()||p.isSpectator()||
                p.isSleeping()||p.hasDisconnected()||p.isPassenger())return;
        int side=at(e.getPos());
        boolean cloth=side==0&&(e.getPos().equals(hem(1))||e.getPos().equals(hem(2)));
        if(cloth)side=e.getPos().equals(hem(1))?1:2;
        var product=SandArms.product(e.getPos());
        boolean wool=SandArms.WOOL.equals(e.getPos());
        var l=p.serverLevel();
        if((side==0&&product==null&&!wool)||!local(l)||l.players().get(0)!=p||
                (side==0?!SandArms.counter(l,e.getPos()):!real(l,side))||
                !ReedGateDesk.clear(p,p.getEyePosition(),e.getPos()))return;
        if(cloth&&(!l.getBlockState(e.getPos()).is(side==1?LIME_WOOL:ORANGE_WOOL)||
                !SandFront.get(l).reserve.canFlank(p.getUUID(),side,l.getGameTime())))return;
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
        if(e.getHand()!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty())return;
        var f=SandFront.get(l);
        long now=l.getGameTime();
        boolean stone=side!=0&&e.getPos().equals(SandField.flag(side));
        int target=cloth?6+side:wool?5:product==null?stone?side+2:side:-product.ordinal()-1;
        var last=taps.put(p,new Tap(target,p.isShiftKeyDown(),now));
        if(last!=null&&last.sneak==p.isShiftKeyDown()&&last.side==target&&now>=last.tick&&now-last.tick<5)return;
        var old=offers.remove(p);
        if(wool){SandArms.sell(p,f,now);return;}
        SandArms.cancelAsk(p);
        if(product!=null){SandArms.browse(p,product,now);return;}
        SandArms.cancelSale(p);
        if(f.locked()||f.batch()==null||f.remaining(now)<=0){p.sendSystemMessage(msg("invalid"));return;}
        if(f.phase()==Phase.TRUCE){
            if(!SandArms.claim(p,f,side,now)){
                p.sendSystemMessage(f.agreed()?msg("pact.done"):result(f.owner()));
                SandPact.learn(p,f,now);
            }
            return;
        }
        SandArms.cancelPay(p);
        var who=p.getUUID();
        var b=VoyageBook.get(l);
        if(f.phase()==Phase.WAR){
            if(cloth){
                if(!f.scene.active()||ReedGateDesk.occupied(p,b)||p.containerMenu!=p.inventoryMenu){
                    p.sendSystemMessage(Waystation.msg("coach.busy"));return;
                }
                if(!p.isShiftKeyDown()){
                    offers.put(p,new Offer(f.batch(),side,side,false,2,now));
                    p.sendSystemMessage(msg("flank.offer"));
                }else if(old!=null&&old.matches(f.batch(),side,side,false,2,now)){
                    p.sendSystemMessage(msg(f.reserve.flank(who,old.batch,side,now)?"flank.sent":"invalid"));
                }else p.sendSystemMessage(msg("look"));
            }else if(stone&&f.allegiance(who)<=0){
                if(WestTransfer.pledge(f,WestCampaign.get(l),who)!=0)p.sendSystemMessage(msg("pact.denied"));
                else SandPact.approach(p,f,b,side,now);
            }else if(stone&&f.reserve.sponsor(who,side)&&f.reserve.remaining(now)>0){
                if(!f.scene.active()||ReedGateDesk.occupied(p,b)||p.containerMenu!=p.inventoryMenu){
                    p.sendSystemMessage(Waystation.msg("coach.busy"));return;
                }
                // Do not reinterpret a pending pre-battle cancellation as
                // an early signal on the first tick of the fight.
                if(!p.isShiftKeyDown()||old!=null&&now-old.at<=360)p.sendSystemMessage(waiting(f,now));
                else p.sendSystemMessage(msg(f.reserve.release(who,f.batch(),side,now)?"reserve.sent":"invalid"));
            }else{
                p.sendSystemMessage(msg("war",f.alive(1),f.alive(2)));
                SurveyWalk.learn(p,SandIntel.flag(f.phase(),f.owner(),now));
            }
            return;
        }
        if(f.phase()!=Phase.STANDOFF||!f.scene.active()){
            p.sendSystemMessage(msg("invalid"));return;
        }
        int stance=f.allegiance(who);
        if(stance!=side&&WestTransfer.blocked(p,f,side))return;
        if(stance!=0&&Math.abs(stance)!=side){p.sendSystemMessage(msg("locked"));return;}
        int plan=stone&&stance==side&&f.reserve.eligible(b,who,side,now)?(f.reserve.side()==0?1:-1):0;
        if((stance!=side||plan!=0)&&(ReedGateDesk.occupied(p,b)||p.containerMenu!=p.inventoryMenu)){
            p.sendSystemMessage(Waystation.msg("coach.busy"));return;
        }
        // Two distinct input states stop a held use button from repeatedly
        // choosing the side or joining an encounter the visitor never saw.
        if(p.isShiftKeyDown()&&old!=null&&old.matches(f.batch(),side,stance,stone,plan,now)){
            if(plan!=0){
                boolean ok=f.reserve.propose(b,who,old.batch,side,now,plan>0);
                p.sendSystemMessage(msg(!ok?"invalid":plan>0?"reserve.accepted":"reserve.normal"));
                return;
            }
            boolean leave=stance==side;
            boolean ok=leave?f.withdraw(who):f.join(who,side);
            p.sendSystemMessage(!ok?msg("invalid"):leave?msg("neutral"):msg("stand",name(side)));
            if(ok&&!leave)WestTransfer.hint(p,f,WestCampaign.get(l));
            if(ok&&!leave&&f.reserve.eligible(b,who,side,now))p.sendSystemMessage(msg("reserve.hint"));
            return;
        }
        if(p.isShiftKeyDown()){p.sendSystemMessage(msg("look"));return;}
        offers.put(p,new Offer(f.batch(),side,stance,stone,plan,now));
        p.sendSystemMessage(muster(f,now));
        SurveyWalk.learn(p,SandIntel.flag(f.phase(),f.owner(),now));
        if(plan!=0){
            p.sendSystemMessage(plan>0?msg("reserve.offer",SandReserve.AUTO/20):msg("reserve.cancel"));
            return;
        }
        if(stance!=side)p.sendSystemMessage(msg("terms",SandWages.WIN,SandWages.OTHER));
        p.sendSystemMessage(msg(stance==side?"leave":"choose",name(side)));
    }
}
