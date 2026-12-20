package org.zifeng.skilltree.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/**
 * 试炼战刃（基础档试炼武器）：下界合金级耐久，攻击明显高于下界合金剑。
 * <p>26.1.2：SwordItem/Tiers 已移除，剑类属性改由 {@code Item.Properties#sword(ToolMaterial,...)} 数据驱动。
 */
public class TrialBladeItem extends Item {
    public TrialBladeItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.trial_blade.1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.trial_blade.2")
                .withStyle(ChatFormatting.AQUA));
    }
}
