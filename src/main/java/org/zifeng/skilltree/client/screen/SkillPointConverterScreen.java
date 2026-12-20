package org.zifeng.skilltree.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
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
 * <p>1.20.1 适配：EditBox 不支持去投影开关，沿用 {@link SkillSearchBox} 承载输入，
 * 深色读数井与边框由本界面借助 {@link MachineUi} 自绘。
 */
public class SkillPointConverterScreen extends AbstractContainerScreen<SkillPointConverterMenu> {
    private static final int LEFT_W = 206;
    private static final int SIDEBAR_X_OFFSET = 234;
    private static final int SIDEBAR_W = 112;
    /** 输入框可视框高度（与 SkillSearchBox 的内层文字区换算保持一致） */
    private static final int RATE_BOX_FRAME_H = 14;
    /** 文字区相对可视框的左内缩（沿用原版 bordered 时为 4px 的视觉对齐） */
    private static final int RATE_TEXT_INSET_X = 4;
    /** 文字区相对可视框的上内缩 */
    private static final int RATE_TEXT_INSET_Y = 3;

    private static String t(String key) {
        return Component.translatable("ui.zifeng_s_custom_skill_tree." + key).getString();
    }

    /** 无限制输入按钮区域（屏幕坐标）。 */
    private int btnX = 0, btnY = 0, btnW = 0, btnH = 18;
    private SkillSearchBox rateBox;
    private int rateBoxX = 0, rateBoxY = 0, rateBoxW = 160;
    private Boolean localUnlimited = null;
    private Long localRate = null;

    private boolean currentUnlimited() {
        return localUnlimited != null ? localUnlimited : menu.isUnlimitedInput();
    }

    public SkillPointConverterScreen(SkillPointConverterMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 360;
        this.imageHeight = 210;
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
        rateBoxW = 160;
        rateBox = new SkillSearchBox(font,
                rateBoxX + RATE_TEXT_INSET_X - SkillSearchBox.PAD_X,
                rateBoxY + RATE_TEXT_INSET_Y - SkillSearchBox.PAD_Y,
                (rateBoxW - 8) + SkillSearchBox.PAD_X,
                8 + SkillSearchBox.PAD_Y * 2,
                0, t("conv_rate"), 0xFFF1F1F1, 0xFF8A8A8A);
        rateBox.setValue(String.valueOf(menu.getInputRate()));
        rateBox.setMaxLength(13);
        rateBox.setFilter(s -> s.matches("\\d*"));
        addRenderableWidget(rateBox);
    }

    /** 把输入框（内层文字区）对齐到可视框；可视框位置在 renderBg 中每帧重算。 */
    private void syncRateBoxPos() {
        if (rateBox == null) {
            return;
        }
        rateBox.setX(rateBoxX + RATE_TEXT_INSET_X - SkillSearchBox.PAD_X);
        rateBox.setY(rateBoxY + RATE_TEXT_INSET_Y - SkillSearchBox.PAD_Y);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(guiGraphics);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        renderTooltip(guiGraphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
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
            syncRateBoxPos();
            // 深色读数井 + 边框：输入框本体只负责文字/光标/选区，避免投影画在浅色面板上。
            MachineUi.inset(gg, rateBoxX - 1, rateBoxY - 1, rateBoxW + 2, RATE_BOX_FRAME_H + 2);
            if (rateBox.isFocused()) {
                gg.fill(rateBoxX - 2, rateBoxY - 2, rateBoxX + rateBoxW + 2, rateBoxY - 1,
                        0xFFFFFFFF);
                gg.fill(rateBoxX - 2, rateBoxY + RATE_BOX_FRAME_H + 1,
                        rateBoxX + rateBoxW + 2, rateBoxY + RATE_BOX_FRAME_H + 2, 0xFFFFFFFF);
                gg.fill(rateBoxX - 2, rateBoxY - 2, rateBoxX - 1,
                        rateBoxY + RATE_BOX_FRAME_H + 2, 0xFFFFFFFF);
                gg.fill(rateBoxX + rateBoxW + 1, rateBoxY - 2, rateBoxX + rateBoxW + 2,
                        rateBoxY + RATE_BOX_FRAME_H + 2, 0xFFFFFFFF);
            }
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
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (rateBox != null && rateBox.isFocused()
                && (keyCode == 257 || keyCode == 335)) {
            applyRateInput();
            rateBox.setFocused(false);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && MachineUi.hovered(mouseX, mouseY, btnX, btnY, btnW, btnH)) {
            boolean next = !currentUnlimited();
            localUnlimited = next;
            org.zifeng.skilltree.network.ModNetwork.sendToServer(
                    new ConverterUnlimitedC2SPacket(menu.getBlockPos(), next));
            return true;
        }
        if (rateBox != null && rateBox.isFocused() && button == 0
                && !(mouseX >= rateBoxX && mouseX <= rateBoxX + rateBoxW
                && mouseY >= rateBoxY && mouseY <= rateBoxY + RATE_BOX_FRAME_H)) {
            applyRateInput();
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void removed() {
        if (rateBox != null && rateBox.isFocused()) {
            applyRateInput();
        }
        super.removed();
    }

    public static void registerScreens(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        // ⚠️ 1.20.1：MenuScreens.register 必须在 FMLClientSetupEvent（注册表冻结后）调用，
        //    构造阶段调用会 RegistryObject.get() 崩溃（注册表未填充）
        net.minecraft.client.gui.screens.MenuScreens.register(ModMenus.SKILL_POINT_CONVERTER.get(),
                SkillPointConverterScreen::new);
    }
}
