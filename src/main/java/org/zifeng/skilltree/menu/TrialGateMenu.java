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
     * <p>1.20.1 ContainerData 每格按 16 位 short 同步；奖励可在配置中达到 1,000,000，
     * 因此低 16 位放 0..7，高 16 位另放 8..15，客户端还原完整 int。
     */
    private final SimpleContainerData rewardData = new SimpleContainerData(16);

    public TrialGateMenu(int containerId, Inventory inventory) {
        super(ModMenus.TRIAL_GATE.get(), containerId);
        for (int i = 0; i < 4; i++) {
            TrialDifficulty difficulty = TrialDifficulty.byIndex(i);
            int skill = difficulty.skillPointReward();
            int coins = difficulty.trialCoinReward();
            rewardData.set(i, skill & 0xFFFF);
            rewardData.set(8 + i, (skill >>> 16) & 0xFFFF);
            rewardData.set(4 + i, coins & 0xFFFF);
            rewardData.set(12 + i, (coins >>> 16) & 0xFFFF);
        }
        addDataSlots(rewardData);
    }

    public int skillPointReward(int tierOrdinal) {
        int tier = Math.max(0, Math.min(3, tierOrdinal));
        return (rewardData.get(8 + tier) << 16) | (rewardData.get(tier) & 0xFFFF);
    }

    public int trialCoinReward(int tierOrdinal) {
        int tier = Math.max(0, Math.min(3, tierOrdinal));
        return (rewardData.get(12 + tier) << 16) | (rewardData.get(4 + tier) & 0xFFFF);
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
