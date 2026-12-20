package org.zifeng.skilltree.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** 试炼战刃（基础档试炼武器）：下界合金级耐久，攻击明显高于下界合金剑。 */
public class TrialBladeItem extends SwordItem {
    public TrialBladeItem(Properties properties) {
        super(Tiers.NETHERITE, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.zifeng_s_custom_skill_tree.trial_blade.1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.zifeng_s_custom_skill_tree.trial_blade.2")
                .withStyle(ChatFormatting.AQUA));
    }
}
