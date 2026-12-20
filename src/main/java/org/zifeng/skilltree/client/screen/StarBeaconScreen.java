package org.zifeng.skilltree.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import org.zifeng.skilltree.Config;
import org.zifeng.skilltree.beacon.StarBeaconAbility;
import org.zifeng.skilltree.init.ModMenus;
import org.zifeng.skilltree.menu.StarBeaconMenu;
import org.zifeng.skilltree.network.ModNetwork;
import org.zifeng.skilltree.network.StarBeaconActionC2SPacket;

/**
 * 星能信标管理界面。
 *
 * <p>2026-12-20 第四轮界面反馈后重构：采用 {@link MachineUi} 的浅灰石质窗口，
 * 左侧为状态/半径/开关，右侧为竖向可投射能力区，底部为能量条与信息行。
 * 客户端只发送动作；服务端重新校验权限、距离与能力资格。
 *
 * <p><b>26.1.2 适配</b>：{@code renderBg} → {@link #extractBackground}，
 * {@code GuiGraphics} → {@code GuiGraphicsExtractor}，点击事件使用
 * {@code MouseButtonEvent}；布局与 854×480 下的尺寸约束与 1.21.1 一致。
 */
public class StarBeaconScreen extends AbstractContainerScreen<StarBeaconMenu> {
    private static final int ABILITY_BTN_W = 96;
    private static final int ABILITY_BTN_H = 20;
    private static final int RADIUS_BTN_W = 64;
    private static final int RADIUS_BTN_H = 18;
    private static final int TOGGLE_W = 100;
    private static final int TOGGLE_H = 20;
    private static final int LEFT_W = 210;
    private static final int SIDEBAR_X_OFFSET = 234;
    private static final int SIDEBAR_W = 112;

    private int abilityX;
    private int abilityY;
    private int radiusX;
    private int radiusY;
    private int toggleX;
    private int toggleY;

    public StarBeaconScreen(StarBeaconMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 360, 210);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    private static String t(String key) {
        return Component.translatable("ui.zifeng_s_custom_skill_tree." + key).getString();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gg, int mouseX, int mouseY, float a) {
        super.extractBackground(gg, mouseX, mouseY, a);
        int x = (width - imageWidth) / 2;
        int y = (height - imageHeight) / 2;
        MachineUi.window(gg, x, y, imageWidth, imageHeight);
        MachineUi.title(gg, font, x, y, imageWidth, title.getString());

        int left = x + 14;
        int line = y + 27;

        // 状态行：小状态点 + 文本，不再使用大面积红/绿文字。
        int status = menu.getStatus();
        int statusColor = switch (status) {
            case 4 -> MachineUi.GOOD;
            case 2, 3 -> MachineUi.WARN;
            default -> MachineUi.BAD;
        };
        MachineUi.statusDot(gg, left, line + 2, statusColor);
        String statusText = t("beacon_status") + ": " + t("beacon_status_" + status);
        MachineUi.drawLeftFitted(gg, font, statusText, left + 11, line, LEFT_W - 11, MachineUi.TEXT);

        // 作用半径：三枚标准灰色按钮。
        line = y + 47;
        MachineUi.drawLeftFitted(gg, font, t("beacon_radius"), left, line, LEFT_W, MachineUi.TEXT_MUTED);
        radiusX = left;
        radiusY = line + 12;
        int[] radii = {Config.BEACON_RADIUS_TIER_1.get(), Config.BEACON_RADIUS_TIER_2.get(),
                Config.BEACON_RADIUS_TIER_3.get()};
        for (int i = 0; i < 3; i++) {
            int bx = radiusX + i * (RADIUS_BTN_W + 4);
            boolean selected = menu.getRadiusTier() == i;
            boolean hovered = MachineUi.hovered(mouseX, mouseY, bx, radiusY, RADIUS_BTN_W, RADIUS_BTN_H);
            MachineUi.button(gg, bx, radiusY, RADIUS_BTN_W, RADIUS_BTN_H, hovered, selected, false);
            String label = radii[i] + t("beacon_blocks");
            MachineUi.drawCenteredFitted(gg, font, label, bx + RADIUS_BTN_W / 2, radiusY + 5,
                    RADIUS_BTN_W - 8, MachineUi.buttonTextColor(selected, false));
        }

        // 启停按钮：选中时用统一的青灰选中色 + 绿色状态点，不整块高饱和绿。
        toggleX = left;
        toggleY = radiusY + RADIUS_BTN_H + 10;
        boolean on = menu.isEnabled();
        boolean toggleHover = MachineUi.hovered(mouseX, mouseY, toggleX, toggleY, TOGGLE_W, TOGGLE_H);
        MachineUi.button(gg, toggleX, toggleY, TOGGLE_W, TOGGLE_H, toggleHover, on, false);
        MachineUi.statusDot(gg, toggleX + 8, toggleY + 7, on ? MachineUi.GOOD : 0xFF8A8A8A);
        String toggleLabel = on ? t("beacon_on") : t("beacon_off");
        MachineUi.drawLeftFitted(gg, font, toggleLabel, toggleX + 19, toggleY + 6, TOGGLE_W - 24,
                MachineUi.buttonTextColor(on, false));

        // 长说明不再单行冲出版面，而是按宽度折成最多三行。
        MachineUi.drawWrapped(gg, font, t("beacon_hint"), left, radiusY + RADIUS_BTN_H + 36,
                LEFT_W, 10, 3, MachineUi.TEXT_MUTED);

        // 右侧能力区：竖向列表；该档可用/不可用时通过按钮禁用与 Lv 文本区分。
        int sideX = x + SIDEBAR_X_OFFSET;
        int sideY = y + 24;
        int sideH = 124;
        MachineUi.subPanel(gg, sideX, sideY, SIDEBAR_W, sideH);
        MachineUi.drawLeftFitted(gg, font, t("beacon_abilities"), sideX + 8, sideY + 6,
                SIDEBAR_W - 16, MachineUi.TEXT);
        abilityX = sideX + 8;
        abilityY = sideY + 20;
        StarBeaconAbility[] abilities = StarBeaconAbility.values();
        int availableCount = 0;
        for (int i = 0; i < abilities.length; i++) {
            StarBeaconAbility ability = abilities[i];
            int level = menu.getAbilityLevel(ability);
            boolean available = level > 0;
            if (available) {
                availableCount++;
            }
            boolean selected = menu.getAbility() == ability;
            int bx = abilityX;
            int by = abilityY + i * 24;
            boolean hovered = MachineUi.hovered(mouseX, mouseY, bx, by, ABILITY_BTN_W, ABILITY_BTN_H);
            MachineUi.button(gg, bx, by, ABILITY_BTN_W, ABILITY_BTN_H, hovered, selected && available, !available);
            String label = Component.translatable(ability.translationKey()).getString()
                    + (available ? " Lv." + level : " ×");
            MachineUi.drawLeftFitted(gg, font, label, bx + 7, by + 6, ABILITY_BTN_W - 14,
                    MachineUi.buttonTextColor(selected && available, !available));
        }
        // 可用数量在侧栏底部显示；能量条下方另显示当前启用项数。
        MachineUi.drawLeftFitted(gg, font,
                String.format(t("beacon_available_count"), availableCount, abilities.length),
                abilityX, sideY + sideH - 16, ABILITY_BTN_W, MachineUi.TEXT_MUTED);

        // 底部能量区：能量条 + 数值 + 耗能/已启用项。
        int barX = left;
        int barY = y + 168;
        int barW = imageWidth - 28;
        int barH = 11;
        MachineUi.drawLeftFitted(gg, font, t("beacon_fe"), left, y + 156, 40, MachineUi.TEXT);
        String energyText = menu.getEnergy() + " / " + menu.getCapacity() + " FE";
        MachineUi.drawRightFitted(gg, font, energyText, x + imageWidth - 14, y + 156, 260,
                MachineUi.TEXT_VALUE);
        double ratio = menu.getCapacity() <= 0 ? 0.0 : (double) menu.getEnergy() / menu.getCapacity();
        MachineUi.bar(gg, barX, barY, barW, barH, ratio, Config.MACHINE_PROGRESS_COLOR.get());

        int cost = Config.BEACON_ENERGY_PER_TICK.get() * (menu.getRadiusTier() + 1);
        boolean activeAbilityReady = menu.getAbility() != null
                && menu.getAbilityLevel(menu.getAbility()) > 0;
        int activeCount = (menu.isEnabled() && activeAbilityReady) ? 1 : 0;
        String info = t("beacon_cost") + " " + cost + " FE/t   "
                + String.format(t("beacon_enabled_count"), activeCount);
        MachineUi.drawLeftFitted(gg, font, info, left, y + 184, barW, MachineUi.TEXT_MUTED);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        final double mouseX = event.x();
        final double mouseY = event.y();
        final int button = event.button();
        if (button == 0) {
            StarBeaconAbility[] abilities = StarBeaconAbility.values();
            for (int i = 0; i < abilities.length; i++) {
                int bx = abilityX;
                int by = abilityY + i * 24;
                if (MachineUi.hovered(mouseX, mouseY, bx, by, ABILITY_BTN_W, ABILITY_BTN_H)) {
                    if (menu.getAbilityLevel(abilities[i]) > 0) {
                        ModNetwork.sendToServer(new StarBeaconActionC2SPacket(
                                menu.getBlockPos(), 0, abilities[i].ordinal()));
                    }
                    return true;
                }
            }
            for (int i = 0; i < 3; i++) {
                int bx = radiusX + i * (RADIUS_BTN_W + 4);
                if (MachineUi.hovered(mouseX, mouseY, bx, radiusY, RADIUS_BTN_W, RADIUS_BTN_H)) {
                    ModNetwork.sendToServer(new StarBeaconActionC2SPacket(menu.getBlockPos(), 1, i));
                    return true;
                }
            }
            if (MachineUi.hovered(mouseX, mouseY, toggleX, toggleY, TOGGLE_W, TOGGLE_H)) {
                ModNetwork.sendToServer(new StarBeaconActionC2SPacket(
                        menu.getBlockPos(), 2, menu.isEnabled() ? 0 : 1));
                return true;
            }
        }
        return super.mouseClicked(org.zifeng.skilltree.client.InputEvents.mouse(mouseX, mouseY, button), doubleClick);
    }

    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.STAR_BEACON.get(), StarBeaconScreen::new);
    }
}
