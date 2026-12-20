package org.zifeng.skilltree.combat;

import org.zifeng.skilltree.Config;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.skill.Skills;

/**
 * 八条终局支线的数值计算（目标 2，2026-12-20）。
 *
 * <p>只负责“支线本身的加成”；最终双终点的绝对效果/门槛由最终战斗模块负责。
 * 所有读取都走 {@link PlayerSkillRecord#getActiveLevel}/{@link PlayerSkillRecord#isEnabled}，
 * 因此作者禁用、试炼屏蔽、技能开关都会自动生效。
 */
public final class CombatPaths {
    private CombatPaths() {
    }

    public static String attackPathId(CombatKind kind) {
        return switch (kind) {
            case PHYSICAL -> Skills.PATH_PHYSICAL;
            case MAGIC -> Skills.PATH_MAGIC;
            case TRUE -> Skills.PATH_TRUE;
            default -> null;
        };
    }

    public static String guardPathId(CombatKind kind) {
        return switch (kind) {
            case PHYSICAL -> Skills.PATH_GUARD_PHYSICAL;
            case MAGIC -> Skills.PATH_GUARD_MAGIC;
            case TRUE -> Skills.PATH_GUARD_TRUE;
            case OTHER -> Skills.PATH_GUARD_OTHER;
        };
    }

    /** 攻击支线对对应类型伤害的乘数（默认 1.0）。 */
    public static double attackDamageMultiplier(PlayerSkillRecord record, CombatKind kind) {
        String id = attackPathId(kind);
        if (id == null) {
            return 1.0;
        }
        int level = activeLevel(record, id);
        if (level <= 0) {
            return 1.0;
        }
        double perLevel = switch (kind) {
            case PHYSICAL -> Config.PATH_PHYSICAL_DAMAGE_PER_LEVEL.get();
            case MAGIC -> Config.PATH_MAGIC_DAMAGE_PER_LEVEL.get();
            case TRUE -> Config.PATH_TRUE_DAMAGE_PER_LEVEL.get();
            default -> 0.0;
        };
        return 1.0 + level * perLevel;
    }

    /** 暴击支线对暴击伤害的额外乘数（默认 1.0）。 */
    public static double critDamageMultiplier(PlayerSkillRecord record) {
        int level = activeLevel(record, Skills.PATH_CRIT);
        if (level <= 0) {
            return 1.0;
        }
        return 1.0 + level * Config.PATH_CRIT_DAMAGE_PER_LEVEL.get();
    }

    /** 防护支线对对应类型伤害的乘数（1.0 = 无减免，0.6 = 减 40%）。 */
    public static double guardDamageMultiplier(PlayerSkillRecord record, CombatKind kind) {
        String id = guardPathId(kind);
        int level = activeLevel(record, id);
        if (level <= 0) {
            return 1.0;
        }
        double perLevel = switch (kind) {
            case PHYSICAL -> Config.PATH_GUARD_PHYSICAL_REDUCTION_PER_LEVEL.get();
            case MAGIC -> Config.PATH_GUARD_MAGIC_REDUCTION_PER_LEVEL.get();
            case TRUE -> Config.PATH_GUARD_TRUE_REDUCTION_PER_LEVEL.get();
            case OTHER -> Config.PATH_GUARD_OTHER_REDUCTION_PER_LEVEL.get();
        };
        double reduction = Math.max(0.0, Math.min(
                Config.PATH_GUARD_MAX_REDUCTION.get(), level * perLevel));
        return 1.0 - reduction;
    }

    private static int activeLevel(PlayerSkillRecord record, String pathId) {
        if (record == null || !record.isEnabled(pathId)) {
            return 0;
        }
        return record.getActiveLevel(pathId);
    }
}
