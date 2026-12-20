package org.zifeng.skilltree.shop;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 商店目录 JSON 编解码（服务端和客户端共用）。
 * 目录只描述商品；真正的扣款与物品发放由服务端校验后再执行。
 */
public final class ShopCatalogCodec {
    private ShopCatalogCodec() {
    }

    public static List<ShopProduct> parse(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        JsonElement rootElement = JsonParser.parseString(json);
        if (!rootElement.isJsonObject()) {
            throw new IllegalArgumentException("shop catalog root must be an object");
        }
        JsonObject root = rootElement.getAsJsonObject();
        JsonElement itemsElement = root.get("items");
        if (itemsElement == null || !itemsElement.isJsonArray()) {
            throw new IllegalArgumentException("shop catalog missing items array");
        }
        List<ShopProduct> products = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement element : itemsElement.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject object = element.getAsJsonObject();
            String productId = stringField(object, "productId");
            String itemId = stringField(object, "item");
            if (productId.isBlank() || itemId.isBlank()) {
                continue;
            }
            if (!seen.add(productId.toLowerCase(Locale.ROOT))) {
                continue;
            }
            ResourceLocation itemLocation = ResourceLocation.tryParse(itemId);
            if (itemLocation == null) {
                continue;
            }
            int count = Math.max(1, Math.min(64, intField(object, "count", 1)));
            int price = Math.max(0, intField(object, "price", 0));
            int limit = Math.max(0, intField(object, "perPlayerLimit", 0));
            String componentsJson = "";
            JsonElement componentsElement = object.get("components");
            if (componentsElement != null && componentsElement.isJsonObject()) {
                componentsJson = componentsElement.toString();
            }
            products.add(new ShopProduct(
                    productId,
                    itemId,
                    count,
                    price,
                    stringField(object, "displayName"),
                    stringField(object, "description"),
                    stringField(object, "category").isBlank() ? "misc" : stringField(object, "category"),
                    boolField(object, "enabled", true),
                    limit,
                    componentsJson));
        }
        return List.copyOf(products);
    }

    public static String toJson(List<ShopProduct> products) {
        JsonObject root = new JsonObject();
        JsonArray items = new JsonArray();
        for (ShopProduct product : products) {
            JsonObject object = new JsonObject();
            object.addProperty("productId", product.productId());
            object.addProperty("item", product.itemId());
            object.addProperty("count", product.count());
            object.addProperty("price", product.price());
            object.addProperty("displayName", product.displayName());
            object.addProperty("description", product.description());
            object.addProperty("category", product.category());
            object.addProperty("enabled", product.enabled());
            object.addProperty("perPlayerLimit", product.perPlayerLimit());
            if (product.componentsJson() != null && !product.componentsJson().isBlank()) {
                try {
                    object.add("components", JsonParser.parseString(product.componentsJson()));
                } catch (RuntimeException ignored) {
                    // Invalid component JSON is handled/rejected on the server validation path.
                }
            }
            items.add(object);
        }
        root.add("items", items);
        return root.toString();
    }

    private static String stringField(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }

    private static int intField(JsonObject object, String key, int fallback) {
        try {
            JsonElement element = object.get(key);
            return element != null && element.isJsonPrimitive() ? element.getAsInt() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static boolean boolField(JsonObject object, String key, boolean fallback) {
        try {
            JsonElement element = object.get(key);
            return element != null && element.isJsonPrimitive() ? element.getAsBoolean() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
