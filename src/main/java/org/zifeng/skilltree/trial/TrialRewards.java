package org.zifeng.skilltree.trial;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.data.PlayerSkillSavedData;
import org.zifeng.skilltree.item.ItemDelivery;
import org.zifeng.skilltree.network.ModNetwork;
import org.zifeng.skilltree.network.SkillPointDeltaS2CPacket;
import org.zifeng.skilltree.network.SkillTreeDataS2CPacket;
import org.zifeng.skilltree.network.TrialCoinS2CPacket;
import org.zifeng.skilltree.skill.SkillPointSource;

/**
 * 试炼通关奖励结算（目标 7/8）：
 * 同一个通关事件内发放技能点、试炼金币与随机奖励物品；技能点来源关闭只影响技能点，
 * 金币和物品仍发放。失败/退出不调用本类。
 */
public final class TrialRewards {
    private TrialRewards() {
    }

    public static void grantVictory(ServerPlayer player, TrialDifficulty difficulty) {
        if (player == null || difficulty == null) {
            return;
        }
        int points = difficulty.skillPointReward();
        PlayerSkillSavedData data = PlayerSkillSavedData.get(player.serverLevel());
        PlayerSkillRecord record = data.getOrCreatePlayer(player.getUUID());
        boolean granted = SkillPointSource.TRIAL_REWARD.grant(record, points);
        int coins = difficulty.trialCoinReward();
        int coinDelta = record.addTrialCoins(coins);
        ItemStack reward = TrialRewardPool.roll(player, difficulty);
        boolean dropped = ItemDelivery.giveOrDrop(player, reward);
        data.setDirty();
        if (granted) {
            ModNetwork.sendToPlayer(player, SkillTreeDataS2CPacket.from(record));
            ModNetwork.sendToPlayer(player, new SkillPointDeltaS2CPacket(points, record.getSkillPoints()));
        }
        TrialCoinS2CPacket.send(player, record.getTrialCoins(), coinDelta);
        Component rewardName = reward.isEmpty()
                ? Component.translatable("chat.zifeng_s_custom_skill_tree.trial_reward_no_item")
                : reward.getHoverName();
        if (granted) {
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_reward_summary",
                    points, coinDelta, rewardName));
        } else {
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_reward_points_disabled"));
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_reward_summary_no_points",
                    coinDelta, rewardName));
        }
        if (dropped) {
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_reward_item_dropped"));
        }
    }
}
