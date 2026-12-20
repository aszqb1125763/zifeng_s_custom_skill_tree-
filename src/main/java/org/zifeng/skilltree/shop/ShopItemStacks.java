package org.zifeng.skilltree.shop;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 商店商品 ItemStack 构造（目标 8，支持 1.21.1 components 字段）。
 * 服务端和客户端都用同一套 components JSON → DataComponentPatch 逻辑；
 * 客户端只用于渲染图标/名称，真正发放仍在服务端。
 */
public final class ShopItemStacks {
    private ShopItemStacks() {
    }

    /** 构造数量为 1 的原型；components 无效时抛出 RuntimeException，由调用方处理。 */
    public static ItemStack prototype(ShopProduct product, HolderLookup.Provider registries) {
        Identifier location = Identifier.tryParse(product.itemId());
        Item item = location == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(location);
        if (item == null || item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item);
        if (product.componentsJson() != null && !product.componentsJson().isBlank()) {
            JsonElement element = JsonParser.parseString(product.componentsJson());
            RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);
            DataComponentPatch patch = DataComponentPatch.CODEC.parse(ops, element).getOrThrow();
            stack.applyComponentsAndValidate(patch);
        }
        return stack;
    }

    public static boolean isValid(ShopProduct product, HolderLookup.Provider registries) {
        try {
            ItemStack stack = prototype(product, registries);
            return !stack.isEmpty() && product.count() <= Math.max(1, stack.getMaxStackSize());
        } catch (RuntimeException e) {
            org.zifeng.skilltree.SkillTreeMod.LOGGER.warn("[试炼商店] 商品 {} 的 components 无效：{}",
                    product.productId(), e.getMessage());
            return false;
        }
    }

    /** 客户端图标/名称显示用，数量取商品每份数量。 */
    public static ItemStack preview(ShopProduct product, HolderLookup.Provider registries) {
        ItemStack stack;
        try {
            stack = prototype(product, registries);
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
