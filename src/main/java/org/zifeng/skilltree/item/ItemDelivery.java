package org.zifeng.skilltree.item;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** 物品发放工具：优先进入背包，装不下的部分安全掉落在玩家脚边。 */
public final class ItemDelivery {
    private ItemDelivery() {
    }

    /** 返回 true 表示至少有一件物品因背包空间不足被丢到玩家脚边。 */
    public static boolean giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        ItemStack remainder = stack.copy();
        // 创造模式且主背包没有可用槽位时，原版 Inventory.add 会直接清空堆叠（hasInfiniteMaterials），
        // 看起来“成功”但物品实际被吞掉。先手动识别这个边界，改为安全掉落，保证商店/奖励交付一致。
        if (player.getAbilities().instabuild
                && player.getInventory().getSlotWithRemainingSpace(remainder) == -1
                && player.getInventory().getFreeSlot() == -1) {
            player.drop(remainder, false);
            return true;
        }
        player.getInventory().add(remainder);
        if (!remainder.isEmpty()) {
            player.drop(remainder, false);
            return true;
        }
        return false;
    }
}
