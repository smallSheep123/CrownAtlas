package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** New survival trip, ordinary controls only. Purchases, contact and combat
 * all go through the same menus, aim and packets as a player. */
final class AtlasSmokeHunt implements AtlasSmokeRegional {
    private enum Step { SHOP,BUYER,QUOTE,BLADE,ARMED,LEAVE,WILD,ENTRY,ASK,DIRECTIONS,
                        TRACK,NEAR,PAUSE,RESUME,DUEL,RETURN,REPORT,REWARD,REPEAT,AGAIN,SAVE,LOGIN,PROOF,END,COMPANY }
    private static final String HUNTER="woodland/grey/hunter";
    private static final List<String> PHOTOS=List.of("regional_hunt_armed","regional_hunt_turn",
            "regional_hunt_trail","regional_hunt_shelter","regional_hunt_bench","regional_hunt_meal",
            "regional_hunt_scout","regional_hunt_fight","regional_hunt_ready","regional_hunt_done");
    private static final AABB WOODS=new AABB(82,66,-635,159,130,-563);
    private static final Vec3 POST=new Vec3(119.5,93,-597.5);
    // Ground surveyed in the saved shelter chunks. Cross below the birch,
    // walk along the short terrace, then round the south of the grey rocks.
    private static final double[][] TRACK={{71.5,-561.5},{79.5,-561.5},{81.5,-569.5},
            {89.5,-581.5},{99.5,-581.5},{104.5,-588.5},{117.5,-590.5}};
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeWild forest;
    private final AtlasSmokeCompany company;
    private final AtlasSmokeRiposte probe;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner,merchant,hunter,foe;
    private final Thread outbound;
    private volatile Step step=Step.SHOP;
    private volatile boolean entered,cleared,paid,logged,resumed;
    private volatile int enemy=-1;
    private AtlasSmokeFreeMarchSave midway,reload;
    private float healthAtExit;
    private int safeTicks;
    private Vec3 before;
    private double walked;
    private volatile int hits;
    private int bladeWear,encounters,missing,meals;
    private float lowest=20;
    private int age,point,slot,words;
    private boolean framed;
    AtlasSmokeHunt(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,null);
    }
    AtlasSmokeHunt(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeCompany company){
        this.company=company;
        probe=new AtlasSmokeRiposte(p,company==null?"hunt":"company");
        this.save=save;this.scratch=scratch;this.seed=seed;
        var level=p.serverLevel();
        outbound=level.getServer().getRunningThread();
        owner=p.getUUID();merchant=Wayfarer.stableId(level,"rye/merchant");
        hunter=Wayfarer.stableId(level,HUNTER);foe=WoodlandWatch.id(level,p);
        before=p.position();
        check(level.getDifficulty()==Difficulty.NORMAL&&p.getInventory().isEmpty()&&VoyageBook.get(level).coins(owner)==6&&
                !WoodlandWatch.cleared(p)&&!GreyHunter.paid(p),"not a new woodland journey");
        forest=new AtlasSmokeWild(p,GameType.SURVIVAL);
    }
    @Override public List<String> frames(){return company==null?PHOTOS:company.frames(PHOTOS);}
    private void next(Step s){age=0;step=s;}
    private static int arrows(ServerPlayer p){return p.getInventory().countItem(Items.ARROW);}
    private void encounter(ServerPlayer p){
        var level=p.serverLevel();
        boolean won=WoodlandWatch.cleared(p),given=GreyHunter.paid(p);
        check(!cleared||won,"victory lost");
        check((!paid||given)&&(!given||won)&&arrows(p)==(given?12:0),"wrong arrow grant "+arrows(p));
        if(given&&!paid){
            check(step==Step.REPORT||step==Step.REWARD,"unexpected delivery "+step);
            log("HUNT_DELIVERY arrows=12 actor="+hunter+" feet="+p.position());
            paid=true;
        }
        if(p.getZ()>-465)return;
        var alive=level.getEntitiesOfClass(RoadFighter.class,WOODS,f->f.raider()&&f.isAlive());
        check(alive.size()<=1&&(!won||alive.isEmpty()),"duplicate or revived outlaw");
        if(!alive.isEmpty()){
            var npc=alive.get(0);
            check(npc.getUUID().equals(foe)&&!npc.freelance(),"wrong woodland outlaw");
            if(enemy<0){
                check(!entered&&npc.distanceToSqr(POST)<16&&!p.hasLineOfSight(npc),
                        "outlaw appeared after contact or in sight "+p.position()+" / "+npc.position());
                enemy=npc.getId();encounters++;
                log("HUNT_POSTED beforeTalk=true hidden=true at="+npc.position()+" from="+p.position());
            }
            check(enemy==npc.getId(),"outlaw replaced while tracked");
            probe.watch(npc);
        }
        if(!cleared&&won){
            probe.finish();
            boolean aided=company!=null&&company.guardHit();
            check(step==Step.DUEL&&(hits>0||aided)&&p.getMainHandItem().is(Items.IRON_SWORD),"unearned victory");
            bladeWear=p.getMainHandItem().getDamageValue();
            check(bladeWear>0||aided,"no sword damage");
            log("HUNT_CLEAR hits="+hits+" wear="+bladeWear+" hp="+p.getHealth());
            cleared=true;
        }
        if(!won&&enemy>=0&&alive.isEmpty())check(step==Step.DUEL&&hits>0&&++missing<24,"outlaw left encounter");
        if(entered){
            var cake=level.getBlockState(new BlockPos(72,102,-570));
            check(cake.is(Blocks.CAKE)&&cake.getValue(CakeBlock.BITES)==1,"replaced shelter food");
            check(p.getInventory().countItem(Items.IRON_SWORD)==1&&p.getInventory().countItem(Items.BOW)==0&&
                    (!won||p.getMainHandItem().getDamageValue()==bladeWear),"changed weapon");
        }
    }
    // Observe the first live server ticks, including those under the loading
    // screen. A fresh entity id is normal. The outlaw's identity must persist.
    private void resume(ServerPlayer p){
        var l=p.serverLevel();
        if(l.getServer().getRunningThread()==outbound){
            if(!p.hasDisconnected()&&!p.isRemoved()){
                before=p.position();healthAtExit=p.getHealth();
            }
            return;
        }
        check(owner.equals(p.getUUID())&&p.isAlive()&&p.position().distanceToSqr(before)<.05&&
                p.distanceToSqr(POST)<36&&!WoodlandWatch.cleared(p)&&!GreyHunter.paid(p)&&
                p.getHealth()>=healthAtExit&&arrows(p)==0&&hits==0,"unsafe login at the grey stones "+p.position());
        var alive=l.getEntitiesOfClass(RoadFighter.class,WOODS,f->f.raider()&&f.isAlive());
        if(alive.isEmpty()&&safeTicks==0&&p.tickCount<160)return;
        check(alive.size()==1,"missing or duplicate outlaw on login "+alive.size());
        var npc=alive.get(0);
        check(npc.getUUID().equals(foe)&&npc.getHealth()==RoadFighter.HEALTH&&!npc.freelance()&&
                owner.equals(npc.owner())&&!npc.swinging&&npc.pose()!=cn.crownatlas.combat.Duelist.Pose.WINDUP&&
                !npc.isInWall()&&npc.position().subtract(p.position()).horizontalDistance()>=2.5,
                "unprotected or changed sentry "+npc.position());
        if(safeTicks==0)enemy=npc.getId();
        check(npc.getId()==enemy,"repeated woodland restore");
        if(++safeTicks==16){
            log("HUNT_RESUME same=true enemies=1 full=true safeTicks="+safeTicks+" hp="+p.getHealth()+
                    " post="+p.position().distanceTo(POST)+" gap="+p.distanceTo(npc)+" actor="+npc.getUUID());
            resumed=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        var s=step;
        if(s==Step.SAVE||s==Step.COMPANY&&company.saving())return;
        if((s==Step.PAUSE||s==Step.RESUME)&&!resumed){resume(p);return;}
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&p.isAlive()&&!p.isPassenger()&&!p.isInWaterOrBubble()&&!p.isInWall(),
                "ordinary survival interrupted "+p.position());
        double stride=p.position().subtract(before).horizontalDistance();
        check(stride<4,"travel discontinuity "+stride);walked+=stride;before=p.position();
        lowest=min(lowest,p.getHealth());
        var book=VoyageBook.get(p.serverLevel());
        check(!book.locked()&&!book.escorts.active(owner),"unexpected active order");
        if(company==null)check(!book.march.free.travelling(owner)&&
                book.coins(owner)==(p.getInventory().countItem(Items.IRON_SWORD)==0?6:2),"unexpected party or charge");
        else{
            company.sample(p,book,foe);
            if(s==Step.COMPANY){
                check(WoodlandWatch.cleared(p)&&GreyHunter.paid(p)&&arrows(p)==12&&
                        p.getMainHandItem().is(Items.IRON_SWORD)&&p.getMainHandItem().getDamageValue()==bladeWear,
                        "woodland proof or equipment changed on road to Birch");
                return;
            }
        }
        encounter(p);
        if(!entered){
            forest.sample(p);
            if(s==Step.ENTRY){
                forest.verify(p);
                check(enemy>=0&&p.serverLevel().getEntity(hunter) instanceof Wayfarer w&&w.identity().equals(HUNTER)&&
                        w.distanceToSqr(70.5,101,-568.5)<2,"missing hunter or posted outlaw");
                meals=p.getFoodData().getFoodLevel();
                entered=true;
            }
        }else if(!logged&&s==Step.LOGIN){
            check(paid&&cleared&&arrows(p)==12&&p.getMainHandItem().getDamageValue()==bladeWear,
                    "missing supplies before talking again");
            log("HUNT_REJOIN arrows=12 silver=2 wear="+bladeWear+" feet="+p.position());
            logged=true;
        }
    }
    private boolean move(Minecraft mc,double x,double z){
        boolean arrived=walk.go(mc,x,z,.22);
        var p=mc.player;
        if(mc.options.keyUp.isDown()&&p.onGround()&&p.horizontalCollision)mc.options.keyJump.setDown(true);
        return arrived&&p.onGround()&&p.getDeltaMovement().horizontalDistance()<.012;
    }
    private static Wayfarer find(Minecraft mc,UUID id){
        for(var a:mc.level.entitiesForRendering())if(a instanceof Wayfarer w&&w.getUUID().equals(id))return w;
        return null;
    }
    private boolean talk(Minecraft mc,UUID id){
        var w=find(mc,id);var p=mc.player;
        if(w==null||mc.screen!=null||!p.onGround()||p.distanceToSqr(w)>16||
                !walk.face(mc,w.getX(),w.getY()+1.21,w.getZ())||
                !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return false;
        check(p.hasLineOfSight(w)&&mc.gameMode.interact(p,w,InteractionHand.MAIN_HAND).consumesAction(),"interaction refused");
        return true;
    }
    static void press(net.minecraft.client.gui.screens.Screen ui,Button b){
        check(b!=null&&b.active&&b.visible,"missing shop option");
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(ui.getChildAt(x,y).orElse(null)==b&&ui.mouseClicked(x,y,0),"hidden shop option");
        ui.mouseReleased(x,y,0);
    }
    private boolean line(Minecraft mc,BiPredicate<Minecraft,String> photo,String suffix,int picture){
        if(age<16||!(mc.screen instanceof TravellerClient.Conversation ui))return false;
        var w=find(mc,hunter);var speech=ui.spoken();var key="journey.crownatlas.hunt."+suffix;
        check(w!=null&&ui.talkingTo(w)&&speech.getContents() instanceof TranslatableContents text&&
                text.getKey().equals(key)&&I18n.exists(key)&&!speech.getString().isBlank(),"wrong hunter reply "+speech);
        if(picture>=0&&!photo.test(mc,PHOTOS.get(picture)))return false;
        int count=mc.player.getInventory().countItem(Items.ARROW);
        check(count==(suffix.equals("scout")?0:12),"wrong client arrow count "+count);
        log("HUNT_REPLY number="+(++words)+" key="+key+" arrows="+count+" actor="+w.getUUID());
        ui.onClose();return true;
    }
    private RoadFighter target(Minecraft mc){
        return mc.level.getEntity(enemy) instanceof RoadFighter f&&f.isAlive()&&f.getUUID().equals(foe)&&
                f.raider()&&mc.player.hasLineOfSight(f)?f:null;
    }
    private void duel(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(cleared){
            check(framed,"missing duel picture");
            point=TRACK.length-1;next(Step.RETURN);return;
        }
        var f=target(mc);var p=mc.player;
        if(f==null){
            if(hits==0)move(mc,117.5,-590.5);
            return;
        }
        double gap=p.distanceTo(f);
        if(gap>3.06){
            walk.go(mc,f.getX(),f.getZ(),1.85);
            mc.options.keyJump.setDown(p.horizontalCollision&&p.onGround());
        }else{
            walk.face(mc,f.getX(),f.getEyeY()-.34,f.getZ());
            if(p.getAttackStrengthScale(.5f)>=.97f&&mc.hitResult instanceof EntityHitResult h&&h.getEntity()==f){
                hits++;mc.gameMode.attack(p,f);p.swing(InteractionHand.MAIN_HAND);
            }
            if(gap>2.8)mc.options.keyUp.setDown(true);
            if(gap<2.28)mc.options.keyDown.setDown(true);
        }
        if(!framed&&gap<6&&p.getLookAngle().dot(f.getEyePosition().subtract(p.getEyePosition()).normalize())>.85)
            framed=photo.test(mc,PHOTOS.get(7));
        if(age%50==0)log("HUNT_DUEL distance="+gap+" target="+f.getHealth()+" hp="+p.getHealth()+" hits="+hits);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.COMPANY)return company.drive(mc,photo,save,scratch,seed);
        if(step==Step.PAUSE){
            if(midway.rejoin(mc))next(Step.RESUME);
            return false;
        }
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next(Step.LOGIN);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        if(step==Step.WILD){
            if(forest.drive(mc,(game,key)->photo.test(game,key.replace("regional_wild_","regional_hunt_"))))
                next(Step.ENTRY);
            return false;
        }
        walk.stop(mc);mc.options.keyDown.setDown(false);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        if(++age>880||age%200==0){
            String where="hunt step="+step+" node="+point+" feet="+p.position()+" hit="+mc.hitResult+
                    " screen="+mc.screen+" cleared="+cleared+" paid="+paid+" enemy="+enemy;
            if(age>880)throw new IllegalStateException(where);
            log("HUNT_STEP "+where);
        }
        var ui=mc.screen instanceof EscortClient.Panel panel?panel:null;
        switch(step){
            case SHOP->{if(move(mc,2.34,47.35))next(Step.BUYER);}
            case BUYER->{if(talk(mc,merchant))next(Step.QUOTE);}
            case QUOTE->{
                if(ui==null||age<8)break;
                check(ui.offer.place()==EscortLedger.Place.FARM&&merchant.equals(ui.offer.npc()),
                        "not Martin's offer");
                if(company!=null&&ui.offer.team().count()==0){
                    check(ui.offer.cash()==6,"missing initial silver");
                    press(ui,ui.button(EscortLedger.Act.HIRE,0));age=0;break;
                }
                check(ui.offer.cash()==(company==null?6:5),"unexpected cost before buying sword");
                for(var child:ui.children())if(child instanceof Button b&&b.getMessage().equals(RoadKit.msg("open"))){
                    press(ui,b);next(Step.BLADE);break;
                }
            }
            case BLADE->{
                if(ui!=null&&age>=8){press(ui,ui.button(EscortLedger.Act.WEAPON,0));next(Step.ARMED);}
            }
            case ARMED->{
                if(ui==null||age<10||ui.offer.cash()!=(company==null?2:1)||p.getInventory().countItem(Items.IRON_SWORD)!=1)break;
                while(slot<9&&!p.getInventory().getItem(slot).is(Items.IRON_SWORD))slot++;
                check(slot<9&&ui.offer.team().count()==(company==null?0:1),"wrong kit or party");
                if(photo.test(mc,PHOTOS.get(0))){ui.onClose();next(Step.LEAVE);}
            }
            case LEAVE->{
                if(!p.getMainHandItem().is(Items.IRON_SWORD)){
                    if(age%15==1)KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
                }else if(company==null?mc.screen==null:company.summon(mc,age))next(Step.WILD);
            }
            case ENTRY->{if(entered&&age>10)next(Step.ASK);}
            case ASK->{if(talk(mc,hunter))next(Step.DIRECTIONS);}
            case DIRECTIONS->{if(line(mc,photo,"scout",6))next(Step.TRACK);}
            case TRACK->{
                var f=target(mc);
                if(f!=null&&p.distanceToSqr(f)<144){next(company==null?Step.NEAR:Step.DUEL);break;}
                if(point<TRACK.length){
                    var t=TRACK[point];
                    if(move(mc,t[0],t[1])){
                        log("HUNT_WALK node="+point+" feet="+p.position()+" food="+p.getFoodData().getFoodLevel());
                        point++;
                    }
                }else if(f!=null)next(company==null?Step.NEAR:Step.DUEL);
            }
            case NEAR->{
                // Round the south face and stop in sight, before the first cut.
                if(!walk.go(mc,117.65,-594.1,.48)){
                    if(mc.options.keyUp.isDown())mc.options.keySprint.setDown(true);
                    break;
                }
                if(!p.onGround()||p.getDeltaMovement().horizontalDistance()>=.012)break;
                var f=target(mc);
                check(f!=null&&f.getHealth()==RoadFighter.HEALTH&&hits==0&&
                        p.distanceToSqr(POST)>=9&&p.distanceToSqr(POST)<18,"outlaw not posted before logout");
                log("HUNT_PAUSE feet="+p.position()+" post="+p.position().distanceTo(POST)+
                        " gap="+p.distanceTo(f)+" actor="+f.getUUID());
                midway=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.GREY_POST);
                next(Step.PAUSE);
            }
            case RESUME->{if(resumed&&target(mc)!=null)next(Step.DUEL);}
            case DUEL->duel(mc,photo);
            case RETURN->{
                if(point>=0){
                    var t=TRACK[point];
                    if(move(mc,t[0],t[1])){
                        log("HUNT_BACK node="+point+" feet="+p.position());
                        point--;
                    }
                }else if(move(mc,71.5,-570.5))next(Step.REPORT);
            }
            case REPORT->{if(age>10&&talk(mc,hunter))next(Step.REWARD);}
            case REWARD->{if(paid&&line(mc,photo,"ready",8))next(Step.REPEAT);}
            case REPEAT->{if(age>28&&talk(mc,hunter))next(Step.AGAIN);}
            case AGAIN->{
                if(company!=null){
                    if(line(mc,photo,"done",9))next(Step.COMPANY);
                    break;
                }
                if(!line(mc,photo,"done",-1))break;
                reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);next(Step.SAVE);
            }
            case LOGIN->{if(logged&&age>24&&talk(mc,hunter))next(Step.PROOF);}
            case PROOF->{if(line(mc,photo,"done",9))next(Step.END);}
            case END->{return age>=26&&mc.screen==null;}
            default->throw new IllegalStateException("unexpected woodland step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();
        if(company!=null){
            check(step==Step.COMPANY&&entered&&encounters==1&&framed&&words==3&&cleared&&paid&&
                    WoodlandWatch.cleared(p)&&GreyHunter.paid(p)&&arrows(p)==12&&walked>1180&&
                    l.getEntity(foe)==null&&RoadCamp.get(l).count()==3,"incomplete company hunt "+walked);
            company.verify(p,walked,hits);
            return;
        }
        check(step==Step.END&&entered&&encounters==1&&midway.done()&&resumed&&safeTicks==16&&
                hits>=2&&framed&&words==4&&
                cleared&&paid&&logged&&reload.done()&&WoodlandWatch.cleared(p)&&GreyHunter.paid(p)&&
                arrows(p)==12&&p.getMainHandItem().is(Items.IRON_SWORD)&&p.getMainHandItem().getDamageValue()==bladeWear&&
                l.getEntity(foe)==null&&l.getEntity(hunter) instanceof Wayfarer h&&HUNTER.equals(h.identity())&&
                p.distanceToSqr(h)<16&&p.onGround()&&p.isAlive()&&walked>845&&VoyageBook.get(l).coins(owner)==2&&
                RoadCamp.get(l).count()==3,"incomplete hunter proof "+walked);
        log("REGIONAL_HUNT_OK marks=8 lamps=3 enemies=1 arrows=12 silver=2 repeat=true rejoin=true"+
                " hits="+hits+" wear="+bladeWear+" lowest="+lowest+" walked="+walked+
                " fed="+meals+" hunger="+p.getFoodData().getFoodLevel()+" actor="+hunter);
    }
}
