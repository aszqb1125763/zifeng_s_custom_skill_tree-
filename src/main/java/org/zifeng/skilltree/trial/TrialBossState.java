package org.zifeng.skilltree.trial;

import net.minecraft.world.BossEvent;

/**
 * 子枫 Boss 的四档情绪/阶段（目标 6）。与试炼四档难度一一对应。
 *
 * <p>第一阶段支持的代表技能：近战（blade）、体魄/护甲（body_hp/tough）、
 * 吸血（lifesteal）、周期星蚀脉冲（aura_damage）、低血自愈（aura_heal）。
 * 真·无敌（ult_master）与真·秒杀（aura_void）不进入该表，也不提供给 Boss。
 */
public enum TrialBossState {
    CALM("calm", 1.0F, 5000.0, 100.0, 0.0, 0.28, 100, 5.0, 63.0, 0.0,
            BossEvent.BossBarColor.WHITE),
    ANGRY("angry", 2.0F, 12000.0, 200.0, 1.0, 0.29, 90, 6.0, 138.0, 0.0,
            BossEvent.BossBarColor.RED),
    SORROW("sorrow", 3.0F, 25000.0, 350.0, 2.0, 0.30, 80, 7.0, 238.0, 0.02,
            BossEvent.BossBarColor.BLUE),
    MADNESS("madness", 4.0F, 45000.0, 560.0, 3.0, 0.32, 65, 8.0, 350.0, 0.03,
            BossEvent.BossBarColor.PURPLE);

    private final String id;
    private final float scale;
    private final double maxHealth;
    private final double attackDamage;
    private final double armor;
    private final double moveSpeed;
    private final int pulseInterval;
    private final double pulseRadius;
    private final double pulseDamage;
    private final double healPercent;
    private final BossEvent.BossBarColor barColor;

    TrialBossState(String id, float scale, double maxHealth, double attackDamage, double armor,
                   double moveSpeed, int pulseInterval, double pulseRadius, double pulseDamage,
                   double healPercent, BossEvent.BossBarColor barColor) {
        this.id = id;
        this.scale = scale;
        this.maxHealth = maxHealth;
        this.attackDamage = attackDamage;
        this.armor = armor;
        this.moveSpeed = moveSpeed;
        this.pulseInterval = pulseInterval;
        this.pulseRadius = pulseRadius;
        this.pulseDamage = pulseDamage;
        this.healPercent = healPercent;
        this.barColor = barColor;
    }

    public static TrialBossState forDifficulty(TrialDifficulty difficulty) {
        return values()[Math.max(0, Math.min(values().length - 1,
                difficulty == null ? 0 : difficulty.ordinal()))];
    }

    public static TrialBossState byIndex(int index) {
        return values()[Math.max(0, Math.min(values().length - 1, index))];
    }

    public String id() {
        return id;
    }

    public float scale() {
        return scale;
    }

    public double maxHealth() {
        return maxHealth;
    }

    public double attackDamage() {
        return attackDamage;
    }

    public double armor() {
        return armor;
    }

    public double moveSpeed() {
        return moveSpeed;
    }

    public int pulseInterval() {
        return pulseInterval;
    }

    public double pulseRadius() {
        return pulseRadius;
    }

    public double pulseDamage() {
        return pulseDamage;
    }

    public double healPercent() {
        return healPercent;
    }

    /** Boss 化技能强度：以下数值随状态档位递增，不读取玩家技能点。 */
    public double critChance() {
        return 0.05 + 0.03 * ordinal();
    }

    public double critMultiplier() {
        return 1.5 + 0.10 * ordinal();
    }

    public double thornsPercent() {
        return 0.05 + 0.05 * ordinal();
    }

    public double regenPercentPerSecond() {
        return 0.002 + 0.001 * ordinal();
    }

    public double armorPenPercent() {
        return 0.04 + 0.02 * ordinal();
    }

    public double trueDamagePercent() {
        return 0.04 + 0.02 * ordinal();
    }

    public double physicalReduction() {
        return 0.05 + 0.03 * ordinal();
    }

    public double magicReduction() {
        return 0.08 + 0.04 * ordinal();
    }

    public double trueReduction() {
        return 0.02 + 0.02 * ordinal();
    }

    public double otherReduction() {
        return 0.04 + 0.03 * ordinal();
    }

    public double reflectChance() {
        return 0.10 + 0.05 * ordinal();
    }

    public double magicSiphonPercent() {
        return 0.02 + 0.01 * ordinal();
    }

    public double lifestealPercent() {
        return 0.012 + 0.004 * ordinal();
    }

    public double attackSpeed() {
        return 4.0 + 0.2 * ordinal();
    }

    /** 飞剑/锤击/三叉戟的基础伤害倍率：1.0 / 1.5 / 2.0 / 2.5。 */
    public double projectileDamageMultiplier() {
        return 1.0 + 0.5 * ordinal();
    }

    public double attackReachBonus() {
        return 0.5 + 0.25 * ordinal();
    }

    /** 低空悬停：脚底离竞技场地的 1～2 格高度（1.15 / 1.35 / 1.55 / 1.75）。 */
    public double hoverHeight() {
        return 1.15 + 0.20 * ordinal();
    }

    /** 空中瞬移间隔：50 / 45 / 40 / 35 tick（2.5 / 2.25 / 2.0 / 1.75 秒）。 */
    public int teleportIntervalTicks() {
        return 50 - 5 * ordinal();
    }

    /** 飞剑弹幕每个 4 tick 发射窗口内、每 tick 的飞剑数量：2 / 3 / 4 / 5。 */
    public int swordBarrageProjectilesPerTick() {
        return 2 + ordinal();
    }

    /** 重型锤击/三叉戟轮换间隔：80 / 70 / 60 / 50 tick（4 / 3.5 / 3 / 2.5 秒）。 */
    public int heavyVolleyIntervalTicks() {
        return 80 - 10 * ordinal();
    }

    /** 近身攻击间隔：按状态攻击速度计算，4 点攻速时约 5 tick 一次。 */
    public int meleeAttackIntervalTicks() {
        return Math.max(4, (int) Math.round(20.0 / attackSpeed()));
    }

    public double absorptionPercent() {
        return 0.08 + 0.01 * ordinal();
    }

    public BossEvent.BossBarColor barColor() {
        return barColor;
    }

    public String nameKey() {
        return "boss_state_" + id;
    }
}
