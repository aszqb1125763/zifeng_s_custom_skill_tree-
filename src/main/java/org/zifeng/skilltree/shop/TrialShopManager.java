package org.zifeng.skilltree.shop;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.data.PlayerSkillSavedData;
import org.zifeng.skilltree.item.ItemDelivery;
import org.zifeng.skilltree.network.ShopPurchaseResultS2CPacket;
import org.zifeng.skilltree.network.TrialCoinS2CPacket;
import org.zifeng.skilltree.skill.SkillGate;

/**
 * 服务端商店结算（目标 8）。
 * 客户端只提交 productId + count；价格、物品和数量全部来自服务端目录。
 * 背包满时固定采用“安全掉落在玩家脚边”策略，并在成功提示后追加掉落提示。
 */
public final class TrialShopManager {
    private static final String LANG = "chat.zifeng_s_custom_skill_tree.";

    private TrialShopManager() {
    }

    public static void handlePurchase(ServerPlayer player, String productId, int count) {
        if (player == null) {
            return;
        }
        if (SkillGate.isInTrial(player.getUUID())) {
            player.sendSystemMessage(Component.translatable(LANG + "shop_locked"));
            ShopPurchaseResultS2CPacket.send(player, ShopPurchaseResultS2CPacket.RESULT_LOCKED,
                    productId, count, 0, 0, false);
            return;
        }
        if (productId == null || productId.isBlank() || count <= 0 || count > 64) {
            player.sendSystemMessage(Component.translatable(LANG + "shop_invalid"));
            ShopPurchaseResultS2CPacket.send(player, ShopPurchaseResultS2CPacket.RESULT_INVALID,
                    productId, count, 0, 0, false);
            return;
        }
        ShopProduct product = TrialShopCatalog.findProduct(productId);
        if (product == null) {
            player.sendSystemMessage(Component.translatable(LANG + "shop_unknown"));
            ShopPurchaseResultS2CPacket.send(player, ShopPurchaseResultS2CPacket.RESULT_UNKNOWN,
                    productId, count, 0, 0, false);
            return;
        }
        if (!product.enabled()) {
            player.sendSystemMessage(Component.translatable(LANG + "shop_disabled"));
            ShopPurchaseResultS2CPacket.send(player, ShopPurchaseResultS2CPacket.RESULT_DISABLED,
                    productId, count, 0, 0, false);
            return;
        }
        long totalLong = (long) product.price() * count;
        if (totalLong > Integer.MAX_VALUE) {
            player.sendSystemMessage(Component.translatable(LANG + "shop_invalid"));
            ShopPurchaseResultS2CPacket.send(player, ShopPurchaseResultS2CPacket.RESULT_INVALID,
                    productId, count, 0, 0, false);
            return;
        }
        int totalCost = (int) totalLong;
        PlayerSkillSavedData data = PlayerSkillSavedData.get(player.serverLevel());
        PlayerSkillRecord record = data.getOrCreatePlayer(player.getUUID());
        if (product.perPlayerLimit() > 0
                && (long) record.getShopPurchaseCount(productId) + count > product.perPlayerLimit()) {
            player.sendSystemMessage(Component.translatable(LANG + "shop_limit"));
            ShopPurchaseResultS2CPacket.send(player, ShopPurchaseResultS2CPacket.RESULT_LIMIT,
                    productId, count, totalCost, record.getTrialCoins(), false);
            return;
        }
        if (record.getTrialCoins() < totalCost) {
            player.sendSystemMessage(Component.translatable(LANG + "shop_no_balance",
                    totalCost, record.getTrialCoins()));
            ShopPurchaseResultS2CPacket.send(player, ShopPurchaseResultS2CPacket.RESULT_NO_BALANCE,
                    productId, count, totalCost, record.getTrialCoins(), false);
            return;
        }
        ItemStack prototype = ShopItemStacks.prototype(product, player.serverLevel().registryAccess());
        if (prototype.isEmpty()) {
            player.sendSystemMessage(Component.translatable(LANG + "shop_unknown"));
            ShopPurchaseResultS2CPacket.send(player, ShopPurchaseResultS2CPacket.RESULT_UNKNOWN,
                    productId, count, totalCost, record.getTrialCoins(), false);
            return;
        }

        record.addTrialCoins(-totalCost);
        record.addShopPurchaseCount(productId, count);
        data.setDirty();

        int totalItems = product.count() * count;
        int maxStack = Math.max(1, Math.min(64, prototype.getMaxStackSize()));
        boolean dropped = false;
        int remaining = totalItems;
        while (remaining > 0) {
            int amount = Math.min(maxStack, remaining);
            ItemStack stack = prototype.copyWithCount(amount);
            dropped |= ItemDelivery.giveOrDrop(player, stack);
            remaining -= amount;
        }

        TrialCoinS2CPacket.send(player, record.getTrialCoins(), -totalCost);
        ShopPurchaseResultS2CPacket.send(player, ShopPurchaseResultS2CPacket.RESULT_SUCCESS,
                productId, count, totalCost, record.getTrialCoins(), dropped);
        Component itemName = prototype.getHoverName();
        player.sendSystemMessage(Component.translatable(LANG + "shop_buy_success",
                itemName, totalItems, totalCost, record.getTrialCoins())
                .withStyle(ChatFormatting.GREEN));
        if (dropped) {
            player.sendSystemMessage(Component.translatable(LANG + "shop_buy_dropped")
                    .withStyle(ChatFormatting.YELLOW));
        }
        SkillTreeMod.LOGGER.info("[试炼商店] 购买 player={} product={} count={} totalItems={} cost={} balance={} dropped={}",
                player.getScoreboardName(), productId, count, totalItems, totalCost,
                record.getTrialCoins(), dropped);
    }
}
