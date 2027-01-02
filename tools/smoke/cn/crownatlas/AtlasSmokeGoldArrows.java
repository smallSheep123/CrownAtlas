package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;

/** The optional stop between the real horse purchase and the first ride.
 * Leave the last silver unspent once, then ask the same driver again. */
final class AtlasSmokeGoldArrows implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_sheaf_arrows_quote","regional_sheaf_arrows_paid");
    private static final String DRIVER=Waystation.id(123,134);
    private enum Step { WALK, ASK, CANCEL, AGAIN, PRICE, CONFIRM, PAID, CHECK, EMPTY, RETURN, DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.WALK;
    private volatile Vec3 start;
    private volatile boolean cancelled,paid;
    private Vec3 last;
    private UUID owner,horse;
    private int age,driver;
    private long oldToken;
    @Override public List<String> frames(){return SHOTS;}
    @Override public void sample(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        if(start==null){
            owner=p.getUUID();horse=b.mounts.owned(owner);last=p.position();
            check(horse!=null&&b.coins(owner)==1&&p.getInventory().isEmpty()&&RoadLoad.read(p,b).grams()==0,
                    "expected the unspent horse receipt");
            start=last;
        }
        var now=step;
        check(p.isAlive()&&!p.isPassenger()&&owner.equals(p.getUUID())&&horse.equals(b.mounts.owned(owner))&&
                p.position().distanceToSqr(start)<100&&p.position().subtract(last).horizontalDistance()<1.2&&
                p.getMainHandItem().isEmpty()&&!b.locked()&&RoadLoad.parcels(b,owner)==0,
                "lost horse, hand, or walked past driver "+p.position());
        last=p.position();
        int grams=RoadLoad.read(p,b).grams();
        if(b.coins(owner)==1){
            check(!paid&&p.getInventory().isEmpty()&&grams==0,"unpaid arrows");
            if(now==Step.AGAIN)cancelled=true;
            return;
        }
        var stack=p.getInventory().getItem(0);
        check(cancelled&&now.ordinal()>=Step.PAID.ordinal()&&b.coins(owner)==0&&stack.is(Items.ARROW)&&
                !stack.hasTag()&&stack.getCount()==12&&p.getInventory().countItem(Items.ARROW)==12&&
                RoadLoadItems.stack(stack)==600&&grams==600,"wrong bundle, weight or silver "+now+" "+stack+" "+grams);
        if(!paid)log("GOLD_ARROWS_PAID driver="+DRIVER+" silver=0 cost=1 arrows=12 grams=600 horse="+horse);
        paid=true;
    }
    private void next(Step s){age=0;step=s;}
    private void inspect(WaystationClient.Desk ui,boolean confirmation,int coins){
        var d=ui.offer;var a=ui.arrowButton();
        check(d.from()==123&&d.to()==134&&d.cash()==coins&&d.actor()==driver&&d.npc().equals(ui.actor.getUUID())&&
                ui.actor.identity().equals(DRIVER)&&!d.busy()&&ui.parcelButton()==null&&ui.map()!=null&&
                ui.newsButton()!=null&&ui.newsButton().active&&ui.ride()!=null&&!ui.ride().active&&
                a!=null&&a.visible&&a.active==(coins>0)&&a.getX()>ui.ride().getX()+ui.ride().getWidth()&&
                a.getMessage().getContents() instanceof TranslatableContents t&&
                t.getKey().equals("journey.crownatlas.goldArrows."+(confirmation?"confirm":"ask"))&&
                t.getArgs().length==1&&String.valueOf(t.getArgs()[0]).equals(confirmation?"1":"12"),
                "wrong East Post quote "+d);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        if(p==null||start==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        check(++age<350,"arrow stop stalled "+step+" feet="+p.position()+" hit="+mc.hitResult+" screen="+mc.screen);
        var ui=age>9&&mc.screen instanceof WaystationClient.Desk d?d:null;
        switch(step){
            case WALK,AGAIN,CHECK->{
                if(mc.screen!=null||age<15||step==Step.AGAIN&&!cancelled)break;
                // Slot zero takes the bundle. Keep the main hand empty for
                // talking again, mounting, and handing over at West Pass.
                if(p.getInventory().selected!=8){
                    if(age%10==5)KeyMapping.click(mc.options.keyHotbarSlots[8].getKey());
                    break;
                }
                var w=AtlasSmokeMarchRide.approach(mc,walk,DRIVER);
                if(w==null)break;
                if(step==Step.WALK)driver=w.getId();
                else check(driver==w.getId(),"different coachman");
                next(step==Step.WALK?Step.ASK:step==Step.AGAIN?Step.PRICE:Step.EMPTY);
            }
            case ASK,PRICE->{
                if(ui==null)break;
                inspect(ui,false,1);
                if(step==Step.ASK)oldToken=ui.offer.token();
                else check(ui.offer.token()!=oldToken,"cancelled quote reused");
                press(ui,ui.arrowButton());
                next(step==Step.ASK?Step.CANCEL:Step.CONFIRM);
            }
            case CANCEL->{
                if(ui==null)break;
                inspect(ui,true,1);
                ui.onClose();next(Step.AGAIN);
            }
            case CONFIRM->{
                if(ui==null)break;
                inspect(ui,true,1);
                if(!photo.test(mc,SHOTS.get(0)))break;
                log("GOLD_ARROWS_QUOTE driver="+DRIVER+" silver=1 arrows=0 grams=0 cancelled=true refreshed=true");
                next(Step.PAID);press(ui,ui.arrowButton());
            }
            case PAID->{
                if(paid&&mc.screen==null&&age>=12&&p.getInventory().countItem(Items.ARROW)==12&&
                        photo.test(mc,SHOTS.get(1)))next(Step.CHECK);
            }
            case EMPTY->{
                if(ui==null)break;
                inspect(ui,false,0);ui.onClose();next(Step.RETURN);
            }
            case RETURN->{if(walk.go(mc,start.x,start.z,.35)&&p.onGround())next(Step.DONE);}
            case DONE->{return mc.screen==null&&age>=9&&p.getMainHandItem().isEmpty();}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        sample(p);
        check(step==Step.DONE&&cancelled&&paid&&p.onGround()&&p.position().distanceToSqr(start)<1,
                "did not return to saddle "+p.position());
        log("GOLD_ARROWS_OK driver="+DRIVER+" silver=0 arrows=12 grams=600 emptyHand=true repeat=false fixture=false");
    }
}
