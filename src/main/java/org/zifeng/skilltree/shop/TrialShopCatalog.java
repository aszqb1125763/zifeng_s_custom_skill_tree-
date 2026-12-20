package org.zifeng.skilltree.shop;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.FMLPaths;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.network.ModNetwork;
import org.zifeng.skilltree.network.ShopCatalogS2CPacket;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 服务端权威商店目录。
 * 默认从 config/zifeng_s_custom_skill_tree_shop.json 读取；不存在时写出 jar 内默认目录。
 * 目录通过 S2C 包发给客户端展示，客户端不直接相信本地目录用于购买结算。
 */
public final class TrialShopCatalog {
    public static final String CONFIG_FILE_NAME = "zifeng_s_custom_skill_tree_shop.json";
    private static final String DEFAULT_RESOURCE = "/shop/default_catalog.json";
    /**
     * 2026-12-20 之前的四件试炼商品默认目录（15/90/120/180）。只有文件内容与它完全一致
     * （仅忽略 CRLF/LF）时才升级为新默认价格，避免覆盖包作者自定义的商品或价格。
     */
    private static final String LEGACY_DEFAULT_SHA256 =
            "9665EB23837240B6C9BC81B739271BD7E6426C3EE586DDF3B8010ACFB79625CE";
    private static volatile List<ShopProduct> products = List.of();
    private static volatile String normalizedJson = "";
    private static volatile boolean loaded = false;

    private TrialShopCatalog() {
    }

    public static synchronized int reload(HolderLookup.Provider registries) {
        Path directory = FMLPaths.CONFIGDIR.get();
        Path file = directory.resolve(CONFIG_FILE_NAME);
        try {
            Files.createDirectories(directory);
            migrateLegacyDefault(file);
            if (!Files.exists(file)) {
                writeDefault(file);
            }
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            List<ShopProduct> parsed = ShopCatalogCodec.parse(raw);
            List<ShopProduct> validated = new ArrayList<>();
            for (ShopProduct product : parsed) {
                var location = net.minecraft.resources.Identifier.tryParse(product.itemId());
                var shopItem = location == null ? null : BuiltInRegistries.ITEM.getValue(location);
                if (shopItem == null || shopItem == Items.AIR) {
                    SkillTreeMod.LOGGER.warn("[试炼商店] 跳过不存在的物品 {}（商品 {}）",
                            product.itemId(), product.productId());
                    continue;
                }
                if (!ShopItemStacks.isValid(product, registries)) {
                    SkillTreeMod.LOGGER.warn("[试炼商店] 跳过无效 components 的商品 {}（物品 {}）",
                            product.productId(), product.itemId());
                    continue;
                }
                validated.add(product);
            }
            products = List.copyOf(validated);
            normalizedJson = ShopCatalogCodec.toJson(products);
            loaded = true;
            SkillTreeMod.LOGGER.info("[试炼商店] 目录已加载：{} 个商品，文件={}", products.size(), file);
            return products.size();
        } catch (Exception e) {
            SkillTreeMod.LOGGER.error("[试炼商店] 目录读取失败，回退到内置默认目录：{}", e.toString());
            try {
                List<ShopProduct> fallback = ShopCatalogCodec.parse(defaultJson());
                products = List.copyOf(fallback);
                normalizedJson = ShopCatalogCodec.toJson(products);
            } catch (Exception fallbackError) {
                products = List.of();
                normalizedJson = ShopCatalogCodec.toJson(List.of());
                SkillTreeMod.LOGGER.error("[试炼商店] 内置默认目录也无法解析：{}", fallbackError.toString());
            }
            loaded = true;
            return products.size();
        }
    }

    private static void writeDefault(Path file) throws IOException {
        try (InputStream in = TrialShopCatalog.class.getResourceAsStream(DEFAULT_RESOURCE)) {
            if (in != null) {
                Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
                return;
            }
        }
        Files.writeString(file, defaultJson(), StandardCharsets.UTF_8);
    }

    private static void migrateLegacyDefault(Path file) {
        if (!Files.exists(file)) {
            return;
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
            String digest = sha256Hex(text.getBytes(StandardCharsets.UTF_8));
            if (!LEGACY_DEFAULT_SHA256.equalsIgnoreCase(digest)) {
                return;
            }
            writeDefault(file);
            SkillTreeMod.LOGGER.info("[试炼商店] 检测到未修改的旧默认目录，已同步新默认价格；自定义目录不受影响");
        } catch (Exception e) {
            SkillTreeMod.LOGGER.warn("[试炼商店] 旧默认目录价格迁移失败，将按当前文件继续：{}", e.toString());
        }
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder out = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            out.append(Character.forDigit((b >> 4) & 0xF, 16));
            out.append(Character.forDigit(b & 0xF, 16));
        }
        return out.toString();
    }

    private static String defaultJson() {
        return "{\"items\":[{\"productId\":\"stardust_flask\","
                + "\"item\":\"zifeng_s_custom_skill_tree:stardust_flask\",\"count\":1,\"price\":30,"
                + "\"displayName\":\"item.zifeng_s_custom_skill_tree.stardust_flask\","
                + "\"description\":\"shop.zifeng_s_custom_skill_tree.stardust_flask.desc\","
                + "\"category\":\"consumable\",\"enabled\":true,\"perPlayerLimit\":0}]}";
    }

    public static List<ShopProduct> products() {
        return products;
    }

    public static String normalizedJson() {
        return normalizedJson;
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

    public static void sendCatalog(ServerPlayer player) {
        if (player != null) {
            if (!loaded) {
                reload(player.level().registryAccess());
            }
            ModNetwork.sendToPlayer(player, new ShopCatalogS2CPacket(normalizedJson));
        }
    }

    public static void broadcast(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendCatalog(player);
        }
    }
}
