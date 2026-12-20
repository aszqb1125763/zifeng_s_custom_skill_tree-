package org.zifeng.skilltree.combat;

/**
 * 战斗类型四分类（2026-12-20，目标 2）。
 * 攻击支线与防护支线都按这四类组织；所有伤害源最终都必须落入其中一类。
 */
public enum CombatKind {
    /** 普通/物理：有直接或间接来源实体、且不属于魔法/真伤/环境的伤害。 */
    PHYSICAL("physical"),
    /** 法术/魔法：穿透护甲、不穿透无敌且不属于环境伤害。 */
    MAGIC("magic"),
    /** 真实伤害：穿透无敌、自定义真伤标签，或已知混沌/虚空伤害。 */
    TRUE("true"),
    /** 其他：火焰/摔落/溺水/冻结/闪电等环境伤害，以及没有来源实体的其他伤害。 */
    OTHER("other");

    private final String id;

    CombatKind(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "ui.zifeng_s_custom_skill_tree.combat_kind." + id;
    }
}
