package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static cn.crownatlas.AtlasSmoke.*;

/** One South Bay survival run. The two existing drivers exchange the live
 * deck on a server sample. Neither the Cape preset nor its gear fixture runs. */
final class AtlasSmokeBoltVoyage implements AtlasSmokeRegional {
    private final Path save;
    private final String scratch;
    private final long seed;
    private final List<String> frames;
    private final AtlasSmokeBoltPassage river;
    private volatile boolean transfer;
    private volatile AtlasSmokeCapeBolts cape;
    private AtlasSmokeBoltPassage.Handoff relay;
    private WeakReference<ServerPlayer> arrival;
    private ItemStack bow,launcher,quiver;
    private int retries;
    private long lastRetry=-1;

    AtlasSmokeBoltVoyage(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        river=new AtlasSmokeBoltPassage(p,save,scratch,seed);
        var order=new ArrayList<>(river.frames());
        order.addAll(AtlasSmokeCapeBolts.labels(true));
        frames=List.copyOf(order);
    }
    @Override public List<String> frames(){return frames;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(transfer)return false;
        var leg=cape;
        if(leg!=null)return leg.drive(mc,capture);
        if(river.drive(mc,capture))transfer=true;
        return false;
    }
    @Override public void sample(ServerPlayer p){
        var leg=cape;
        if(leg==null){
            river.sample(p);
            if(!transfer||p.isRemoved())return;
            relay=river.handoff(p);
            var bag=p.getInventory();
            arrival=new WeakReference<>(p);
            bow=bag.getItem(0).copy();quiver=bag.getItem(1);launcher=bag.getItem(relay.slot());
            check(relay.owner().equals(p.getUUID())&&p.position().equals(relay.feet())&&
                    p.serverLevel().getGameTime()==relay.gameTime()&&launcher==p.getMainHandItem()&&
                    bag.getItem(0).getDamageValue()==relay.wear()&&quiver.getCount()==relay.arrows(),
                    "not the returning river crew and equipment");
            cape=AtlasSmokeCapeBolts.handoff(p,save,scratch,seed,relay.ship());
            transfer=false;
            return;
        }
        leg.sample(p);
        if(p.isRemoved())return;
        var bag=p.getInventory();
        if(p==arrival.get()){
            // Damage and loaded NBT legitimately change, but the three stacks
            // must stay in the same slots throughout this client session.
            check(bag.getItem(relay.slot())==launcher&&ItemStack.matches(bow,bag.getItem(0))&&
                    (bag.getItem(1)==quiver||quiver.isEmpty()&&bag.countItem(Items.ARROW)==0),
                    "exchanged the river kit at sea");
        }else if(p.tickCount>0&&p.tickCount%20==0&&p.level().getGameTime()!=lastRetry){
            // LakeFerry retries earned prizes every 20 player ticks at this
            // berth. Observe those ticks after login, never call a payout.
            var l=p.serverLevel();var t=LakeLaunch.savedSouth(l);
            if(t!=null&&t.atCape()&&relay.ship().equals(t.ship())&&
                    l.getEntity(t.ship()) instanceof Windship s&&s.aboard(p)){
                check(bag.countItem(Items.CHAINMAIL_CHESTPLATE)==1&&
                        CapeRaid.PRIZE.status(CapeRange.record(p),relay.owner())==ConvoyPrize.COLLECTED,
                        "repeat or missing mail after the second login");
                retries++;lastRetry=l.getGameTime();
            }
        }
    }
    @Override public void verify(ServerPlayer p){
        check(!transfer&&cape!=null&&cape.fromRiver()&&arrival.get()!=p&&retries>=2,"unfinished through voyage");
        cape.verify(p);
        var l=p.serverLevel();var b=VoyageBook.get(l);var bag=p.getInventory();
        var bolt=bag.getItem(relay.slot());
        int left=bag.countItem(Items.ARROW),wear=bolt.getDamageValue();
        check(p.getUUID().equals(relay.owner())&&ItemStack.matches(bow,bag.getItem(0))&&
                bolt.is(Items.CROSSBOW)&&wear>=2&&left+wear==relay.arrows()&&
                (left==0||bag.getItem(1).is(Items.ARROW)&&bag.getItem(1).getCount()==left)&&
                b.elapsed==relay.elapsed()&&b.coins(relay.owner())==2&&
                l.getGameTime()>=relay.gameTime()+CapeConvoy.LAST&&l.getDayTime()==l.getGameTime()+b.elapsed,
                "lost South Bay equipment, funds, or passage time");
        int packets=0;
        for(var e:l.getAllEntities())if(e instanceof Windship ship&&ship.river()){
            check(!ship.wing()&&relay.ship().equals(ship.getUUID())&&ship.mooring()&&ship.aboard(p),
                    "unrelated river hull at the Cape");
            packets++;
        }
        check(packets==1,"missing or duplicated river hull");
        log("REGIONAL_BOLT_VOYAGE_OK world="+scratch+" ship="+relay.ship()+" owner="+relay.owner()+
                " bow="+relay.wear()+" crossbow="+wear+" arrows="+left+" mail=1 silver=2 retries="+retries+
                " game="+l.getGameTime()+" elapsed="+b.elapsed+" fixture=false");
    }
}
