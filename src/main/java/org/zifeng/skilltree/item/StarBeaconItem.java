package org.zifeng.skilltree.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

import java.util.function.Consumer;

/** 星能信标物品说明（目标 4 视觉/文案完善）。 */
public class StarBeaconItem extends BlockItem {
    public StarBeaconItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.star_beacon.1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.star_beacon.2")
                .withStyle(ChatFormatting.AQUA));
    }
}
