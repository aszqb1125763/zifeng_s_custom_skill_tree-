package org.zifeng.skilltree.trial;

import org.zifeng.skilltree.Config;
import org.zifeng.skilltree.skill.Skills;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 天劫试炼四档难度（目标 5，2026-12-20）。
 *
 * <p>每一档固定了难度评分、Boss 体型倍率、奖励档位与试用技能预设；技能点/试炼金币数值由 Config 的
 * {@code [trialRewards]} 段提供，默认值与历史档位一致。
 * 真·无敌/真·秒杀永远不进入预设，并由 TrialManager 显式加入 banned。
 */
public enum TrialDifficulty {
    TIER_1(1, 1, preset(
            Skills.BODY_HP, 20,
            Skills.BLADE, 20,
            Skills.TOUGH, 20,
            Skills.REGEN, 10,
            Skills.CRIT, 10,
            Skills.LIFESTEAL, 10)),
    TIER_2(2, 2, preset(
            Skills.BODY_HP, 30,
            Skills.BLADE, 30,
            Skills.TOUGH, 30,
            Skills.REGEN, 20,
            Skills.CRIT, 20,
            Skills.LIFESTEAL, 20,
            Skills.ARMOR_PEN, 20,
            Skills.THORNS, 10)),
    TIER_3(3, 3, preset(
            Skills.BODY_HP, 40,
            Skills.BLADE, 40,
            Skills.TOUGH, 40,
            Skills.REGEN, 30,
            Skills.CRIT, 30,
            Skills.LIFESTEAL, 30,
            Skills.ARMOR_PEN, 30,
            Skills.AMP_ARMOR, 10)),
    TIER_4(4, 4, preset(
            Skills.BODY_HP, 50,
            Skills.BLADE, 50,
            Skills.TOUGH, 50,
            Skills.REGEN, 40,
            Skills.CRIT, 40,
            Skills.LIFESTEAL, 40,
            Skills.ARMOR_PEN, 40,
            Skills.AMP_ARMOR, 20));

    private static final Set<String> PERMANENTLY_BANNED = Set.of(Skills.ULT_MASTER, Skills.AURA_VOID);

    private final int rank;
    private final int bossScale;
    private final Map<String, Integer> preset;

    TrialDifficulty(int rank, int bossScale, Map<String, Integer> preset) {
        this.rank = rank;
        this.bossScale = bossScale;
        this.preset = preset;
    }

    private static Map<String, Integer> preset(Object... pairs) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String id = (String) pairs[i];
            int level = (Integer) pairs[i + 1];
            if (!Skills.ULT_MASTER.equals(id) && !Skills.AURA_VOID.equals(id)) {
                map.put(id, level);
            }
        }
        return Collections.unmodifiableMap(map);
    }

    public int rank() {
        return rank;
    }

    public int bossScale() {
        return bossScale;
    }

    public int skillPointReward() {
        return switch (this) {
            case TIER_1 -> Config.TRIAL_SKILL_POINTS_TIER_1.get();
            case TIER_2 -> Config.TRIAL_SKILL_POINTS_TIER_2.get();
            case TIER_3 -> Config.TRIAL_SKILL_POINTS_TIER_3.get();
            case TIER_4 -> Config.TRIAL_SKILL_POINTS_TIER_4.get();
        };
    }

    public int trialCoinReward() {
        return switch (this) {
            case TIER_1 -> Config.TRIAL_COIN_REWARD_TIER_1.get();
            case TIER_2 -> Config.TRIAL_COIN_REWARD_TIER_2.get();
            case TIER_3 -> Config.TRIAL_COIN_REWARD_TIER_3.get();
            case TIER_4 -> Config.TRIAL_COIN_REWARD_TIER_4.get();
        };
    }

    public Map<String, Integer> preset() {
        return preset;
    }

    public String nameKey() {
        return "trial_tier_" + rank + "_name";
    }

    public String shortNameKey() {
        return "trial_tier_" + rank + "_short";
    }

    public String descKey() {
        return "trial_tier_" + rank + "_desc";
    }

    public String id() {
        return "tier_" + rank;
    }

    public static TrialDifficulty byIndex(int index) {
        TrialDifficulty[] values = values();
        return values[Math.max(0, Math.min(values.length - 1, index))];
    }

    public static Set<String> permanentlyBanned() {
        return PERMANENTLY_BANNED;
    }
}
