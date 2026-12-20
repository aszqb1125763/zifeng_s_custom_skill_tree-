package org.zifeng.skilltree.client;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.zifeng.skilltree.item.CurioTrialAccessoryItem;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Curios 饰品的玩家槽位提示（目标 7）。
 *
 * <p>物品自身的 {@code appendHoverText} 只能在全局检查槽位类型是否存在；
 * 玩家槽位被整合包/配置减到 0 时，类型仍然存在但饰品实际无法佩戴，因此在此客户端事件中
 * 用当前玩家真实的 Curios handler 再检查一次。仅安装 Curios 时由客户端注册入口加载。
 */
public final class ClientCurioTooltipEvents {
    private ClientCurioTooltipEvents() {
    }

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        if (!(event.getItemStack().getItem() instanceof CurioTrialAccessoryItem item)) {
            return;
        }
        Player player = event.getEntity();
        if (player == null) {
            return;
        }
        String slotId = item.getSlotId();
        // Type missing is already reported by the item itself.
        if (CuriosApi.getSlot(slotId, true).isEmpty()) {
            return;
        }
        boolean noPlayerSlot = CuriosApi.getCuriosInventory(player)
                .map(inventory -> inventory.getStacksHandler(slotId)
                        .map(handler -> handler.getSlots() <= 0)
                        .orElse(true))
                .orElse(true);
        if (noPlayerSlot) {
            event.getToolTip().add(Component.translatable(
                            "tooltip.zifeng_s_custom_skill_tree.accessory.slot_missing",
                            Component.translatable("tooltip.zifeng_s_custom_skill_tree.slot." + slotId))
                    .withStyle(ChatFormatting.RED));
        }
    }
}
