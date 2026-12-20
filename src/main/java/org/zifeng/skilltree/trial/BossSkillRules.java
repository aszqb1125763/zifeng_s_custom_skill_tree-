package org.zifeng.skilltree.trial;

import org.zifeng.skilltree.skill.Skills;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Boss 技能规则表（目标 6，2026-12-20）。
 *
 * <p>每个当前启用的技能都必须落到以下规则之一：
 * <ul>
 *   <li>{@link Rule#BOSS_STAT}：Boss 化数值/周期效果，合并到 {@link TrialBossState} 的属性、脉冲、减伤或
 *       攻击距离；不读取玩家技能点，也不带入真无敌/真秒杀。</li>
 *   <li>{@link Rule#BOSS_COMBAT}：在 Boss 实体的受击/命中/周期逻辑中实现的战斗化被动或主动
 *       （暴击、吸血、反伤、回血、法力虹吸、净化、闪现、复生等）。</li>
 *   <li>{@link Rule#BOSS_ARCANE}：其他模组的法术体系技能。Boss 没有这些模组的法力/法书，
 *       统一折算为奥术脉冲的强度；不要求这些模组在服务端安装。</li>
 *   <li>{@link Rule#EXCLUDED_PLAYER_ONLY}：交易、容器、挖掘、掉落、机器、馈赠、钓鱼、纯移动工具等玩家专属技能。</li>
 *   <li>{@link Rule#EXCLUDED_WORLD}：会改变全服时间/天气/AE2 全局通道的世界法则，不得由试炼 Boss 触发。</li>
 *   <li>{@link Rule#FORBIDDEN}：真无敌（ult_master）与真秒杀（aura_void），永久不提供给 Boss。</li>
 * </ul>
 *
 * <p>所有判定只基于 {@link Skills#ALL_SKILLS} 的当前启用技能；已退役的 legacy ID
 * （BODY / MOB_DROP / ULT_REAPER / ULT_VOID_BODY）不在启用技能表内，不参与 Boss 覆盖检查。
 */
public final class BossSkillRules {
    public enum Rule {
        BOSS_STAT,
        BOSS_COMBAT,
        BOSS_ARCANE,
        EXCLUDED_PLAYER_ONLY,
        EXCLUDED_WORLD,
        FORBIDDEN
    }

    private static final Set<String> COMBAT_SKILLS = Set.of(
            Skills.REGEN, Skills.AMP_REGEN,
            Skills.CRIT, Skills.AMP_CRIT,
            Skills.LIFESTEAL, Skills.AMP_LIFESTEAL,
            Skills.THORNS, Skills.AMP_THORNS,
            Skills.ARMOR_PEN, Skills.AMP_ARMOR_PEN,
            Skills.AURA_LOCK, Skills.PURIFY_FIELD,
            Skills.SPELL_REFLECT, Skills.SPELL_PURGE,
            Skills.MANA_SIPHON,
            Skills.FIRE_PROTECT, Skills.WATER_BREATH,
            Skills.BLINK,
            Skills.ULT_GOLDEN, Skills.ULT_REVIVE);

    private static final Set<String> STAT_SKILLS = Set.of(
            Skills.BODY_HP, Skills.TOUGH, Skills.BLADE, Skills.ATTACK_SPEED, Skills.MOVE,
            Skills.AMP_HP, Skills.AMP_TOUGH, Skills.AMP_DAMAGE, Skills.AMP_ATTACK_SPEED, Skills.AMP_MOVE,
            Skills.ULT_BLOOD, Skills.AMP_ARMOR,
            Skills.PATH_PHYSICAL, Skills.PATH_MAGIC, Skills.PATH_TRUE, Skills.PATH_CRIT,
            Skills.PATH_GUARD_PHYSICAL, Skills.PATH_GUARD_MAGIC, Skills.PATH_GUARD_TRUE, Skills.PATH_GUARD_OTHER,
            Skills.ULT_SWEEP, Skills.ULT_KB_RESIST, Skills.REACH,
            Skills.AURA_DAMAGE, Skills.AURA_SPEED, Skills.AURA_HEAL, Skills.AURA_EMPOWER,
            Skills.ARCANE_BULWARK, Skills.ARCANE_AMP, Skills.SPELL_DAMPEN, Skills.ULT_ARCANE_BODY,
            Skills.ARCANE_ADAPT);

    private static final Set<String> FORBIDDEN_IDS = Set.of(Skills.ULT_MASTER, Skills.AURA_VOID);

    private static final Map<String, Rule> RULES = buildRules();
    private static final int ARCANE_COUNT;

    static {
        int arcane = 0;
        for (Rule rule : RULES.values()) {
            if (rule == Rule.BOSS_ARCANE) {
                arcane++;
            }
        }
        ARCANE_COUNT = arcane;
    }

    private BossSkillRules() {
    }

    private static Map<String, Rule> buildRules() {
        Map<String, Rule> rules = new HashMap<>();
        for (String id : Skills.ALL_SKILLS) {
            rules.put(id, Rule.EXCLUDED_PLAYER_ONLY);
        }
        // Other-mod spell systems are consolidated into the Boss arcane pulse.
        for (String id : Skills.MAGIC_SKILLS) {
            rules.put(id, Rule.BOSS_ARCANE);
        }
        // Explicit boss kit; the more specific rules below override the category defaults.
        for (String id : STAT_SKILLS) {
            rules.put(id, Rule.BOSS_STAT);
        }
        for (String id : COMBAT_SKILLS) {
            rules.put(id, Rule.BOSS_COMBAT);
        }
        for (String id : FORBIDDEN_IDS) {
            rules.put(id, Rule.FORBIDDEN);
        }
        // World laws are never executed by a trial boss.
        for (String id : Skills.GLOBAL_SKILLS) {
            rules.put(id, Rule.EXCLUDED_WORLD);
        }
        return Collections.unmodifiableMap(rules);
    }

    /** 返回启用技能对应的规则；非当前启用技能（legacy 等）返回 null。 */
    public static Rule ruleOf(String skillId) {
        return skillId == null ? null : RULES.get(skillId);
    }

    /** 当前启用技能中没有任何规则（覆盖缺失）的 ID。 */
    public static List<String> uncovered() {
        List<String> missing = new ArrayList<>();
        for (String id : Skills.ALL_SKILLS) {
            if (!RULES.containsKey(id)) {
                missing.add(id);
            }
        }
        return missing;
    }

    public static boolean isForbidden(String skillId) {
        return FORBIDDEN_IDS.contains(skillId);
    }

    public static int count(Rule rule) {
        int n = 0;
        for (Rule value : RULES.values()) {
            if (value == rule) {
                n++;
            }
        }
        return n;
    }

    public static Map<Rule, Integer> counts() {
        Map<Rule, Integer> result = new EnumMap<>(Rule.class);
        for (Rule rule : Rule.values()) {
            result.put(rule, count(rule));
        }
        return result;
    }

    /** 法术体系技能被 Boss 化折算为奥术脉冲的倍率（每个招式 +1%，固定不随玩家配置）。 */
    public static double arcanePulseMultiplier() {
        return 1.0 + ARCANE_COUNT * 0.01;
    }

    public static int arcaneCount() {
        return ARCANE_COUNT;
    }
}
