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
        // 1.20.1：SwordItem 构造器为 (Tier, 攻击伤害加成, 攻击速度加成, Properties)；
        // 攻击加成 13 → 物品攻击伤害 18（下界合金剑为 8），速度保持 -2.3F。
        super(Tiers.NETHERITE, 13, -2.3F, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level context, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("tooltip.zifeng_s_custom_skill_tree.trial_blade.1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.zifeng_s_custom_skill_tree.trial_blade.2")
                .withStyle(ChatFormatting.AQUA));
    }
}
