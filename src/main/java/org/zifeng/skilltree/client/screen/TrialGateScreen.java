package org.zifeng.skilltree.client.screen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import org.zifeng.skilltree.init.ModMenus;
import org.zifeng.skilltree.menu.TrialGateMenu;
import org.zifeng.skilltree.network.ModNetwork;
import org.zifeng.skilltree.network.TrialGateStartC2SPacket;
import org.zifeng.skilltree.skill.Skills;
import org.zifeng.skilltree.trial.TrialBossState;
import org.zifeng.skilltree.trial.TrialDifficulty;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 天劫试炼之门界面（2026-12-20 第四轮界面与信息页反馈后重构）。
 *
 * <p>使用与星能信标、技能点转换机一致的 {@link MachineUi} 浅灰石质窗口；
 * 四档难度与奖励在上方选择，下方通过页签切换：
 * 玩家试验预设页明确标出这些技能属于玩家，Boss 情报页显示当前难度的
 * 生命/攻击/攻速/护甲、星蚀脉冲和 Boss 技能概览。
 *
 * <p><b>26.1.2 适配</b>：{@code renderBg} → {@link #extractBackground}，
 * {@code GuiGraphics} → {@code GuiGraphicsExtractor}，点击事件使用
 * {@code MouseButtonEvent}；布局与 854×480 下的尺寸约束与 1.21.1 一致。
 */
public class TrialGateScreen extends AbstractContainerScreen<TrialGateMenu> {
    private static final int DIFFICULTY_BTN_W = 90;
    private static final int DIFFICULTY_BTN_H = 20;
    private static final int TAB_W = 96;
    private static final int TAB_H = 18;
    private static final int START_BTN_H = 20;
    private static final String[] BOSS_SKILL_KEYS = {
            "trial_boss_skill_melee",
            "trial_boss_skill_hover",
            "trial_boss_skill_pulse",
            "trial_boss_skill_crit",
            "trial_boss_skill_lifesteal",
            "trial_boss_skill_thorns",
            "trial_boss_skill_regen",
            "trial_boss_skill_blink",
            "trial_boss_skill_revive",
            "trial_boss_skill_flying_sword",
            "trial_boss_skill_hammer",
            "trial_boss_skill_trident"
    };

    private int selectedOrdinal = 0;
    /** 0 = 玩家预设页，1 = Boss 情报页。 */
    private int page = 0;
    private int tabX;
    private int tabY;
    private int startX;
    private int startY;
    private int startW;

    public TrialGateScreen(TrialGateMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 400, 230);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    private static String t(String key) {
        return Component.translatable("ui.zifeng_s_custom_skill_tree." + key).getString();
    }

    private static String whole(double value) {
        return String.format("%.0f", value);
    }

    private static String oneDecimal(double value) {
        return String.format("%.1f", value);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gg, int mouseX, int mouseY, float a) {
        super.extractBackground(gg, mouseX, mouseY, a);
        int x = (width - imageWidth) / 2;
        int y = (height - imageHeight) / 2;
        MachineUi.window(gg, x, y, imageWidth, imageHeight);
        MachineUi.title(gg, font, x, y, imageWidth, title.getString());

        // 说明行：保持居中，只在宽度不足时缩放。
        MachineUi.drawCenteredFitted(gg, font, t("trial_single_note"), x + imageWidth / 2,
                y + 23, imageWidth - 28, MachineUi.TEXT_MUTED);

        TrialDifficulty[] values = TrialDifficulty.values();
        int totalButtonWidth = values.length * DIFFICULTY_BTN_W + (values.length - 1) * 4;
        int buttonStartX = x + (imageWidth - totalButtonWidth) / 2;
        int buttonY = y + 35;
        for (int i = 0; i < values.length; i++) {
            int bx = buttonStartX + i * (DIFFICULTY_BTN_W + 4);
            boolean selected = selectedOrdinal == i;
            boolean hovered = MachineUi.hovered(mouseX, mouseY, bx, buttonY, DIFFICULTY_BTN_W, DIFFICULTY_BTN_H);
            MachineUi.button(gg, bx, buttonY, DIFFICULTY_BTN_W, DIFFICULTY_BTN_H, hovered, selected, false);
            String label = Component.translatable(
                    "ui.zifeng_s_custom_skill_tree." + values[i].shortNameKey()).getString();
            MachineUi.drawCenteredFitted(gg, font, label, bx + DIFFICULTY_BTN_W / 2, buttonY + 6,
                    DIFFICULTY_BTN_W - 8, MachineUi.buttonTextColor(selected, false));
        }

        TrialDifficulty selected = TrialDifficulty.byIndex(selectedOrdinal);
        TrialBossState state = TrialBossState.forDifficulty(selected);
        Component selectedName = Component.translatable(
                "ui.zifeng_s_custom_skill_tree." + selected.nameKey());
        int line = y + 60;
        String rankLine = Component.translatable("ui.zifeng_s_custom_skill_tree.trial_rank_line",
                selectedName, selected.rank(), selected.bossScale()).getString();
        MachineUi.drawLeftFitted(gg, font, rankLine, x + 14, line, imageWidth - 28, MachineUi.TEXT_VALUE);
        line = y + 72;
        String rewardLine = Component.translatable("ui.zifeng_s_custom_skill_tree.trial_reward_line",
                menu.skillPointReward(selected.ordinal()), menu.trialCoinReward(selected.ordinal())).getString();
        MachineUi.drawLeftFitted(gg, font, rewardLine, x + 14, line, imageWidth - 28, MachineUi.TEXT_VALUE);

        // 页签：切换“玩家预设”与“Boss 情报”。
        tabX = x + 14;
        tabY = y + 88;
        for (int i = 0; i < 2; i++) {
            int bx = tabX + i * (TAB_W + 4);
            boolean selectedTab = page == i;
            boolean hovered = MachineUi.hovered(mouseX, mouseY, bx, tabY, TAB_W, TAB_H);
            MachineUi.button(gg, bx, tabY, TAB_W, TAB_H, hovered, selectedTab, false);
            MachineUi.drawCenteredFitted(gg, font, t(i == 0 ? "trial_tab_player" : "trial_tab_boss"),
                    bx + TAB_W / 2, tabY + 5, TAB_W - 8, MachineUi.buttonTextColor(selectedTab, false));
        }

        if (page == 0) {
            drawPlayerPage(gg, x, y, selected);
        } else {
            drawBossPage(gg, x, y, state);
        }

        startX = x + 14;
        startY = y + imageHeight - 36;
        startW = imageWidth - 28;
        boolean startHovered = MachineUi.hovered(mouseX, mouseY, startX, startY, startW, START_BTN_H);
        MachineUi.button(gg, startX, startY, startW, START_BTN_H, startHovered, true, false);
        MachineUi.drawCenteredFitted(gg, font, t("trial_start"), x + imageWidth / 2, startY + 6,
                startW - 12, MachineUi.TEXT_LIGHT);
        MachineUi.drawCenteredFitted(gg, font, t("trial_countdown_hint"), x + imageWidth / 2,
                y + imageHeight - 14, imageWidth - 24, MachineUi.TEXT_MUTED);
    }

    private void drawPlayerPage(GuiGraphicsExtractor gg, int x, int y, TrialDifficulty selected) {
        MachineUi.drawLeftFitted(gg, font, t("trial_player_preset_title"), x + 16, y + 110,
                imageWidth - 32, MachineUi.TEXT_VALUE);
        MachineUi.drawWrapped(gg, font, t("trial_player_preset_hint"), x + 16, y + 121,
                imageWidth - 32, 10, 2, MachineUi.TEXT_MUTED);

        List<String> labels = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : selected.preset().entrySet()) {
            String id = entry.getKey();
            if (!Skills.ALL_SKILLS.contains(id)) {
                continue;
            }
            labels.add(Skills.getDisplayNameComponent(id).getString() + " Lv." + entry.getValue());
        }
        int rows = Math.max(1, (labels.size() + 1) / 2);
        int rowHeight = 10;
        int top = y + 145;
        for (int i = 0; i < labels.size(); i++) {
            int column = i / rows;
            int row = i % rows;
            int lx = x + 20 + (column == 0 ? 0 : 190);
            MachineUi.drawLeftFitted(gg, font, labels.get(i), lx, top + row * rowHeight, 174,
                    MachineUi.TEXT);
        }
    }

    private void drawBossPage(GuiGraphicsExtractor gg, int x, int y, TrialBossState state) {
        String stateName = Component.translatable(
                "ui.zifeng_s_custom_skill_tree." + state.nameKey()).getString();
        String stateLine = String.format(t("trial_boss_state_line"), stateName);
        MachineUi.drawLeftFitted(gg, font, stateLine, x + 16, y + 110, imageWidth - 32,
                MachineUi.TEXT_VALUE);

        String statsLine = String.format(t("trial_boss_stats_line"),
                whole(state.maxHealth()), whole(state.attackDamage()),
                oneDecimal(state.attackSpeed()), whole(state.armor()));
        MachineUi.drawLeftFitted(gg, font, statsLine, x + 16, y + 121, imageWidth - 32,
                MachineUi.TEXT);

        String pulseLine = String.format(t("trial_boss_pulse_line"),
                state.pulseInterval(), whole(state.pulseRadius()), whole(state.pulseDamage()));
        MachineUi.drawLeftFitted(gg, font, pulseLine, x + 16, y + 132, imageWidth - 32,
                MachineUi.TEXT);

        MachineUi.drawLeftFitted(gg, font, t("trial_boss_skills_title"), x + 16, y + 144,
                imageWidth - 32, MachineUi.TEXT_MUTED);

        // 三列技能概览；当前 12 项（含低空悬浮/飞剑弹幕/锤击/三叉戟），刚好填满四行三列。
        int top = y + 152;
        for (int i = 0; i < BOSS_SKILL_KEYS.length; i++) {
            int column = i % 3;
            int row = i / 3;
            String label = "· " + t(BOSS_SKILL_KEYS[i]);
            MachineUi.drawLeftFitted(gg, font, label, x + 20 + column * 126, top + row * 10,
                    118, MachineUi.TEXT);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        final double mouseX = event.x();
        final double mouseY = event.y();
        final int button = event.button();
        if (button == 0) {
            int x = (width - imageWidth) / 2;
            int y = (height - imageHeight) / 2;
            TrialDifficulty[] values = TrialDifficulty.values();
            int totalButtonWidth = values.length * DIFFICULTY_BTN_W
                    + (values.length - 1) * 4;
            int buttonStartX = x + (imageWidth - totalButtonWidth) / 2;
            int buttonY = y + 35;
            for (int i = 0; i < values.length; i++) {
                int bx = buttonStartX + i * (DIFFICULTY_BTN_W + 4);
                if (MachineUi.hovered(mouseX, mouseY, bx, buttonY, DIFFICULTY_BTN_W, DIFFICULTY_BTN_H)) {
                    selectedOrdinal = i;
                    return true;
                }
            }
            for (int i = 0; i < 2; i++) {
                int bx = tabX + i * (TAB_W + 4);
                if (MachineUi.hovered(mouseX, mouseY, bx, tabY, TAB_W, TAB_H)) {
                    page = i;
                    return true;
                }
            }
            if (MachineUi.hovered(mouseX, mouseY, startX, startY, startW, START_BTN_H)) {
                ModNetwork.sendToServer(new TrialGateStartC2SPacket(selectedOrdinal));
                return true;
            }
        }
        return super.mouseClicked(org.zifeng.skilltree.client.InputEvents.mouse(mouseX, mouseY, button), doubleClick);
    }

    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.TRIAL_GATE.get(), TrialGateScreen::new);
    }
}
