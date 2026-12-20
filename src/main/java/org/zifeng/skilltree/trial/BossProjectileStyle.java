package org.zifeng.skilltree.trial;

/**
 * 试炼 Boss 的 Boss 级伤害与高特效投射物样式。
 *
 * <p>这些技能不走玩家杀戮光环的伤害结算（不读取光环等级/倍率，也不会触发
 * 玩家的秒杀或无敌），基础伤害随 Boss 状态档位放大。服务端负责按 {@link #flightTicks}
 * 延迟命中，客户端只接收一次发射包并本地插值出飞剑/锤子/三叉戟的飞行与冲击特效。
 *
 * <p>飞剑与三叉戟仍是魔法伤害；锤击改为无视护甲/药水/抗性/附魔/盾牌的破甲真伤，
 * 并额外附加目标最大生命值 8% 的百分比伤害（2026-12-20 第二轮试炼反馈，第七轮上调）。
 * Boss 永远不获得 {@code ult_master}/{@code aura_void}，这些攻击也不会提供真正的秒杀。
 */
public enum BossProjectileStyle {
    SWORD(0, 40.0F, 1.7F, 14, 10, 1.45F, "trial_boss_skill_flying_sword", false, 0.0F),
    HAMMER(1, 80.0F, 3.2F, 24, 18, 1.90F, "trial_boss_skill_hammer", true, 0.08F),
    TRIDENT(2, 40.0F, 1.4F, 11, 10, 1.55F, "trial_boss_skill_trident", false, 0.0F);

    private final int id;
    /** 每次命中基础伤害；不乘玩家光环倍率，由 TrialBossState 按档位放大。 */
    private final float baseDamage;
    /** 服务端命中判定半径与客户端冲击环大小。 */
    private final float radius;
    /** 从发射到落点的飞行 tick 数；客户端用同一个时长插值。 */
    private final int flightTicks;
    /** 落点后的客户端冲击特效延续 tick 数。 */
    private final int impactTicks;
    /** 客户端实体道具显示倍数。 */
    private final float visualScale;
    /** UI 中使用的本地化键（不带 namespace 前缀）。 */
    private final String displayKey;
    /** 是否使用破甲真伤（无视护甲/药水/抗性/附魔/盾牌）。 */
    private final boolean piercing;
    /** 额外按目标最大生命值附加的比例（0.08 = 8%）；目前只有锤击使用。 */
    private final float maxHealthPercent;

    BossProjectileStyle(int id, float baseDamage, float radius, int flightTicks, int impactTicks,
                        float visualScale, String displayKey, boolean piercing, float maxHealthPercent) {
        this.id = id;
        this.baseDamage = baseDamage;
        this.radius = radius;
        this.flightTicks = flightTicks;
        this.impactTicks = impactTicks;
        this.visualScale = visualScale;
        this.displayKey = displayKey;
        this.piercing = piercing;
        this.maxHealthPercent = maxHealthPercent;
    }

    public int id() {
        return id;
    }

    public float baseDamage() {
        return baseDamage;
    }

    public float radius() {
        return radius;
    }

    public int flightTicks() {
        return flightTicks;
    }

    public int impactTicks() {
        return impactTicks;
    }

    public float visualScale() {
        return visualScale;
    }

    public String displayKey() {
        return displayKey;
    }

    public boolean piercing() {
        return piercing;
    }

    public float maxHealthPercent() {
        return maxHealthPercent;
    }

    public static BossProjectileStyle byId(int id) {
        for (BossProjectileStyle style : values()) {
            if (style.id == id) {
                return style;
            }
        }
        return SWORD;
    }
}
