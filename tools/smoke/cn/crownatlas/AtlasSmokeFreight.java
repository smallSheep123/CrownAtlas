package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Freight.*;
import static cn.crownatlas.FreightClient.msg;
import static cn.crownatlas.FreightClient.name;

/** Face-to-face salt purchase, actual gangway, job, paid landing, fresh
 * quotation at the other port. Commission, cargo and the note remain distinct. */
final class AtlasSmokeFreight {
    private final AtlasSmokeWharf quay=AtlasSmokeWharf.salt(false),market=AtlasSmokeWharf.twin();
    private static final Good SALT=Good.SALT;
    private final AtlasSmokePortDelivery delivery;
    private final boolean ceded;
    private final int wage;
    AtlasSmokeFreight(boolean follow,boolean ceded){
        delivery=follow?new AtlasSmokePortDelivery():null;
        this.ceded=ceded;wage=ceded?4:7;
    }
    private final AtlasSmokeParcelWalk walk=new AtlasSmokeParcelWalk();
    boolean parcelWalk(ServerPlayer p,Windship ship){return walk.server(p,ship);}
    private static final Cord BLUE=Cord.BLUE;
    private volatile int step;
    private int n;
    private volatile boolean selling;
    private volatile int loaded,travel,after;
    private volatile long serial;
    private volatile int landed;
    private void stage(int next){n=0;step=next;}
    static boolean button(Screen screen,Component label,boolean click){
        for(var child:screen.children()){
            if(!(child instanceof TravellerClient.Reply b)||!b.visible||!b.active||
                    !b.getMessage().getString().equals(label.getString()))continue;
            int cx=b.getX()+b.getWidth()/2,cy=b.getY()+b.getHeight()/2;
            if(click){
                check(screen.mouseClicked(cx,cy,0),"inactive price "+label);
                screen.mouseReleased(cx,cy,0);
                log("FREIGHT_CLICK "+label.getString());
            }
            return true;
        }
        return false;
    }
    static boolean has(Minecraft mc,String key,Object... args){
        return mc.screen!=null&&button(mc.screen,msg(key,args),false);
    }
    static void click(Minecraft mc,String key,Object... args){
        check(mc.screen!=null&&button(mc.screen,msg(key,args),true),"missing counter action "+key);
    }
    private static boolean owned(Minecraft mc){
        int code=FreightClient.receipt(mc.player);
        return FreightClient.carried(mc.player)!=0&&kind(code,0)==SALT&&cord(code,0)==BLUE&&
                kind(code,1)==null&&note(code,0)==5;
    }
    boolean front(){return step<9;}
    boolean selling(){return selling;}
    void sample(ServerPlayer p){
        if(step==16){delivery.sample(p);return;}
        if(selling){market.observe(p);return;}
        if(step<9)quay.observe(p);
    }
    void watch(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book,boolean reloading){
        if(selling||v.free()&&!reloading)return;
        var lots=book.market().pack(p.getUUID());
        check(lots.size()==1&&lots.get(0).good()==SALT&&lots.get(0).cord()==BLUE&&lots.get(0).rumour()==5,
                "missing personal salt");
        if(serial==0)serial=lots.get(0).serial();
        check(serial==lots.get(0).serial(),"different bale after save");
        if(v.free()){
            check(reloading&&ship.parcels()==0&&book.onFoot(p.getUUID())!=0&&book.coins(p.getUUID())==4+wage,
                    "unpaid port inventory");
            after++;
            return;
        }
        check(v.owns(p)&&v.job==ShipRecord.Job.HAND&&ship.parcels()==book.hold(v)&&
                ship.parcelMask()==1&&book.onFoot(p.getUUID())==0&&book.coins(p.getUUID())==4,
                "not stowed with the correct crew");
        if(v.onDuty()&&v.load==1){loaded++;if(reloading)travel++;}
    }
    void disk(CompoundTag ledger,UUID player){
        var book=VoyageBook.read(ledger);
        var trip=book.contract(player);
        check(!book.locked()&&trip!=null&&book.coins(player)==4&&book.onFoot(player)==0&&
                book.market().pack(player).size()==1&&book.market().pack(player).get(0).serial()==serial&&
                book.hold(trip)!=0,"salt ledger and wage cargo diverged on disk");
    }
    boolean depart(Minecraft mc,BiPredicate<Minecraft,String> photo){
        mc.options.hideGui=step==6;
        check(++n<1600,"salt counter timeout "+step+" screen="+mc.screen);
        switch(step){
            case 0 -> {if(quay.open(mc))stage(1);}
            case 1 -> {
                if(n>5&&has(mc,"open")){click(mc,"open");stage(2);}
            }
            case 2 -> {
                if(n>5&&has(mc,"buy",name(SALT),2)&&photo.test(mc,"prices")){
                    click(mc,"color",name(BLUE));stage(3);
                }
            }
            case 3 -> {if(n>4){click(mc,"buy",name(SALT),2);stage(4);}}
            case 4 -> {
                if(n>7&&owned(mc)&&has(mc,"return",name(SALT),1)&&photo.test(mc,"tied")){
                    click(mc,"close");stage(5);
                }
            }
            case 5 -> {
                if(quay.close(mc)){
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);stage(6);
                }
            }
            case 6 -> {
                mc.player.setYRot(-90);mc.player.setYHeadRot(-90);mc.player.setXRot(12);
                check(owned(mc),"bale disappeared before boarding");
                if(n>=14&&photo.test(mc,"pack")){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);stage(7);
                }
            }
            case 7 -> {if(quay.board(mc))stage(8);}
            case 8 -> {
                if(n>6&&owned(mc)&&photo.test(mc,"manifest")){
                    check(button(mc.screen,SailText.action(SailOrder.HAND),true),"work missing from B");
                    stage(9);
                }
            }
        }
        return step>=9;
    }
    boolean checkHold(Minecraft mc,Windship ship,BiPredicate<Minecraft,String> photo){
        check(++n<540,"no hold after choosing the job");
        if(n<10||ship.parcelMask()!=1||FreightClient.carried(mc.player)!=0)return false;
        if(mc.screen instanceof SailClientPanel){mc.screen.onClose();return false;}
        if(walk.client(mc,ship,photo)){stage(10);return true;}
        return false;
    }
    boolean inspect(){return step==9;}
    void beginSale(ServerPlayer p,int count){
        check(count==8+(ceded?AtlasSmokeOffing.SHOTS:0)&&loaded>1&&travel>1&&after>0&&
                VoyageBook.get(p.serverLevel()).coins(p.getUUID())==4+wage,
                "partial private cargo landing "+count+" "+loaded+"/"+travel+"/"+after);
        landed=count;
        stage(11);selling=true;
    }
    boolean sell(Minecraft mc,BiPredicate<Minecraft,String> photo){
        mc.options.hideGui=false;
        if(step==16)return delivery.client(mc,photo);
        check(++n<2200,"no salt buyer "+step+" screen="+mc.screen);
        switch(step){
            case 11 -> {check(owned(mc),"no salt on arrival");if(market.open(mc))stage(12);}
            case 12 -> {if(n>5&&has(mc,"open")){click(mc,"open");stage(13);}}
            case 13 -> {
                if(n>6&&has(mc,"sell",name(SALT),5)&&photo.test(mc,"bid")){
                    click(mc,"sell",name(SALT),5);stage(14);
                }
            }
            case 14 -> {
                if(n>7&&FreightClient.receipt(mc.player)==0&&!has(mc,"sell",name(SALT),5)&&photo.test(mc,"sold")){
                    click(mc,"close");stage(15);
                }
            }
            case 15 -> {if(market.close(mc)){
                if(delivery==null)return true;
                stage(16);
            }}
        }
        return false;
    }
    int verify(ServerPlayer p,int photos){
        var book=VoyageBook.get(p.serverLevel());
        int extra=delivery==null?0:delivery.verify(p,photos-landed-2);
        check(delivery==null||delivery.serial()==serial,"different salt shipment");
        check(selling&&photos==landed+2+extra&&!book.locked()&&book.coins(p.getUUID())==9+wage&&
                book.market().pack(p.getUUID()).isEmpty()&&book.contract(p.getUUID())==null&&
                book.market().price(SALT,7)==4&&book.market().counter(SALT,7).units()==1&&
                p.onGround()&&!p.isInWaterOrBubble(),"partial freight transaction");
        log("FREIGHT_END serial="+serial+" start=6 paid=2 wage="+wage+" bid=5 nextBid=4 silver="+(9+wage)+" loading="+
                loaded+" rejoined="+travel+" paidSteps="+after+" photos="+photos);
        if(ceded)log("CRATE_OK serial="+serial+" public=1->0 private=1->sold wage=4 silver=13");
        return photos;
    }
}
