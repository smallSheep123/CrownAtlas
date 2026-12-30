package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.CompanionPact.Choice.*;
import static cn.crownatlas.EscortLedger.Act.*;

/** Extend the real hunter walk with one paid guard and one voluntary meeting.
 * No actor, progress, input result, time, wallet or player location is injected. */
final class AtlasSmokeCompany {
    private enum Leg { TRAIL,ROAD,ROSTER,STAND,GATE,LOOK,INN,GREET,INVITE,LEAVE,WALK,TURN,SAVE,
        RETURN,BEARING,FAREWELL,PART,WAIT,REVISIT,AGAIN,UNTRACKED,END }
    private static final List<String> EXTRA=List.of("regional_company_roster","regional_company_invite",
            "regional_company_walking","regional_company_bearing","regional_company_part","regional_company_again");
    private static final List<Routes.Point> ROAD=RegionalRoads.at(0,Routes.N).line().stream()
            .dropWhile(p->p.z()>-481).takeWhile(p->p.z()>-750).toList();
    private static final double[][] EXIT={{71.5,-562.5},{68.5,-558.5}};
    private final UUID owner,guest,guard;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Leg leg=Leg.TRAIL;
    private volatile boolean following,ready,contact,hit,joined,parted,returned;
    private volatile int gathered;
    private volatile Vec3 traveller,guardAt;
    private int actor=-1,reforms,samples;
    private float hp;
    private double together;
    private Vec3 previous;
    private int age,index;
    private boolean ordered;
    private String bearing;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeCompany(ServerPlayer p){
        owner=p.getUUID();
        guest=Wayfarer.stableId(p.serverLevel(),Companion.ID);
        guard=RoadFighter.id(p.serverLevel(),new FreeMarchRoster.Hire(owner,0,1).walkId(),0);
        check(Companion.get(p.serverLevel()).pact().equals(CompanionPact.FREE)&&
                VoyageBook.get(p.serverLevel()).escorts.live(owner)==null,"not a fresh meeting");
    }
    List<String> frames(List<String> hunt){
        var all=new ArrayList<>(hunt);
        all.addAll(EXTRA);
        return List.copyOf(all);
    }
    boolean saving(){return leg==Leg.SAVE;}
    boolean guardHit(){return hit;}
    private static void k(Minecraft mc,int age){
        if(mc.screen==null&&age%16==1)KeyMapping.click(EscortClient.PARTY.getKey());
    }
    boolean summon(Minecraft mc,int age){
        if(!ordered)k(mc,age);
        if(mc.screen instanceof EscortClient.Panel ui){
            check(ui.offer.team().count()==1&&ui.offer.cash()==1,"wrong K roster");
            if(!ordered){
                check(!ui.offer.following(),"party summoned without request");
                ordered=true;
                AtlasSmokeHunt.press(ui,ui.button(FOLLOW,0));
            }else if(ui.offer.following()&&following)ui.onClose();
        }
        return ordered&&following&&mc.screen==null;
    }

    void sample(ServerPlayer p,VoyageBook book,UUID foe){
        var l=p.serverLevel();
        var c=book.escorts.live(owner);
        int count=c==null?0:c.count();
        int swords=p.getInventory().countItem(Items.IRON_SWORD);
        check(count<=1&&swords<=1&&book.coins(owner)==6-count-4*swords,"unexpected purse");
        if(count==0){
            check(!ready&&swords==0,"lost hire");
            return;
        }
        check(c.dead==0&&c.issue[0]==1&&c.hp[0]>0&&c.trips[0]==0&&c.delivered==0,"lost or promoted hire");
        hp=c.hp[0];
        var free=book.march.free;
        following=free.travelling(owner);gathered=free.gathered(p);
        if(l.getEntity(guard) instanceof RoadFighter f){
            check(following&&free.present()==1&&f.isAlive()&&f.freelance()&&!f.raider()&&owner.equals(f.owner())&&
                    f.getHealth()==hp&&f.slot()==0&&!f.isInWall(),"stale or obstructed hire");
            if(f.getId()!=actor){
                if(actor!=-1)reforms++;
                actor=f.getId();ready=true;
                log("COMPANY_GUARD actor="+guard+" body="+actor+" at="+f.position()+" leader="+p.position());
            }else check(f.position().subtract(guardAt).horizontalDistance()<.75,"guard jumped");
            guardAt=f.position();samples++;
            if(l.getEntity(foe) instanceof RoadFighter r){
                if(free.fighting(p)&&f.distanceToSqr(r)<=121&&gathered==1)contact=true;
                if(r.getLastHurtByMob()==f&&r.getHealth()<RoadFighter.HEALTH)hit=true;
            }
        }else check(free.present()==0,"different guard on the roster");
        if(leg.ordinal()<Leg.GATE.ordinal())return;
        check(contact&&!following&&free.present()==0,"guard absent at contact or still summoned");
        var data=Companion.get(l);
        var pact=data.pact();
        check(!data.locked()&&pact.revision()<=2,"invalid meeting data");
        if(pact.revision()==1){
            check(owner.equals(pact.owner())&&!parted,"changed traveller owner");
            if(!joined)log("COMPANY_JOIN actor="+guest+" at="+p.position());
            joined=true;
        }else if(pact.revision()==2){
            check(joined&&returned,"parted before login");
            if(!parted)log("COMPANY_PART actor="+guest+" at="+p.position());
            parted=true;
        }else check(!joined,"lost agreement");
        if(l.getEntity(guest) instanceof Wayfarer w){
            check(data.present(w)&&w.identity().equals(Companion.ID)&&!w.isInWall(),"wrong traveller");
            if(previous!=null){
                var delta=w.position().subtract(previous);
                check(delta.horizontalDistance()<.7&&Math.abs(delta.y)<=1.15,"traveller jumped "+delta);
                if(joined&&!parted)together+=delta.horizontalDistance();
            }
            previous=traveller=w.position();
            if(leg==Leg.RETURN&&!returned){
                check(joined&&pact.revision()==1&&p.distanceToSqr(w)<25,"lost meeting on login");
                returned=true;
                log("COMPANY_REJOIN actor="+guest+" at="+w.position()+" leader="+p.position());
            }
        }
    }
    private void next(Leg to){age=index=0;leg=to;}
    private boolean move(Minecraft mc,double x,double z){
        boolean arrived=walk.go(mc,x,z,.32);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return arrived&&mc.player.onGround();
    }
    private boolean leave(Minecraft mc){
        if(index<EXIT.length){
            if(move(mc,EXIT[index][0],EXIT[index][1]))index++;
            return false;
        }
        var marks=AtlasSmokeWild.blazes();
        int i=marks.size()-1-(index-EXIT.length);
        if(i<0)return move(mc,-4.5,-480.5);
        var b=marks.get(i);
        if(move(mc,b.x(),b.z()))index++;
        return false;
    }
    private Wayfarer find(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&guest.equals(w.getUUID()))return w;
        return null;
    }
    private boolean face(Minecraft mc,Wayfarer w){
        return w!=null&&walk.face(mc,w.getX(),w.getY()+1.21,w.getZ());
    }
    private boolean talk(Minecraft mc,Wayfarer w){
        var p=mc.player;
        if(w==null||mc.screen!=null||!p.onGround())return false;
        if(p.distanceToSqr(w)>2.95*2.95){walk.go(mc,w.getX(),w.getZ(),2.5);return false;}
        if(p.getDeltaMovement().horizontalDistance()>.008||!face(mc,w)||!p.hasLineOfSight(w)||
                !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return false;
        check(mc.gameMode.interact(p,w,InteractionHand.MAIN_HAND).consumesAction(),"meeting refused");
        return true;
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo,Path save,String scratch,long seed){
        if(saving()){
            if(reload.rejoin(mc))next(Leg.RETURN);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);
        mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);mc.options.keyDown.setDown(false);
        if(++age%200==0){
            log("COMPANY_WALK leg="+leg+" node="+index+" feet="+p.position()+" guard="+guardAt+
                    " gathered="+gathered+" guest="+traveller+" screen="+mc.screen+" hit="+mc.hitResult);
            check(age<(leg==Leg.ROAD||leg==Leg.TRAIL?2200:1000),"company timeout "+leg);
        }
        var w=find(mc);
        switch(leg){
            case TRAIL->{if(leave(mc))next(Leg.ROAD);}
            case ROAD->{
                if(index<ROAD.size()){
                    var pt=ROAD.get(index);
                    if(move(mc,pt.x()+.5,pt.z()+.5))index++;
                }else if(gathered==1&&contact)next(Leg.ROSTER);
            }
            case ROSTER->{
                k(mc,age);
                if(!(mc.screen instanceof EscortClient.Panel ui)||age<12)break;
                check(ui.offer.following()&&ui.offer.team().count()==1&&ui.offer.team().hp[0]==hp,"wrong returning hire");
                if(photo.test(mc,EXTRA.get(0))){
                    AtlasSmokeHunt.press(ui,ui.button(STAND_DOWN,0));next(Leg.STAND);
                }
            }
            case STAND->{
                if(following||age<12)break;
                if(mc.screen instanceof EscortClient.Panel ui&&!ui.offer.following())ui.onClose();
                if(mc.screen==null)next(Leg.GATE);
            }
            case GATE->{if(move(mc,-87.5,-752.5))next(Leg.LOOK);}
            case LOOK->{
                // Turning back to look down the road gives the inn time to populate out of sight.
                if(walk.face(mc,-87.5,p.getEyeY(),-735)&&w!=null&&age>28)next(Leg.INN);
            }
            case INN->{
                if(index==0){if(move(mc,-87.5,-784.5))index++;}
                else if(move(mc,-83.5,-786.3))next(Leg.GREET);
            }
            case GREET->{if(talk(mc,w))next(Leg.INVITE);}
            case INVITE,PART,AGAIN->{
                if(!(mc.screen instanceof CompanionClient ui)||age<16)break;
                check(guest.equals(ui.offer.npc())&&ui.offer.choice()==(leg==Leg.PART?PART:INVITE),
                        "incorrect meeting choice "+ui.offer.choice());
                if(!photo.test(mc,EXTRA.get(leg==Leg.INVITE?1:leg==Leg.PART?4:5)))break;
                AtlasSmokeHunt.press(ui,leg==Leg.AGAIN?ui.cancel:ui.confirm);
                next(leg==Leg.INVITE?Leg.LEAVE:leg==Leg.PART?Leg.WAIT:Leg.UNTRACKED);
            }
            case LEAVE->{if(joined&&age>16&&mc.screen==null)next(Leg.WALK);}
            case WALK->{if(move(mc,-83.5,-777.5))next(Leg.TURN);}
            case TURN->{
                if(age<36||!face(mc,w)||p.distanceToSqr(w)>25||!photo.test(mc,EXTRA.get(2)))break;
                reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);
                next(Leg.SAVE);
            }
            case RETURN->{if(returned&&age>20&&w!=null)next(Leg.BEARING);}
            case BEARING,UNTRACKED->{
                if(age<14)break;
                k(mc,age);
                if(!(mc.screen instanceof EscortClient.Panel ui)||age<27)break;
                check(ui.offer.place()==EscortLedger.Place.FIELD&&!ui.offer.following()&&
                        ui.offer.team().count()==1&&ui.offer.cash()==1,"wrong travel ledger");
                var note=ui.offer.message();
                String key=note!=null&&note.getContents() instanceof TranslatableContents t?t.getKey():"";
                if(leg==Leg.UNTRACKED){
                    check(parted&&!key.startsWith("journey.crownatlas.companion."),"still tracking after farewell");
                    log("COMPANY_UNTRACKED parted=true");
                    ui.onClose();next(Leg.END);break;
                }
                var expected=CompanionBearing.note(p.position(),traveller,false);
                check((key.equals("journey.crownatlas.companion.near")||key.equals("journey.crownatlas.companion.far")||
                        key.equals("journey.crownatlas.companion.level"))&&I18n.exists(key)&&expected!=null&&
                        !note.getString().isBlank()&&note.getString().equals(expected.getString()),
                        "missing or inaccurate companion bearing after login "+note+" expected "+expected);
                if(!photo.test(mc,EXTRA.get(3)))break;
                bearing=key;
                log("COMPANY_BEARING key="+bearing+" distance="+p.position().distanceTo(traveller));
                ui.onClose();next(Leg.FAREWELL);
            }
            case FAREWELL->{if(age>12&&talk(mc,w))next(Leg.PART);}
            case WAIT->{if(parted&&age>30&&mc.screen==null)next(Leg.REVISIT);}
            case REVISIT->{if(talk(mc,w))next(Leg.AGAIN);}
            case END->{return age>=36&&mc.screen==null;}
            default->throw new IllegalStateException("unexpected step "+leg);
        }
        return false;
    }
    void verify(ServerPlayer p,double walked,int hits){
        var l=p.serverLevel();
        check(leg==Leg.END&&samples>500&&ready&&contact&&hp>0&&gathered==0&&
                joined&&parted&&returned&&reload.done()&&together>=5&&bearing!=null&&
                Companion.get(l).pact().equals(new CompanionPact(null,2))&&
                l.getEntity(guest) instanceof Wayfarer w&&w.isAlive()&&!w.busy()&&p.distanceToSqr(w)<=25&&
                VoyageBook.get(l).coins(owner)==1,"incomplete company proof, traveller walked "+together);
        log("REGIONAL_COMPANY_OK hires=1 enemies=1 arrows=12 silver=1 rejoin=true parted=true"+
                " guard="+guard+" hp="+hp+" samples="+samples+" reforms="+reforms+" guardHit="+hit+
                " swings="+hits+" walked="+walked+" guest="+guest+" together="+together);
    }
}
