package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeFreight.*;
import static cn.crownatlas.Freight.*;
import static cn.crownatlas.Freight.Cord.*;
import static cn.crownatlas.Freight.Good.*;
import static cn.crownatlas.FreightClient.name;
import static cn.crownatlas.SailOrder.*;

/** Optional second visit, after the successful sale at Twinmast. All
 * orders come from the actual conversation, keyboard or ship panel. */
final class AtlasSmokeReturnCargo {
    private enum Step { FIND, ASK, GREEN_CORD, BUY_WICK, BLUE_CORD, BUY_CANDLES, PAIR, LEAVE,
        BOARD, ROUTE, LIMIT, TICKET, CHARGED, WALK, REOPEN, CANCEL_TICKET, REFUND, SHOULDERS, END }
    private final AtlasSmokeWharf desk=AtlasSmokeWharf.twin();
    private final AtlasSmokeParcelWalk walk=new AtlasSmokeParcelWalk();
    private volatile Step step=Step.FIND;
    private volatile UUID hull;
    private volatile int signed,refunded,disabled;
    private int age,shots;
    private long wick,candles;
    private int singles,doubles,samples,above;
    private void next(Step s){age=0;step=s;}
    private static boolean pair(int mark){
        return kind(mark,0)==WICK&&cord(mark,0)==GREEN&&kind(mark,1)==CANDLES&&cord(mark,1)==BLUE;
    }
    private static boolean worn(Minecraft mc){
        int bill=FreightClient.receipt(mc.player);
        return pair(FreightClient.carried(mc.player))&&note(bill,0)==5&&note(bill,1)==5;
    }

    void sample(ServerPlayer p){
        var level=p.serverLevel();
        var b=VoyageBook.get(level);
        var who=p.getUUID();
        var v=b.contract(who);
        var lots=b.market().pack(who);
        long cash=b.coins(who);
        check(!b.locked()&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().flying&&!p.isInWaterOrBubble(),
                "invalid Twinmast buyer");
        if(++samples==1){
            check(cash==16&&lots.isEmpty()&&v==null&&p.onGround(),"missing original salt proceeds");
            log("PAIR_BEGIN player="+p.position()+" coins="+cash);
        }
        desk.observe(p);
        check(lots.size()<=2&&lots.size()>=(candles!=0?2:wick!=0?1:0),"parcel count regressed");
        if(!lots.isEmpty()){
            var first=lots.get(0);
            if(wick==0)wick=first.serial();
            check(first.serial()==wick&&first.good()==WICK&&first.cord()==GREEN&&first.rumour()==5,
                    "changed green wick lot");
            if(lots.size()==1)singles++;
            else{
                var other=lots.get(1);
                if(candles==0)candles=other.serial();
                check(candles!=wick&&other.serial()==candles&&other.good()==CANDLES&&
                        other.cord()==BLUE&&other.rumour()==5,"changed blue candle lot");
                doubles++;
            }
        }
        int mark=stamp(lots);
        UUID id=hull;
        if(v==null){
            check(cash==16-2L*lots.size()&&b.onFoot(who)==mark,"unaccounted cargo or purchase price");
            if(id!=null){
                check(level.getEntity(id) instanceof Windship ship&&ship.aboard(p)&&
                        ship.parcelMask()==0&&ship.cargo()==0&&b.find(id)!=null&&b.find(id).free(),
                        "stranded or duplicate parcels");
                if(signed>0){
                    check(step.ordinal()>=Step.CANCEL_TICKET.ordinal(),"unsigned before refund");
                    refunded++;
                }else if(step==Step.TICKET)disabled++;
            }
        }else{
            check(refunded==0&&id!=null&&id.equals(v.id)&&v.job==ShipRecord.Job.PASSAGE&&
                    v.stage==ShipRecord.Stage.SIGNED&&v.port()==7&&v.course.to()==6&&v.load==0&&
                    step.ordinal()>=Step.TICKET.ordinal()&&disabled>=4,"wrong or premature employment");
            check(cash==9&&lots.size()==2&&b.onFoot(who)==0&&b.hold(v)==mark&&
                    level.getEntity(id) instanceof Windship,"not a paid passenger");
            var ship=(Windship)level.getEntity(id);
            check(ship.aboard(p)&&ship.mooring()&&ship.parcels()==mark&&ship.parcelMask()==3&&
                    ship.cargo()==0,"both personal parcels must be on the same hull");
            if(walk.server(p,ship))above++;
            signed++;
        }
    }
    private static void disabled(Minecraft mc,SailOrder role){
        String label=SailText.action(role).getString();
        for(var widget:mc.screen.children())if(widget instanceof TravellerClient.Reply b&&b.visible&&
                b.getMessage().getString().equals(label)){
            check(!b.active,"crew job still offered with two parcels "+role);
            if(role==HAND){
                int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
                check(!mc.screen.mouseClicked(x,y,0),"disabled crew action consumed the click");
                mc.screen.mouseReleased(x,y,0);
            }
            return;
        }
        throw new IllegalStateException("crew button missing "+role);
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> photo,String key){
        if(!photo.test(mc,"pair_"+key))return false;
        shots++;return true;
    }
    private static boolean receipt(String key,long before,long after){
        var r=SailClient.receipt();
        return r!=null&&r.key().equals(key)&&r.before()==before&&r.after()==after;
    }
    private Windship ship(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&w.aboard(mc.player)&&
                w.mooring()&&(hull==null||hull.equals(w.getUUID())))return w;
        throw new IllegalStateException("no Twinmast ship under traveller "+mc.player.position());
    }
    boolean client(Minecraft mc,BiPredicate<Minecraft,String> photo){
        mc.options.keyUp.setDown(false);
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        mc.options.hideGui=step==Step.WALK||step==Step.SHOULDERS;
        check(++age<(step==Step.FIND||step==Step.BOARD?2300:step==Step.WALK?650:180),
                "pair timeout "+step+" screen="+mc.screen+" feet="+mc.player.position());
        switch(step){
            case FIND -> {if(desk.open(mc))next(Step.ASK);}
            case ASK -> {
                if(age>6&&has(mc,"open")){click(mc,"open");next(Step.GREEN_CORD);}
            }
            case GREEN_CORD -> {
                if(has(mc,"buy",name(WICK),2)&&has(mc,"buy",name(CANDLES),2)){
                    click(mc,"color",name(GREEN));next(Step.BUY_WICK);
                }
            }
            case BUY_WICK -> {
                if(age>4){click(mc,"buy",name(WICK),2);next(Step.BLUE_CORD);}
            }
            case BLUE_CORD -> {
                int mark=FreightClient.carried(mc.player);
                if(age>6&&kind(mark,0)==WICK&&cord(mark,0)==GREEN&&kind(mark,1)==null&&has(mc,"return",name(WICK),1)){
                    click(mc,"color",name(BLUE));next(Step.BUY_CANDLES);
                }
            }
            case BUY_CANDLES -> {
                if(age>4){click(mc,"buy",name(CANDLES),2);next(Step.PAIR);}
            }
            case PAIR -> {
                if(age>8&&worn(mc)&&has(mc,"return",name(WICK),1)&&has(mc,"return",name(CANDLES),1)&&
                        snap(mc,photo,"bought")){
                    check(!has(mc,"buy",name(WICK),2)&&!has(mc,"buy",name(CANDLES),2),"third purchase enabled");
                    click(mc,"close");next(Step.LEAVE);
                }
            }
            case LEAVE -> {if(desk.close(mc))next(Step.BOARD);}
            case BOARD -> {
                check(worn(mc),"pair disappeared on gangway");
                if(desk.board(mc)){
                    hull=ship(mc).getUUID();next(Step.ROUTE);
                }
            }
            case ROUTE -> {
                if(age<7||!(mc.screen instanceof SailClientPanel))return false;
                var toSalt=SailText.get("next").copy().append("  →  ").append(SailText.action(TO6));
                if(button(mc.screen,toSalt,false))check(button(mc.screen,toSalt,true),"cannot select Salt Cliff");
                next(Step.LIMIT);
            }
            case LIMIT -> {
                if(age<8||!(mc.screen instanceof SailClientPanel)||!worn(mc))return false;
                check(button(mc.screen,SailText.action(PASSAGE),false),"ticket unavailable");
                if(snap(mc,photo,"capacity")){
                    for(var role:new SailOrder[]{WATCH,CAPTAIN,HAND})disabled(mc,role);
                    next(Step.TICKET);
                }
            }
            case TICKET -> {
                if(disabled>=5&&age>8){
                    check(worn(mc)&&button(mc.screen,SailText.action(PASSAGE),true),"ticket click failed");
                    next(Step.CHARGED);
                }
            }
            case CHARGED -> {
                if(age<8||signed==0||!receipt("fareSpent",12,9)||!(mc.screen instanceof SailClientPanel))return false;
                int bill=FreightClient.receipt(mc.player);
                if(ship(mc).parcelMask()==3&&pair(bill)&&FreightClient.carried(mc.player)==0&&snap(mc,photo,"ticket")){
                    mc.screen.onClose();
                    next(Step.WALK);
                }
            }
            case WALK -> {
                var ship=ship(mc);
                check(pair(ship.parcels())&&FreightClient.carried(mc.player)==0,"wrong stowed pair");
                if(walk.client(mc,ship,(game,key)->snap(game,photo,key)))next(Step.REOPEN);
            }
            case REOPEN -> {
                if(age>6&&mc.screen==null&&SailClient.onDeck()&&SailClient.toggleReady()){
                    KeyMapping.click(SailClient.Keys.BOARD.getKey());next(Step.CANCEL_TICKET);
                }
            }
            case CANCEL_TICKET -> {
                if(age>7&&mc.screen instanceof SailClientPanel){
                    check(button(mc.screen,SailText.action(CANCEL),true),"ticket not refundable");
                    next(Step.REFUND);
                }
            }
            case REFUND -> {
                if(age>8&&refunded>=4&&receipt("refund",9,12)&&mc.screen instanceof SailClientPanel&&
                        worn(mc)&&ship(mc).parcels()==0&&snap(mc,photo,"refund")){
                    mc.screen.onClose();
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    next(Step.SHOULDERS);
                }
            }
            case SHOULDERS -> {
                mc.player.setYRot(90);mc.player.setYHeadRot(90);mc.player.setXRot(10);
                if(age>=14&&worn(mc)&&snap(mc,photo,"pack")){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);mc.options.hideGui=false;
                    next(Step.END);
                }
            }
            case END -> {}
        }
        return step==Step.END;
    }
    int verify(ServerPlayer p,int photosAdded){
        var b=VoyageBook.get(p.serverLevel());
        check(step==Step.END&&shots==6&&photosAdded==shots&&singles>0&&doubles>0&&disabled>=5&&
                above>=4&&signed>0&&refunded>0&&b.coins(p.getUUID())==12&&b.contract(p.getUUID())==null&&
                pair(b.onFoot(p.getUUID()))&&b.market().pack(p.getUUID()).size()==2&&
                p.serverLevel().getEntity(hull) instanceof Windship ship&&ship.aboard(p)&&p.onGround()&&
                ship.parcels()==0&&ship.cargo()==0&&ship.parcelMask()==0,"incomplete return inspection");
        log("PAIR_END start=16 wick="+wick+" candles="+candles+" jobRefused="+disabled+
                " ticket=9 held="+signed+" onCargo="+above+" refund=12 restored="+refunded+" photos="+shots);
        return shots;
    }
}
