package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.storage.LevelResource;
import static cn.crownatlas.AtlasSmoke.*;

/** Only regional_saddlebags. Greenfields has no salt merchant. Two test
 * purchases use the real ledger after the earned horse is already paid for.
 * Every transfer thereafter is a click on the actual horse's manifest. */
final class AtlasSmokeSaddlebags {
    private static final String HAND="regional_bags_hand",LOADED="regional_bags_loaded",
            RESTORED="regional_bags_restored",TAKEN="regional_bags_taken";
    private List<Freight.Bale> both,red,blue;
    private enum Stage { HAND,LOADED,RESTORED,TAKEN }
    private volatile Stage stage;
    private volatile boolean loadSent,unloadSent;
    private long quoted;
    private int ride,settled;

    List<String> frames(List<String> base){
        return List.of(base.get(0),base.get(1),base.get(2),HAND,LOADED,
                base.get(3),base.get(4),base.get(5),RESTORED,TAKEN);
    }
    void seed(ServerPlayer p,VoyageBook b,Horse h,Path save,String scratch){
        var l=p.serverLevel();var server=l.getServer();var owner=p.getUUID();
        check(stage==null&&Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&
                server.isSingleplayerOwner(p.getGameProfile())&&server.getPlayerCount()==1&&
                scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                scratch.equals(server.getWorldData().getLevelName())&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                save.getFileName().toString().equals(scratch)&&SaddleYard.owned(owner,h)&&b.coins(owner)==0&&
                b.market().pack(owner).isEmpty()&&b.market().pack(h.getUUID()).isEmpty()&&
                RoadLoad.read(p,b).grams()==0,"wrong salt fixture world, deed or purse");
        var salt=Freight.Good.SALT;
        b.atMarket(l.getGameTime());
        b.credit(owner,4);
        for(var cord:List.of(Freight.Cord.RED,Freight.Cord.BLUE))
            check(b.trade(owner,b.market().revision,salt.home,salt,0,cord)==Freight.Result.BOUGHT,"test salt purchase");
        both=List.copyOf(b.market().pack(owner));
        check(both.size()==2&&both.get(0).good()==salt&&both.get(1).good()==salt&&both.get(0).cord()==Freight.Cord.RED&&
                both.get(1).cord()==Freight.Cord.BLUE&&both.get(0).serial()!=both.get(1).serial()&&b.coins(owner)==0,
                "missing test salt, duplicate serial or fixture silver left over");
        red=List.of(both.get(0));blue=List.of(both.get(1));
        FreightWire.sync(p);
        log("BAGS_FIXTURE source=portLedger visitedPort=false credit=4 spent=4 silver=0 grams=22000 red="+
                red.get(0).serial()+" blue="+blue.get(0).serial());
        stage=Stage.HAND;
    }
    // Observe both carriers continuously, including every mounted tick.
    void sample(ServerPlayer p,VoyageBook b,Horse h,boolean back){
        var owner=p.getUUID();var horse=h.getUUID();var f=b.market();
        var hand=f.pack(owner);var cargo=f.pack(horse);
        boolean split=hand.equals(red)&&cargo.equals(blue);
        check((split||hand.equals(both)&&cargo.isEmpty())&&f.mounted.contains(horse)==split&&
                b.onFoot(owner)==Freight.stamp(hand)&&RoadLoad.read(p,b).grams()==(split?11000:22000)&&
                b.coins(owner)==0&&b.contract(owner)==null&&!f.custody.containsKey(owner),
                "duplicated, swapped or misweighed saddle parcel");
        if(stage==Stage.HAND&&split){
            check(loadSent&&!back&&!p.isPassenger(),"loaded without a nearby click");
            log("BAGS_LOAD hand=1 horse=1 grams=11000 serial="+blue.get(0).serial());
            stage=Stage.LOADED;
        }
        if(stage==Stage.LOADED&&back){
            check(split&&ride>35&&!p.isPassenger(),"missing loaded ride on rejoin");
            log("BAGS_REJOIN hand=1 horse=1 grams=11000 serial="+blue.get(0).serial()+" riddenTicks="+ride);
            stage=Stage.RESTORED;
        }
        if(stage==Stage.RESTORED&&!split){
            check(unloadSent&&back&&!p.isPassenger(),"cargo returned without a nearby click");
            log("BAGS_UNLOAD hand=2 horse=0 grams=22000 serial="+blue.get(0).serial());
            stage=Stage.TAKEN;
        }
        check(split==(stage==Stage.LOADED||stage==Stage.RESTORED),"cargo moved twice");
        if(p.isPassenger()){
            check(stage==Stage.LOADED&&SaddleFreight.inspect(p,h)==null,"manifest usable in the saddle");
            ride++;
        }
    }
    boolean exchange(AtlasSmokeSaddle route,Minecraft mc,UUID horse,int actor,boolean load,
                     BiPredicate<Minecraft,String> capture){
        check(mc.screen instanceof SaddleFreightClient,"wrong horse screen "+mc.screen);
        var ui=(SaddleFreightClient)mc.screen;
        // An opening or an acknowledgement may arrive before this tick's
        // first render. Never photograph the previous page's framebuffer.
        if(ui.waiting()||++settled<8)return false;
        var v=ui.snapshot();
        boolean sent=load?loadSent:unloadSent;
        boolean split=load==sent;
        check(v.actor()==actor&&v.horse().equals(horse)&&v.owner().equals(mc.player.getUUID())&&v.handSlots()==2&&
                v.hand().equals(split?red:both)&&v.cargo().equals(split?blue:List.of()),"wrong visible salt receipts");
        if(!sent){
            if(!capture.test(mc,load?HAND:RESTORED))return false;
            settled=0;
            quoted=v.revision();
            if(load)loadSent=true;else unloadSent=true;
            route.press(ui,ui.action(load,load?1:0));
            check(ui.waiting(),"transfer button did not send");
            return false;
        }
        check(v.revision()==quoted+1,"duplicate or stale transfer");
        if(stage!=(load?Stage.LOADED:Stage.TAKEN)||!capture.test(mc,load?LOADED:TAKEN))return false;
        settled=0;ui.onClose();return true;
    }
    void verify(ServerPlayer p,VoyageBook b,UUID horse){
        check(stage==Stage.TAKEN&&loadSent&&unloadSent&&ride>35&&b.market().pack(horse).isEmpty()&&
                b.market().pack(p.getUUID()).equals(both)&&RoadLoad.read(p,b).grams()==22000,
                "incomplete saddle transfers");
    }
}
