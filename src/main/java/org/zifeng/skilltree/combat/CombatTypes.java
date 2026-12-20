package org.zifeng.skilltree.combat;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import org.zifeng.skilltree.init.ModDamageTypes;

/**
 * 统一的战斗伤害分类器（目标 2 的类型定义）。
 *
 * <p>分类顺序固定，避免同一伤害落入多类：
 * <ol>
 *   <li>真伤：伤及“穿透无敌 / 真伤标签 / 自定义混沌”的伤害；</li>
 *   <li>其他（先于法术）：火焰/摔落/溺水/冻结/闪电标签，或无直接/间接来源实体的伤害；</li>
 *   <li>法术：按现有奥术防护规则——{@code BYPASSES_ARMOR} 且不穿透无敌；</li>
 *   <li>物理：其余伤害。</li>
 * </ol>
 */
public final class CombatTypes {
    private CombatTypes() {
    }

    /** 数据包可扩展的真伤标签：把任意伤害类型加入本标签即可归入真伤支线。 */
    public static final TagKey<DamageType> TRUE_DAMAGE_TAG =
            TagKey.create(Registries.DAMAGE_TYPE,
                    ResourceLocation.fromNamespaceAndPath(
                            org.zifeng.skilltree.SkillTreeMod.MOD_ID, "true_damage"));

    /** 已知的 DE 混沌伤害类型（未装 DE 时注册表中不存在，is(ResourceKey) 安全返回 false）。 */
    private static final ResourceKey<DamageType> DE_CHAOS_IMPLOSION =
            ResourceKey.create(Registries.DAMAGE_TYPE,
                    ResourceLocation.fromNamespaceAndPath("draconicevolution", "chaos_implosion"));

    public static CombatKind classify(DamageSource source) {
        if (source == null) {
            return CombatKind.OTHER;
        }
        if (isTrueDamage(source)) {
            return CombatKind.TRUE;
        }
        // 环境标签优先于“穿甲=法术”的旧判据：原版摔落/火焰等也带 BYPASSES_ARMOR，
        // 若先判魔法会被错误归入法术支线。
        if (isEnvironmental(source)) {
            return CombatKind.OTHER;
        }
        if (isMagicDamage(source)) {
            return CombatKind.MAGIC;
        }
        if (!hasAnyEntity(source)) {
            return CombatKind.OTHER;
        }
        return CombatKind.PHYSICAL;
    }

    public static boolean isTrueDamage(DamageSource source) {
        return source != null
                && (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || source.is(TRUE_DAMAGE_TAG)
                || source.is(ModDamageTypes.chaosDamageKey())
                || source.is(DE_CHAOS_IMPLOSION));
    }

    /** 与既有奥术防护分类保持一致：护甲无效但不无视无敌的伤害。 */
    public static boolean isMagicDamage(DamageSource source) {
        return source != null
                && source.is(DamageTypeTags.BYPASSES_ARMOR)
                && !isTrueDamage(source)
                && !isEnvironmental(source);
    }

    public static boolean isEnvironmental(DamageSource source) {
        return source != null
                && (source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypeTags.IS_DROWNING)
                || source.is(DamageTypeTags.IS_FREEZING)
                || source.is(DamageTypeTags.IS_LIGHTNING));
    }

    public static boolean hasAnyEntity(DamageSource source) {
        return source != null && (source.getDirectEntity() != null || source.getEntity() != null);
    }
}
