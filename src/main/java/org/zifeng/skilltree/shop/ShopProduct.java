package org.zifeng.skilltree.shop;

/**
 * 数据驱动商店商品（目标 8）。
 * 价格/物品/数量都由服务端目录定义；客户端提交的只有 productId 和购买次数。
 */
public record ShopProduct(
        String productId,
        String itemId,
        int count,
        int price,
        String displayName,
        String description,
        String category,
        boolean enabled,
        int perPlayerLimit,
        String componentsJson) {
}
