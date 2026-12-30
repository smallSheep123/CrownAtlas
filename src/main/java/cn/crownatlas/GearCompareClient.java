package cn.crownatlas;

import com.mojang.datafixers.util.Either;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.DyeableArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import static cn.crownatlas.GearCompare.*;

@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class GearCompareClient {
    private GearCompareClient(){}
    private static final String PREFIX="journey.crownatlas.gear.";
    private static final Set<String> KEYS=Set.of("against","empty","delta","durability","worn","uncertain");
    private static final Set<Class<?>> TYPES=Set.of(SwordItem.class,ArmorItem.class,DyeableArmorItem.class);
    private static final Set<String> PLAIN=Set.of("Damage","display","RepairCost","Trim");
    private static final Map<Stat,Attribute> ATTRIBUTES=Map.of(
            Stat.ARMOR,Attributes.ARMOR, Stat.TOUGHNESS,Attributes.ARMOR_TOUGHNESS,
            Stat.RESISTANCE,Attributes.KNOCKBACK_RESISTANCE, Stat.DAMAGE,Attributes.ATTACK_DAMAGE,
            Stat.SPEED,Attributes.ATTACK_SPEED);

    private static EquipmentSlot slot(ItemStack stack){
        if(stack.getItem() instanceof ArmorItem a)return a.getEquipmentSlot();
        return stack.getItem() instanceof SwordItem?EquipmentSlot.MAINHAND:null;
    }
    private static boolean hidden(ItemStack stack){
        return !stack.isEmpty()&&(stack.getItem().getDefaultTooltipHideFlags(stack)!=0
                ||stack.getTag()!=null&&stack.getTag().contains("HideFlags"));
    }
    private static Map<Stat,Double> bonuses(ItemStack stack,EquipmentSlot slot){
        var item=stack.getItem();
        var id=ForgeRegistries.ITEMS.getKey(item);
        if(!TYPES.contains(item.getClass())||id==null||!"minecraft".equals(id.getNamespace())
                ||stack.getCount()!=1||stack.isEnchanted()
                ||stack.getTag()!=null&&!PLAIN.containsAll(stack.getTag().getAllKeys()))return Map.of();
        // Stack modifiers include edits from other mods. Only display the original additive set.
        var original=item.getAttributeModifiers(slot,stack);
        var actual=stack.getAttributeModifiers(slot);
        if(actual.size()!=original.size())return Map.of();
        var result=new EnumMap<Stat,Double>(Stat.class);
        for(var stat:Stat.values()){
            var key=ATTRIBUTES.get(stat);
            var values=actual.get(key);
            if(values.isEmpty())continue;
            var expected=original.get(key);
            if(values.size()!=1||expected.size()!=1)return Map.of();
            var a=values.iterator().next();
            var b=expected.iterator().next();
            if(a.getOperation()!=AttributeModifier.Operation.ADDITION||b.getOperation()!=a.getOperation()
                    ||!a.getId().equals(b.getId())||a.getAmount()!=b.getAmount())return Map.of();
            result.put(stat,a.getAmount());
        }
        return actual.size()==result.size()?result:Map.of();
    }
    private static Piece read(ItemStack stack,EquipmentSlot slot){
        if(slot(stack)!=slot)return new Piece(Part.OTHER,0,0,Map.of());
        Part part=switch(slot){
            case HEAD->Part.HEAD;
            case CHEST->Part.CHEST;
            case LEGS->Part.LEGS;
            case FEET->Part.FEET;
            case MAINHAND->Part.SWORD;
            default->Part.OTHER;
        };
        return new Piece(part,stack.getDamageValue(),stack.isDamageableItem()?stack.getMaxDamage():0,bonuses(stack,slot));
    }

    private static void line(RenderTooltipEvent.GatherComponents e,String key,ChatFormatting colour,Object... args){
        e.getTooltipElements().add(Either.left(Component.translatable(PREFIX+key,args).withStyle(colour)));
    }
    @SubscribeEvent public static void tooltip(RenderTooltipEvent.GatherComponents e){
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof InventoryScreen screen)||screen.getClass()!=InventoryScreen.class
                ||!Screen.hasShiftDown()||mc.level==null||mc.level.dimension()!=Level.OVERWORLD)return;
        var player=mc.player;
        if(player==null||!player.isAlive()||player.isSpectator()||screen.getMenu()!=player.inventoryMenu
                ||!screen.getMenu().getCarried().isEmpty())return;
        var hover=screen.getSlotUnderMouse();
        var stack=e.getItemStack();
        if(hover==null||hover.container!=player.getInventory()||stack.isEmpty()||hover.getItem()!=stack)return;
        var slot=slot(stack);
        if(slot==null)return;
        var equipped=player.getItemBySlot(slot);
        if(stack==equipped||hidden(stack)||hidden(equipped))return;
        // The active chart is tied to this player and level. An ordinary overworld has no survey.
        if(!ChartClient.known(player.getBlockX(),player.getBlockZ()))return;
        for(var key:KEYS)if(!I18n.exists(PREFIX+key))return;

        var candidate=read(stack,slot);
        var worn=equipped.isEmpty()?null:read(equipped,slot);
        var changes=changes(candidate,worn);
        if(changes.isEmpty())line(e,"uncertain",ChatFormatting.YELLOW);
        else{
            if(worn==null)line(e,"empty",ChatFormatting.AQUA);
            else line(e,"against",ChatFormatting.AQUA,equipped.getHoverName());
            for(var d:changes){
                var attr=Component.translatable(ATTRIBUTES.get(d.stat()).getDescriptionId());
                var colour=switch(d.value().signum()){
                    case 1->ChatFormatting.GREEN;
                    case -1->ChatFormatting.RED;
                    default->ChatFormatting.GRAY;
                };
                line(e,"delta",ChatFormatting.GRAY,attr,Component.literal(d.label()).withStyle(colour));
            }
        }
        if(candidate.remaining()>=0)line(e,"durability",ChatFormatting.GRAY,candidate.remaining(),candidate.max());
        if(worn!=null&&worn.remaining()>=0)line(e,"worn",ChatFormatting.GRAY,worn.remaining(),worn.max());
    }
}
