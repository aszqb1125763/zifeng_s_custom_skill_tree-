package org.zifeng.skilltree.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/**
 * 试炼饰品基类（目标 7）。
 * 没有 Curios 时注册为普通收藏物品；安装 Curios 时注册为 CurioTrialAccessoryItem。
 */
public class TrialAccessoryItem extends Item {
    private final String slotId;
    private final boolean selfSlot;
    private final String bonusTooltipKey;

    public TrialAccessoryItem(Properties properties, String slotId, boolean selfSlot, String bonusTooltipKey) {
        super(properties);
        this.slotId = slotId;
        this.selfSlot = selfSlot;
        this.bonusTooltipKey = bonusTooltipKey;
    }

    public String getSlotId() {
        return slotId;
    }

    public boolean isSelfSlot() {
        return selfSlot;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        addAccessoryTooltip(tooltip, false);
    }

    protected void addAccessoryTooltip(Consumer<Component> tooltip, boolean curioLoaded) {
        tooltip.accept(Component.translatable(bonusTooltipKey).withStyle(ChatFormatting.AQUA));
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.accessory.slot",
                        Component.translatable("tooltip.zifeng_s_custom_skill_tree.slot." + slotId))
                .withStyle(ChatFormatting.GRAY));
        if (selfSlot) {
            tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.accessory.self_slot")
                    .withStyle(ChatFormatting.DARK_PURPLE));
        }
        if (!curioLoaded) {
            tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.accessory.curio_required")
                    .withStyle(ChatFormatting.RED));
        }
    }
}
