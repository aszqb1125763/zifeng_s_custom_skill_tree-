package org.zifeng.skilltree.menu;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import org.zifeng.skilltree.init.ModMenus;
import org.zifeng.skilltree.trial.TrialDifficulty;

/**
 * 天劫试炼难度选择界面（目标 5）。没有物品槽；数值与预设由 TrialDifficulty 静态提供。
 */
public class TrialGateMenu extends AbstractContainerMenu {
    /**
     * 四档技能点/金币奖励的同步数据。服务端以自己的 [trialRewards] 配置填充，
     * 客户端菜单收到后显示服务端的权威数值，避免专用服务器预览与实发不一致。
     */
    private final SimpleContainerData rewardData = new SimpleContainerData(8);

    public TrialGateMenu(int containerId, Inventory inventory) {
        super(ModMenus.TRIAL_GATE.get(), containerId);
        for (int i = 0; i < 4; i++) {
            TrialDifficulty difficulty = TrialDifficulty.byIndex(i);
            rewardData.set(i, difficulty.skillPointReward());
            rewardData.set(4 + i, difficulty.trialCoinReward());
        }
        addDataSlots(rewardData);
    }

    public int skillPointReward(int tierOrdinal) {
        return rewardData.get(Math.max(0, Math.min(3, tierOrdinal)));
    }

    public int trialCoinReward(int tierOrdinal) {
        return rewardData.get(4 + Math.max(0, Math.min(3, tierOrdinal)));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
