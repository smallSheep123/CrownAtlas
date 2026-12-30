package cn.crownatlas;

import net.minecraft.world.item.*;
import net.minecraft.world.level.block.ShulkerBoxBlock;

/** Gameplay weights in grams. Worn and spare equipment use the same table.
 * Count the item shell only, without deserialising arbitrary nested inventories. */
final class RoadLoadItems {
    private RoadLoadItems(){}
    static long stack(ItemStack stack){
        return stack.isEmpty()?0L:(long)stack.getCount()*unit(stack);
    }
    private static int unit(ItemStack stack){
        Item item=stack.getItem();
        if(item instanceof ArmorItem armour){
            int weight=switch(armour.getType()){
                case HELMET -> 2500;
                case CHESTPLATE -> 9000;
                case LEGGINGS -> 6000;
                case BOOTS -> 2500;
            };
            var material=armour.getMaterial();
            if(material==ArmorMaterials.LEATHER)return weight*3/10;
            if(material==ArmorMaterials.CHAIN)return weight*4/5;
            if(material==ArmorMaterials.GOLD)return weight*5/4;
            return weight;
        }
        if(item instanceof ShieldItem)return 4500;
        if(item instanceof SwordItem)return 1600;
        if(item instanceof BowItem)return 1200;
        if(item instanceof CrossbowItem)return 3000;
        if(item instanceof ArrowItem)return 50;
        if(item instanceof TridentItem)return 2400;
        if(item instanceof ElytraItem)return 1500;
        if(item instanceof PickaxeItem)return 2600;
        if(item instanceof AxeItem)return 2100;
        if(item instanceof TieredItem)return 1500;
        if(item instanceof PotionItem)return 500;
        if(item==Items.BUCKET)return 1000;
        if(item instanceof BucketItem||item==Items.MILK_BUCKET)return 3000;
        if(item==Items.BREAD)return 400;
        if(item instanceof BowlFoodItem)return 650;
        if(stack.isEdible())return 250;
        // Compacted trade metals retain their weight. Logs, planks, stone,
        // ordinary building materials and decorative blocks stay convenient.
        if(item==Items.IRON_INGOT||item==Items.RAW_IRON)return 1000;
        if(item==Items.GOLD_INGOT||item==Items.RAW_GOLD)return 1250;
        if(item==Items.COPPER_INGOT||item==Items.RAW_COPPER)return 500;
        if(item==Items.IRON_BLOCK||item==Items.RAW_IRON_BLOCK)return 9000;
        if(item==Items.GOLD_BLOCK||item==Items.RAW_GOLD_BLOCK)return 11250;
        if(item==Items.COPPER_BLOCK||item==Items.RAW_COPPER_BLOCK)return 4500;
        if(item instanceof BlockItem block)return block.getBlock() instanceof ShulkerBoxBlock?6000:0;
        return stack.isDamageableItem()?1000:100;
    }
}
