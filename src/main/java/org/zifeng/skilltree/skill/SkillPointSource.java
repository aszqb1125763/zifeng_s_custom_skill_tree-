package org.zifeng.skilltree.skill;

import org.zifeng.skilltree.Config;
import org.zifeng.skilltree.data.PlayerSkillRecord;

/**
 * Stable IDs and switch checks for every normal skill-point source (2026-12-20).
 *
 * <p>All gameplay grants must pass through a source. Admin commands are intentionally
 * a separate permission layer (see {@link #ADMIN}) and remain available as an OP escape hatch.
 */
public enum SkillPointSource {
    CONVERTER("converter"),
    GIFT_TIME("gift_time"),
    GIFT_MOVE("gift_move"),
    GIFT_FLY("gift_fly"),
    GIFT_MINE("gift_mine"),
    GIFT_KILL("gift_kill"),
    QUEST_REWARDS("quest_rewards"),
    TRIAL_REWARD("trial_reward"),
    ADMIN("admin");

    private final String id;

    SkillPointSource(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "chat.zifeng_s_custom_skill_tree.source." + id;
    }

    public boolean isEnabled() {
        return switch (this) {
            case CONVERTER -> Config.SOURCE_CONVERTER.get();
            case GIFT_TIME -> Config.SOURCE_GIFT_TIME.get();
            case GIFT_MOVE -> Config.SOURCE_GIFT_MOVE.get();
            case GIFT_FLY -> Config.SOURCE_GIFT_FLY.get();
            case GIFT_MINE -> Config.SOURCE_GIFT_MINE.get();
            case GIFT_KILL -> Config.SOURCE_GIFT_KILL.get();
            case QUEST_REWARDS -> Config.SOURCE_QUEST_REWARDS.get();
            case TRIAL_REWARD -> Config.SOURCE_TRIAL_REWARD.get();
            case ADMIN -> true;
        };
    }

    /**
     * Grant skill points through this source. Returns false if the source is disabled or amount <= 0.
     * Call sites remain responsible for their own HUD/sync packets (gift/converter have different ones).
     */
    public boolean grant(PlayerSkillRecord record, double amount) {
        if (record == null || amount <= 0) {
            return false;
        }
        // 目标 5：试炼中暂停普通技能点来源；管理员与试炼结算奖励仍可使用。
        if (this != ADMIN && this != TRIAL_REWARD
                && record.getOwner() != null && SkillGate.isInTrial(record.getOwner())) {
            org.zifeng.skilltree.SkillTreeMod.LOGGER.debug(
                    "[技能点来源] 试炼中暂停 source={} owner={} amount={}",
                    id, record.getOwner(), amount);
            return false;
        }
        if (!isEnabled()) {
            org.zifeng.skilltree.SkillTreeMod.LOGGER.debug(
                    "[技能点来源] 被开关拒绝 source={} owner={} amount={}",
                    id, record.getOwner(), amount);
            return false;
        }
        record.addSkillPoints(amount);
        // 普通来源统一在这里留痕；管理员/任务命令另有聊天回执。
        org.zifeng.skilltree.SkillTreeMod.LOGGER.debug(
                "[技能点来源] source={} owner={} amount={} balance={}",
                id, record.getOwner(), amount, record.getSkillPoints());
        return true;
    }

    /** Map a gift baptism skill (or its amp skill) to its source bucket. */
    public static SkillPointSource fromGiftSkill(String skillId) {
        if (skillId == null) {
            return null;
        }
        if (Skills.GIFT_TIME_BAPTISM.equals(skillId)
                || Skills.GIFT_TIME_STORM.equals(skillId)
                || Skills.GIFT_TIME_FLOOD.equals(skillId)) {
            return GIFT_TIME;
        }
        if (Skills.GIFT_MOVE_BAPTISM.equals(skillId) || Skills.GIFT_MOVE_AMP.equals(skillId)) {
            return GIFT_MOVE;
        }
        if (Skills.GIFT_FLY_BAPTISM.equals(skillId) || Skills.GIFT_FLY_AMP.equals(skillId)) {
            return GIFT_FLY;
        }
        if (Skills.GIFT_MINE_BAPTISM.equals(skillId) || Skills.GIFT_MINE_AMP.equals(skillId)) {
            return GIFT_MINE;
        }
        if (Skills.GIFT_KILL_BAPTISM.equals(skillId) || Skills.GIFT_KILL_AMP.equals(skillId)) {
            return GIFT_KILL;
        }
        return null;
    }
}
