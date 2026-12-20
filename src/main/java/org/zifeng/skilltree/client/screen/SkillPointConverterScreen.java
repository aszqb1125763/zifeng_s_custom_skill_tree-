package org.zifeng.skilltree.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import org.zifeng.skilltree.Config;
import org.zifeng.skilltree.init.ModMenus;
import org.zifeng.skilltree.menu.SkillPointConverterMenu;
import org.zifeng.skilltree.network.ConverterRateC2SPacket;
import org.zifeng.skilltree.network.ConverterUnlimitedC2SPacket;

/**
 * 技能点转换机界面（2026-12-20 第四轮界面反馈后重构）。
 *
 * <p>与星能信标共用 {@link MachineUi} 的浅灰石质窗口、按钮与文字体系：
 * 进度条/输入速率/开关在左侧，机器状态在右侧竖向分区。
 * 输入速率仍使用专属数字输入框，回车提交；无限制输入按钮位于速率框下方。
 *
 * <p><b>26.1.2 适配</b>：{@code renderBg} → {@link #extractBackground}，
 * {@code GuiGraphics} → {@code GuiGraphicsExtractor}，键盘/鼠标回调改为
 * {@code KeyEvent}/{@code MouseButtonEvent}；布局与 1.21.1 相同。
 */
public class SkillPointConverterScreen extends AbstractContainerScreen<SkillPointConverterMenu> {
    private static final int LEFT_W = 206;
    private static final int SIDEBAR_X_OFFSET = 234;
    private static final int SIDEBAR_W = 112;

    private static String t(String key) {
        return Component.translatable("ui.zifeng_s_custom_skill_tree." + key).getString();
    }

    /** 无限制输入按钮区域（屏幕坐标）。 */
    private int btnX = 0, btnY = 0, btnW = 0, btnH = 18;
    private EditBox rateBox;
    private int rateBoxX = 0, rateBoxY = 0, rateBoxW = 160;
    private Boolean localUnlimited = null;
    private Long localRate = null;

    private boolean currentUnlimited() {
        return localUnlimited != null ? localUnlimited : menu.isUnlimitedInput();
    }

    public SkillPointConverterScreen(SkillPointConverterMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, 360, 210);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        super.init();
        int x = (width - imageWidth) / 2;
        int y = (height - imageHeight) / 2;
        rateBoxX = x + 14;
        rateBoxY = y + 57;
        rateBox = new EditBox(font, rateBoxX, rateBoxY, rateBoxW, 14,
                Component.translatable("ui.zifeng_s_custom_skill_tree.conv_rate"));
        rateBox.setTextShadow(false);
        rateBox.setValue(String.valueOf(menu.getInputRate()));
        rateBox.setMaxLength(13);
        rateBox.setFilter(s -> s.matches("\\d*"));
        addRenderableWidget(rateBox);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gg, int mouseX, int mouseY, float a) {
        super.extractBackground(gg, mouseX, mouseY, a);
        int x = (width - imageWidth) / 2;
        int y = (height - imageHeight) / 2;
        MachineUi.window(gg, x, y, imageWidth, imageHeight);
        MachineUi.title(gg, font, x, y, imageWidth, title.getString());

        int left = x + 14;

        // 左侧：累计转换、速率输入、开关、当前速率。
        int line = y + 27;
        String totalLine = t("conv_total") + " " + fmtBig(menu.getTotalConverted()) + " " + t("btn_pt");
        MachineUi.drawLeftFitted(gg, font, totalLine, left, line, LEFT_W, MachineUi.TEXT_VALUE);

        line = y + 45;
        MachineUi.drawLeftFitted(gg, font, t("conv_rate") + " (FE/t):", left, line, LEFT_W,
                MachineUi.TEXT_MUTED);
        line = y + 57;
        if (rateBox != null) {
            rateBoxX = left;
            rateBoxY = line;
            rateBox.setX(rateBoxX);
            rateBox.setY(rateBoxY);
            if (!rateBox.isFocused()) {
                long cur = localRate != null ? localRate : menu.getInputRate();
                rateBox.setValue(String.valueOf(cur));
            }
        }

        btnX = left;
        btnY = y + 78;
        btnW = LEFT_W;
        btnH = 18;
        boolean unlimited = currentUnlimited();
        boolean btnHovered = MachineUi.hovered(mouseX, mouseY, btnX, btnY, btnW, btnH);
        MachineUi.button(gg, btnX, btnY, btnW, btnH, btnHovered, unlimited, false);
        MachineUi.statusDot(gg, btnX + 8, btnY + 6, unlimited ? MachineUi.GOOD : 0xFF8A8A8A);
        String btnText = unlimited ? t("conv_ul_on") : t("conv_ul_off");
        MachineUi.drawLeftFitted(gg, font, btnText, btnX + 19, btnY + 5, btnW - 24,
                MachineUi.buttonTextColor(unlimited, false));

        line = y + 102;
        String rateText = unlimited ? t("conv_rate_unlimited")
                : t("conv_rate_now") + " " + fmtBig(menu.getInputRate()) + " FE/t";
        MachineUi.drawLeftFitted(gg, font, rateText, left, line, LEFT_W, MachineUi.TEXT_VALUE);

        if (!org.zifeng.skilltree.skill.SkillPointSource.CONVERTER.isEnabled()) {
            MachineUi.drawWrapped(gg, font, t("conv_source_disabled"), left, y + 118,
                    LEFT_W, 10, 3, MachineUi.BAD);
        }

        // 右侧机器状态竖列。
        int sideX = x + SIDEBAR_X_OFFSET;
        int sideY = y + 24;
        int sideH = 124;
        MachineUi.subPanel(gg, sideX, sideY, SIDEBAR_W, sideH);
        MachineUi.drawLeftFitted(gg, font, t("conv_attributes"), sideX + 8, sideY + 6,
                SIDEBAR_W - 16, MachineUi.TEXT);

        int row = sideY + 22;
        MachineUi.statusDot(gg, sideX + 9, row + 2, menu.isBound() ? MachineUi.GOOD : MachineUi.BAD);
        MachineUi.drawLeftFitted(gg, font, menu.isBound() ? t("conv_bound_short") : t("conv_unbound_short"),
                sideX + 20, row, SIDEBAR_W - 26, MachineUi.TEXT);

        row += 22;
        boolean blocked = menu.isRedstoneBlocked();
        MachineUi.statusDot(gg, sideX + 9, row + 2, blocked ? MachineUi.BAD : MachineUi.GOOD);
        MachineUi.drawLeftFitted(gg, font, blocked ? t("conv_redstone_off") : t("conv_running_short"),
                sideX + 20, row, SIDEBAR_W - 26, MachineUi.TEXT);

        row += 22;
        String modeLine = t("conv_mode") + ": " + (unlimited ? t("conv_mode_unlimited") : t("conv_mode_limited"));
        MachineUi.drawLeftFitted(gg, font, modeLine, sideX + 8, row, SIDEBAR_W - 16, MachineUi.TEXT_MUTED);

        row += 22;
        String costLine = t("conv_cost") + ": " + fmtBig(menu.getCurrentCost());
        MachineUi.drawLeftFitted(gg, font, costLine, sideX + 8, row, SIDEBAR_W - 16, MachineUi.TEXT_MUTED);

        // 底部能量转换进度条：与信标底部能量条的位置和读数井视觉保持一致。
        int pct = menu.getProgressPercent();
        String pctLine = t("conv_progress") + pct + "%";
        MachineUi.drawLeftFitted(gg, font, pctLine, left, y + 156, imageWidth - 28, MachineUi.TEXT);
        MachineUi.bar(gg, left, y + 168, imageWidth - 28, 11, pct / 100.0,
                Config.MACHINE_PROGRESS_COLOR.get());
    }

    /** 提交输入速率（回车/失焦调用）：解析数字并发送 C2S */
    private void applyRateInput() {
        if (rateBox == null) {
            return;
        }
        String text = rateBox.getValue().trim();
        if (text.isEmpty()) {
            rateBox.setValue(String.valueOf(menu.getInputRate()));
            return;
        }
        try {
            long rate = Long.parseLong(text);
            if (rate < 1) {
                rate = 1;
            }
            if (rate > 1_000_000_000_000L) {
                rate = 1_000_000_000_000L;
            }
            localRate = rate;
            org.zifeng.skilltree.network.ModNetwork.sendToServer(
                    new ConverterRateC2SPacket(menu.getBlockPos(), rate));
            rateBox.setValue(String.valueOf(rate));
        } catch (NumberFormatException ignored) {
            rateBox.setValue(String.valueOf(localRate != null ? localRate : menu.getInputRate()));
        }
    }

    /** 大数字缩写显示：中文用 京/万亿/亿/万，英文用 SI 标准 K/M/G/T/P。 */
    private static String fmtBig(long value) {
        boolean chinese = net.minecraft.client.Minecraft.getInstance().options.languageCode.startsWith("zh");
        if (chinese) {
            if (value >= 1_0000_0000_0000_0000L) {
                return String.format("%.2f%s", value / 1_0000_0000_0000_0000.0, t("unit_jing"));
            }
            if (value >= 1_000_000_000_000L) {
                return String.format("%.2f%s", value / 1_000_000_000_000.0, t("unit_trillion"));
            }
            if (value >= 100_000_000L) {
                return String.format("%.2f%s", value / 100_000_000.0, t("unit_hundred_million"));
            }
            if (value >= 10_000L) {
                return String.format("%.1f%s", value / 10_000.0, t("unit_ten_thousand"));
            }
            return String.valueOf(value);
        }
        if (value >= 1_000_000_000_000_000L) {
            return String.format("%.2fP", value / 1_000_000_000_000_000.0);
        }
        if (value >= 1_000_000_000_000L) {
            return String.format("%.2fT", value / 1_000_000_000_000.0);
        }
        if (value >= 1_000_000_000L) {
            return String.format("%.2fG", value / 1_000_000_000.0);
        }
        if (value >= 1_000_000L) {
            return String.format("%.2fM", value / 1_000_000.0);
        }
        if (value >= 1_000L) {
            return String.format("%.1fK", value / 1_000.0);
        }
        return String.valueOf(value);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        final int keyCode = event.key();
        if (rateBox != null && rateBox.isFocused()
                && (keyCode == 257 || keyCode == 335)) {
            applyRateInput();
            rateBox.setFocused(false);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        final double mouseX = event.x();
        final double mouseY = event.y();
        final int button = event.button();
        if (button == 0 && MachineUi.hovered(mouseX, mouseY, btnX, btnY, btnW, btnH)) {
            boolean next = !currentUnlimited();
            localUnlimited = next;
            org.zifeng.skilltree.network.ModNetwork.sendToServer(
                    new ConverterUnlimitedC2SPacket(menu.getBlockPos(), next));
            return true;
        }
        if (rateBox != null && rateBox.isFocused() && button == 0
                && !(mouseX >= rateBoxX && mouseX <= rateBoxX + rateBoxW
                && mouseY >= rateBoxY && mouseY <= rateBoxY + 14)) {
            applyRateInput();
        }
        return super.mouseClicked(org.zifeng.skilltree.client.InputEvents.mouse(mouseX, mouseY, button), doubleClick);
    }

    @Override
    public void removed() {
        if (rateBox != null && rateBox.isFocused()) {
            applyRateInput();
        }
        super.removed();
    }

    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.SKILL_POINT_CONVERTER.get(), SkillPointConverterScreen::new);
    }
}
