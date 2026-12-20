package org.zifeng.skilltree.beacon;

import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.skill.Skills;

/**
 * 星能信标第一阶段的可投射能力白名单（目标 4，2026-12-20）。
 *
 * <p>只允许被动/周期能力；秒杀、掉落爆发、时间/天气、AE2 全局、交易等主动/全局功能
 * 永不进入本白名单。新增能力必须同时补 UI 与测试。
 */
public enum StarBeaconAbility {
    HEAL("heal", Skills.AURA_HEAL, "ui.zifeng_s_custom_skill_tree.beacon_ability_heal"),
    PURIFY("purify", Skills.PURIFY_FIELD, "ui.zifeng_s_custom_skill_tree.beacon_ability_purify"),
    XP("xp", Skills.AURA_XP, "ui.zifeng_s_custom_skill_tree.beacon_ability_xp");

    private final String id;
    private final String skillId;
    private final String translationKey;

    StarBeaconAbility(String id, String skillId, String translationKey) {
        this.id = id;
        this.skillId = skillId;
        this.translationKey = translationKey;
    }

    public String id() {
        return id;
    }

    public String skillId() {
        return skillId;
    }

    public String translationKey() {
        return translationKey;
    }

    /** 主人当前可用的技能生效等级；未学/关闭/被禁/试炼屏蔽时返回 0。 */
    public int ownerLevel(PlayerSkillRecord record) {
        if (record == null || !record.isEnabled(skillId)) {
            return 0;
        }
        if (record.getLearnedPoints(skillId) <= 0) {
            return 0;
        }
        return Math.max(0, record.getActiveLevel(skillId));
    }

    public static StarBeaconAbility fromId(String id) {
        if (id == null) {
            return null;
        }
        for (StarBeaconAbility a : values()) {
            if (a.id.equals(id)) {
                return a;
            }
        }
        return null;
    }
}
