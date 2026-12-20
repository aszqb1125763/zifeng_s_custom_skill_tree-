package org.zifeng.skilltree.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.zifeng.skilltree.client.ClientShopState;
import org.zifeng.skilltree.client.ClientTrialCoinState;
import org.zifeng.skilltree.network.ModNetwork;
import org.zifeng.skilltree.network.ShopPurchaseResultS2CPacket;
import org.zifeng.skilltree.network.ShopPurchaseC2SPacket;
import org.zifeng.skilltree.shop.ShopProduct;

import java.util.List;

/**
 * 技能树商店子界面（目标 8）。
 * 只负责展示服务端下发的目录并提交 productId + count；价格/物品/扣款由服务端决定。
 */
public class TrialShopSubScreen extends SkillSubScreen {
    private static final int ROW_HEIGHT = 50;
    private static final int HEADER_HEIGHT = 22;
    private static final int FOOTER_HEIGHT = 32;
    private int scroll = 0;
    private long lastPurchaseMillis = -1000L;

    public TrialShopSubScreen(SkillTreeScreen parent) {
        super(parent);
        this.posKey = null;
        ClientShopState.clearPurchaseResult();
    }

    @Override
    public void init(int screenWidth, int screenHeight) {
        panelW = Math.min(380, Math.max(280, screenWidth - 16));
        panelH = Math.min(280, Math.max(190, screenHeight - 30));
        panelX = (screenWidth - panelW) / 2;
        panelY = Math.max(8, (screenHeight - panelH) / 2);
        super.init(screenWidth, screenHeight);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui, int mouseX, int mouseY) {
        renderPanelBase(gui, t("shop_title"), mouseX, mouseY);
        Font font = parent.font();
        int contentTop = panelY + TITLE_BAR_H + 2;
        int contentBottom = panelY + panelH - FOOTER_HEIGHT;
        int listTop = contentTop + HEADER_HEIGHT;
        int listBottom = contentBottom;

        // 余额与滚动提示。
        String balance = Component.translatable("ui.zifeng_s_custom_skill_tree.shop_balance",
                ClientTrialCoinState.getBalance()).getString();
        gui.text(font, balance, panelX + 8, contentTop + 4, 0xFFFFD700, false);
        String scrollHint = t("shop_scroll");
        gui.text(font, scrollHint, panelX + panelW - 8 - font.width(scrollHint),
                contentTop + 4, 0xFF9FB8CC, false);

        List<ShopProduct> products = ClientShopState.products();
        if (products.isEmpty()) {
            String empty = t("shop_empty");
            gui.text(font, empty, panelX + (panelW - font.width(empty)) / 2,
                    listTop + 30, 0xFFAAAAAA, false);
        } else {
            int visibleHeight = Math.max(ROW_HEIGHT, listBottom - listTop);
            int maxScroll = Math.max(0, products.size() * ROW_HEIGHT - visibleHeight);
            scroll = Math.max(0, Math.min(maxScroll, scroll));
            parent.enableScissorLayout(gui, panelX + 5, listTop, panelX + panelW - 5, listBottom);
            try {
                int y = listTop - scroll;
                for (int i = 0; i < products.size(); i++) {
                    int rowTop = y + i * ROW_HEIGHT;
                    int rowBottom = rowTop + ROW_HEIGHT - 2;
                    if (rowBottom < listTop || rowTop > listBottom) {
                        continue;
                    }
                    renderRow(gui, font, products.get(i), rowTop, listTop, listBottom, mouseX, mouseY, i);
                }
            } finally {
                gui.disableScissor();
            }
        }

        // 底部：优先展示最近一次购买结果，没有结果时展示两行说明。
        int footerY = contentBottom + 4;
        ShopPurchaseResultS2CPacket result = ClientShopState.lastResult();
        if (result == null) {
            drawWrappedFooter(gui, font, t("shop_hint"), panelX + 8, footerY, panelW - 16, 0xFF9FB8CC);
            drawWrappedFooter(gui, font, t("shop_hint2"), panelX + 8, footerY + 11, panelW - 16, 0xFF8296AA);
        } else {
            Component first = null;
            Component second = null;
            int firstColor = 0xFFFF6B6B;
            switch (result.code()) {
                case ShopPurchaseResultS2CPacket.RESULT_SUCCESS -> {
                    ShopProduct product = ClientShopState.findProduct(result.productId());
                    Component itemName;
                    int totalItems;
                    if (product == null) {
                        itemName = Component.literal(result.productId());
                        totalItems = result.count();
                    } else {
                        ItemStack preview = stackFor(product);
                        itemName = preview.isEmpty() ? Component.literal(result.productId()) : preview.getHoverName();
                        totalItems = product.count() * result.count();
                    }
                    first = Component.translatable("chat.zifeng_s_custom_skill_tree.shop_buy_success",
                            itemName, totalItems, result.totalCost(), result.balance());
                    firstColor = 0xFF55FF55;
                    if (result.dropped()) {
                        second = Component.translatable("chat.zifeng_s_custom_skill_tree.shop_buy_dropped");
                    }
                }
                case ShopPurchaseResultS2CPacket.RESULT_NO_BALANCE ->
                        first = Component.translatable("chat.zifeng_s_custom_skill_tree.shop_no_balance",
                                result.totalCost(), result.balance());
                case ShopPurchaseResultS2CPacket.RESULT_UNKNOWN ->
                        first = Component.translatable("chat.zifeng_s_custom_skill_tree.shop_unknown");
                case ShopPurchaseResultS2CPacket.RESULT_DISABLED ->
                        first = Component.translatable("chat.zifeng_s_custom_skill_tree.shop_disabled");
                case ShopPurchaseResultS2CPacket.RESULT_LIMIT ->
                        first = Component.translatable("chat.zifeng_s_custom_skill_tree.shop_limit");
                case ShopPurchaseResultS2CPacket.RESULT_LOCKED ->
                        first = Component.translatable("chat.zifeng_s_custom_skill_tree.shop_locked");
                default -> first = Component.translatable("chat.zifeng_s_custom_skill_tree.shop_invalid");
            }
            if (first != null) {
                drawWrappedFooter(gui, font, first.getString(), panelX + 8, footerY,
                        panelW - 16, firstColor);
            }
            if (second != null) {
                drawWrappedFooter(gui, font, second.getString(), panelX + 8, footerY + 11,
                        panelW - 16, 0xFFFFD700);
            } else {
                drawWrappedFooter(gui, font, t("shop_hint2"), panelX + 8, footerY + 11,
                        panelW - 16, 0xFF8296AA);
            }
        }
    }

    private void renderRow(GuiGraphicsExtractor gui, Font font, ShopProduct product, int rowTop, int listTop,
                           int listBottom, int mouseX, int mouseY, int index) {
        int clipTop = Math.max(rowTop, listTop);
        int clipBottom = Math.min(rowTop + ROW_HEIGHT - 2, listBottom);
        if (clipBottom <= clipTop) {
            return;
        }
        boolean enabled = product.enabled();
        int x0 = panelX + 6;
        int x1 = panelX + panelW - 6;
        boolean rowHover = mouseX >= x0 && mouseX <= x1 && mouseY >= rowTop && mouseY <= rowTop + ROW_HEIGHT - 2;
        int bg = rowHover && enabled ? 0xFF1D3447 : (index % 2 == 0 ? 0xFF121B25 : 0xFF16212D);
        gui.fill(x0, rowTop, x1, rowTop + ROW_HEIGHT - 2, bg);
        if (rowHover && enabled) {
            gui.fill(x0, rowTop, x0 + 2, rowTop + ROW_HEIGHT - 2, 0xFF66CCFF);
        }

        ItemStack stack = stackFor(product);
        if (!enabled) {
            stack = new ItemStack(Items.BARRIER);
        }
        gui.item(stack, x0 + 6, rowTop + 7);

        int textX = x0 + 30;
        int textWidth = Math.max(80, (x1 - textX) - 60);
        Component name = product.displayName().isBlank()
                ? stack.getHoverName() : resolveText(product.displayName(), "");
        gui.text(font, font.plainSubstrByWidth(name.getString(), textWidth), textX, rowTop + 4,
                enabled ? 0xFFFFFFFF : 0xFF6E7B88, false);

        List<net.minecraft.util.FormattedCharSequence> descLines =
                font.split(resolveText(product.description(), ""), textWidth);
        if (!descLines.isEmpty()) {
            int descColor = enabled ? 0xFF9FB8CC : 0xFF5E6B78;
            gui.text(font, descLines.get(0), textX, rowTop + 15, descColor, false);
            if (descLines.size() > 1) {
                gui.text(font, descLines.get(1), textX, rowTop + 25, descColor, false);
            }
        }

        int priceY = rowTop + 39;
        String price = Component.translatable("ui.zifeng_s_custom_skill_tree.shop_price", product.price()).getString();
        gui.text(font, price, textX, priceY, 0xFFFFD700, false);
        if (product.perPlayerLimit() > 0) {
            String limit = Component.translatable("ui.zifeng_s_custom_skill_tree.shop_limit",
                    product.perPlayerLimit()).getString();
            gui.text(font, limit, textX + font.width(price) + 6, priceY, 0xFF9FB8CC, false);
        }

        int buttonW = 50;
        int buttonH = 16;
        int buttonX = x1 - buttonW - 4;
        int buttonY = rowTop + 17;
        boolean buttonHover = mouseX >= buttonX && mouseX <= buttonX + buttonW
                && mouseY >= buttonY && mouseY <= buttonY + buttonH;
        boolean buttonEnabled = enabled;
        int buttonBg = !buttonEnabled ? 0xFF2A3038 : (buttonHover ? 0xFF3A78A8 : 0xFF24476E);
        int buttonBorder = !buttonEnabled ? 0xFF535E69 : 0xFF87CEEB;
        gui.fill(buttonX, buttonY, buttonX + buttonW, buttonY + 1, buttonBorder);
        gui.fill(buttonX, buttonY + buttonH - 1, buttonX + buttonW, buttonY + buttonH, buttonBorder);
        gui.fill(buttonX, buttonY, buttonX + 1, buttonY + buttonH, buttonBorder);
        gui.fill(buttonX + buttonW - 1, buttonY, buttonX + buttonW, buttonY + buttonH, buttonBorder);
        gui.fill(buttonX + 1, buttonY + 1, buttonX + buttonW - 1, buttonY + buttonH - 1, buttonBg);
        String buttonText = buttonEnabled ? t("shop_buy") : t("shop_disabled");
        gui.text(font, buttonText,
                buttonX + (buttonW - font.width(buttonText)) / 2,
                buttonY + 4, buttonEnabled ? 0xFFFFFFFF : 0xFF8A949E, false);
    }

    private void drawWrappedFooter(GuiGraphicsExtractor gui, Font font, String text, int x, int y, int width, int color) {
        String line = font.plainSubstrByWidth(text, width);
        gui.text(font, line, x, y, color, false);
    }

    private ItemStack stackFor(ShopProduct product) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (level != null) {
            ItemStack stack = org.zifeng.skilltree.shop.ShopItemStacks.preview(product, level.registryAccess());
            if (!stack.isEmpty()) {
                return stack;
            }
        }
        net.minecraft.resources.Identifier location = net.minecraft.resources.Identifier.tryParse(product.itemId());
        Item item = location == null ? null : BuiltInRegistries.ITEM.getValue(location);
        return new ItemStack(item == null || item == Items.AIR ? Items.BARRIER : item);
    }

    private Component resolveText(String value, String fallbackKey) {
        if (value == null || value.isBlank()) {
            return fallbackKey == null || fallbackKey.isBlank()
                    ? Component.empty() : Component.translatable(fallbackKey);
        }
        if (value.startsWith("item.") || value.startsWith("shop.") || value.startsWith("tooltip.")
                || value.startsWith("ui.") || value.startsWith("chat.")) {
            return Component.translatable(value);
        }
        return Component.literal(value);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        final double mouseX = event.x();
        final double mouseY = event.y();
        final int button = event.button();
        if (super.mouseClicked(org.zifeng.skilltree.client.InputEvents.mouse(mouseX, mouseY, button), doubleClick)) {
            return true;
        }
        if (button == 0 && isCloseBtnHit(mouseX, mouseY)) {
            parent.closeSubScreen();
            return true;
        }
        if (button == 0) {
            List<ShopProduct> products = ClientShopState.products();
            int contentTop = panelY + TITLE_BAR_H + 2 + HEADER_HEIGHT;
            int listBottom = panelY + panelH - FOOTER_HEIGHT;
            if (mouseY < contentTop || mouseY > listBottom) {
                return true;
            }
            int y = contentTop - scroll;
            for (int i = 0; i < products.size(); i++) {
                ShopProduct product = products.get(i);
                int rowTop = y + i * ROW_HEIGHT;
                if (rowTop + ROW_HEIGHT - 2 < contentTop || rowTop > listBottom) {
                    continue;
                }
                int x1 = panelX + panelW - 6;
                int buttonX = x1 - 50 - 4;
                int buttonY = rowTop + 17;
                if (mouseX >= buttonX && mouseX <= buttonX + 50
                        && mouseY >= buttonY && mouseY <= buttonY + 16) {
                    if (product.enabled()) {
                        attemptBuy(product);
                    }
                    return true;
                }
            }
        }
        return true;
    }

    private void attemptBuy(ShopProduct product) {
        long now = System.currentTimeMillis();
        if (now - lastPurchaseMillis < 300L) {
            return;
        }
        lastPurchaseMillis = now;
        ModNetwork.sendToServer(new ShopPurchaseC2SPacket(product.productId(), 1));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        final double delta = scrollY;
        int step = net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? 3 : 1;
        scroll -= (int) (Math.signum(delta) * step) * ROW_HEIGHT;
        scroll = Math.max(0, scroll);
        return true;
    }
}
