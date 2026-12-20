package org.zifeng.skilltree.combat;

import org.zifeng.skilltree.Config;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.skill.Skills;

import java.util.List;

/**
 * 最终双终点的门槛与绝对效果判定（目标 2，2026-12-20）。
 *
 * <p>真·无敌：子枫的全能精通（ult_master）100 级 + 四个防护支线终点均 100 级。
 * 真·秒杀：子枫的虚空诛灭（aura_void）100 级 + 四个攻击支线终点均 100 级。
 * 所有判定都走 {@link PlayerSkillRecord#getLearnedPoints} 的 gate 版本，避免试炼/作者禁用绕过。
 */
public final class FinalCombat {
    private FinalCombat() {
    }

    public static final int FINAL_LEVEL = 100;
    public static final List<String> ATTACK_PATHS = List.of(
            Skills.PATH_PHYSICAL, Skills.PATH_MAGIC, Skills.PATH_TRUE, Skills.PATH_CRIT);
    public static final List<String> GUARD_PATHS = List.of(
            Skills.PATH_GUARD_PHYSICAL, Skills.PATH_GUARD_MAGIC,
            Skills.PATH_GUARD_TRUE, Skills.PATH_GUARD_OTHER);

    /** 真·无敌（真免疫）是否已解锁。最终技能本身也必须启用且生效等级 100。 */
    public static boolean isFinalDefense(PlayerSkillRecord record) {
        if (record == null || !record.isEnabled(Skills.ULT_MASTER)
                || record.getActiveLevel(Skills.ULT_MASTER) < FINAL_LEVEL) {
            return false;
        }
        for (String path : GUARD_PATHS) {
            if (record.getLearnedPoints(path) < FINAL_LEVEL) {
                return false;
            }
        }
        return true;
    }

    /** 真·秒杀（含合并的死神凝视处决）是否已解锁。 */
    public static boolean isFinalAttack(PlayerSkillRecord record) {
        if (record == null || !record.isEnabled(Skills.AURA_VOID)
                || record.getActiveLevel(Skills.AURA_VOID) < FINAL_LEVEL) {
            return false;
        }
        for (String path : ATTACK_PATHS) {
            if (record.getLearnedPoints(path) < FINAL_LEVEL) {
                return false;
            }
        }
        return true;
    }

    /**
     * 全能精通 1~99 级（或尚未达成最终门槛时）的全类型减伤，最大为基础配置 × 部分封顶（默认 80%）。
     * 真正的 100% 免疫只在 {@link #isFinalDefense} 时由最终战斗逻辑处理。
     */
    public static double masterPartialDamageReduction(PlayerSkillRecord record) {
        if (record == null || !record.isEnabled(Skills.ULT_MASTER)) {
            return 0.0;
        }
        int level = record.getActiveLevel(Skills.ULT_MASTER);
        if (level <= 0) {
            return 0.0;
        }
        double fraction = Math.min(level, FINAL_LEVEL) / (double) FINAL_LEVEL;
        return Config.MASTER_DAMAGE_REDUCTION.get()
                * Config.MASTER_PARTIAL_MAX_REDUCTION.get()
                * Math.min(1.0, fraction);
    }
}
