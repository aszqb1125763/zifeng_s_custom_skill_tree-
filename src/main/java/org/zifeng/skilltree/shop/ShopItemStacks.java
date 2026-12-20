package org.zifeng.skilltree.shop;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 商店商品 ItemStack 构造（目标 8；1.20.1 适配）。
 *
 * <p>1.21.1 使用 {@code DataComponentPatch} 解析目录里的 {@code components} 字段；1.20.1 没有
 * Data Components（物品附加数据仍由 NBT 承担），因此本移植版忽略 {@code components} 字段并记录
 * 一条警告。默认目录不使用该字段，商品图标/名称/发放逻辑不受影响。若后续整合包需要附带
 * 自定义 NBT，可在此扩展为解析 legacy NBT（服务器与客户端共用同一逻辑）。
 */
public final class ShopItemStacks {
    private ShopItemStacks() {
    }

    /** 构造数量为 1 的原型；物品 id 无效时返回空栈。 */
    public static ItemStack prototype(ShopProduct product) {
        ResourceLocation location = ResourceLocation.tryParse(product.itemId());
        Item item = location == null ? Items.AIR : BuiltInRegistries.ITEM.get(location);
        if (item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item);
        if (product.componentsJson() != null && !product.componentsJson().isBlank()) {
            org.zifeng.skilltree.SkillTreeMod.LOGGER.warn(
                    "[试炼商店] 1.20.1 不支持 components 字段，已忽略商品 {} 的附加数据",
                    product.productId());
        }
        return stack;
    }

    public static boolean isValid(ShopProduct product) {
        try {
            ItemStack stack = prototype(product);
            return !stack.isEmpty() && product.count() <= Math.max(1, stack.getMaxStackSize());
        } catch (RuntimeException e) {
            org.zifeng.skilltree.SkillTreeMod.LOGGER.warn("[试炼商店] 商品 {} 无效：{}",
                    product.productId(), e.getMessage());
            return false;
        }
    }

    /** 客户端图标/名称显示用，数量取商品每份数量。 */
    public static ItemStack preview(ShopProduct product) {
        ItemStack stack;
        try {
            stack = prototype(product);
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            return stack;
        }
        int max = Math.max(1, Math.min(64, stack.getMaxStackSize()));
        return stack.copyWithCount(Math.max(1, Math.min(max, product.count())));
    }
}
