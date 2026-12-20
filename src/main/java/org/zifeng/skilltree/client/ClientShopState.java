package org.zifeng.skilltree.client;

import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.shop.ShopCatalogCodec;
import org.zifeng.skilltree.shop.ShopProduct;
import org.zifeng.skilltree.network.ShopPurchaseResultS2CPacket;

import java.util.List;

/** 客户端商店目录缓存（内容由服务端 S2C 包下发，只用于展示）。 */
public final class ClientShopState {
    private static volatile List<ShopProduct> products = List.of();
    private static volatile ShopPurchaseResultS2CPacket lastResult = null;

    private ClientShopState() {
    }

    public static void setCatalogJson(String json) {
        try {
            products = ShopCatalogCodec.parse(json);
        } catch (Exception e) {
            SkillTreeMod.LOGGER.error("[试炼商店] 客户端解析目录失败：{}", e.toString());
            products = List.of();
        }
    }

    public static List<ShopProduct> products() {
        return products;
    }

    public static ShopProduct findProduct(String productId) {
        if (productId == null) {
            return null;
        }
        for (ShopProduct product : products) {
            if (product.productId().equals(productId)) {
                return product;
            }
        }
        return null;
    }

    public static void setPurchaseResult(ShopPurchaseResultS2CPacket packet) {
        lastResult = packet;
    }

    public static ShopPurchaseResultS2CPacket lastResult() {
        return lastResult;
    }

    public static void clearPurchaseResult() {
        lastResult = null;
    }

    public static void reset() {
        products = List.of();
        lastResult = null;
    }
}
