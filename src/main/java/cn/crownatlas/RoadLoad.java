package cn.crownatlas;

import java.math.BigDecimal;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The pack is a measurement of the live inventory and personal waybills.
 * No saved weight, second inventory, client input or periodic wire message. */
@Mod.EventBusSubscriber(modid="crownatlas")
public final class RoadLoad {
    private RoadLoad(){}
    static final int LIMIT=35_000,MAX_SLOW=30,INTERVAL=10;
    static final UUID ID=UUID.fromString("fb45c076-94c9-4dea-a01b-62e3c31d4014");
    private static final String NAME="crownatlas.road_load";
    private static final AttributeModifier.Operation SCALE=AttributeModifier.Operation.MULTIPLY_TOTAL;

    /** slowPercent is the walking cost. It remains visible while mounted. */
    record View(int grams) {
        View {if(grams<0)throw new IllegalArgumentException("negative pack weight");}
        int limitGrams(){return LIMIT;}
        int slowPercent(){
            return grams<=LIMIT?0:Math.min(MAX_SLOW,1+(grams-LIMIT-1)/1000);
        }
        String kg(){return kilograms(grams);}
        String limitKg(){return kilograms(LIMIT);}
        private static String kilograms(int n){return BigDecimal.valueOf(n,3).stripTrailingZeros().toPlainString();}
        void write(FriendlyByteBuf b){b.writeVarInt(grams);}
        static View read(FriendlyByteBuf b){return new View(b.readVarInt());}
    }

    // onFoot() already omits entrusted and stowed lots. The two coloured
    // seals can represent two real bales of the same good. A provision
    // ticket is the separate local market parcel, never the escort's food.
    static int parcels(VoyageBook book,UUID who){
        if(book.locked())return 0;
        int stamp=book.onFoot(who);
        var food=book.rations.ticket(who);
        int grams=book.parcels.grams(who)+(food==null?0:food.kind()==Rations.Kind.APPLE?3000:2500);
        for(int i=0;i<2;i++){
            var good=Freight.kind(stamp,i);
            if(good!=null)grams+=switch(good){
                case CANVAS -> 8000;
                case FISH -> 9000;
                case SALT -> 11000;
                case WICK -> 5000;
                case CANDLES -> 7000;
                case AMBER -> 4000;
            };
        }
        return grams;
    }
    static View read(ServerPlayer p,VoyageBook book){
        return weigh(p.getInventory(),p.containerMenu.getCarried(),parcels(book,p.getUUID()));
    }
    static View weigh(Inventory inv,ItemStack carried,int parcelGrams){
        // Inventory contains the selected hotbar slot, all armour and the
        // off hand exactly once. Never count an open chest or a recipe preview.
        long grams=parcelGrams+RoadLoadItems.stack(carried);
        for(int i=0;i<inv.getContainerSize();i++)grams+=RoadLoadItems.stack(inv.getItem(i));
        return new View((int)Math.min(Integer.MAX_VALUE,grams));
    }

    /** Do not replace a different modifier, even on a UUID collision.
     * Unchanged tiers leave the attribute clean, including during sprint. */
    static void adjust(AttributeInstance speed,int percent){
        if(speed==null)return;
        if(percent<0||percent>MAX_SLOW)throw new IllegalArgumentException("pack penalty");
        double amount=-percent/100.0;
        var previous=speed.getModifier(ID);
        if(previous!=null){
            if(previous.getOperation()!=SCALE||!NAME.equals(previous.getName()))return;
            if(percent!=0&&previous.getAmount()==amount)return;
            speed.removeModifier(previous);
        }
        if(percent!=0)speed.addTransientModifier(new AttributeModifier(ID,NAME,amount,SCALE));
    }
    private static boolean deck(ServerPlayer p){
        // Walking on a moving Windship is not a passenger relation. Only
        // check for a hull at deck height, on a heavy pack's sample tick.
        double h=p.getY()-SailingLane.DECK_Y;
        return h>=-.08&&h<2.85&&!p.serverLevel().getEntitiesOfClass(Windship.class,
                p.getBoundingBox().inflate(16,4,16),ship->ship.aboard(p)).isEmpty();
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer p))return;
        var level=p.serverLevel();
        if(!(level.getChunkSource().getGenerator() instanceof MapGenerator))return;
        var speed=p.getAttribute(Attributes.MOVEMENT_SPEED);
        if(speed==null)return;
        if(p.isCreative()||p.isSpectator()||p.getAbilities().flying||!p.isAlive()||p.isRemoved()||
                p.isPassenger()||p.isFallFlying()||p.isInWaterOrBubble()||p.isSwimming()||p.isSleeping()){
            adjust(speed,0);
            return;
        }
        // Stagger work in multiplayer. Re-read counts even when a mod has
        // changed a stack in-place without incrementing the inventory counter.
        if(p.tickCount!=1&&(p.tickCount+p.getId())%INTERVAL!=0)return;
        int slow=read(p,VoyageBook.get(level)).slowPercent();
        adjust(speed,slow>0&&deck(p)?0:slow);
    }
    private static void clear(PlayerEvent e){
        if(e.getEntity() instanceof ServerPlayer p)adjust(p.getAttribute(Attributes.MOVEMENT_SPEED),0);
    }
    @SubscribeEvent public static void world(PlayerEvent.PlayerChangedDimensionEvent e){clear(e);}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e){clear(e);}
    @SubscribeEvent public static void leave(PlayerEvent.PlayerLoggedOutEvent e){clear(e);}
}
