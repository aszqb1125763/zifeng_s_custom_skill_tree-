package org.zifeng.skilltree.init;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import org.zifeng.skilltree.SkillTreeMod;

/**
 * 本模组伤害类型的资源键。
 *
 * <p>1.20.1 的 damage_type 是数据包注册表，不是可以由 DeferredRegister 注入的 Forge 注册表；
 * 对应条目在 {@code data/zifeng_s_custom_skill_tree/damage_type/chaos_damage.json} 与
 * {@code true_damage.json}、{@code trial_boss_pierce.json} 中。这里只保留 ResourceKey／TagKey 工厂，绝不能在静态初始化时
 * 创建 RegistryObject，否则首次在游戏运行期加载该类会触发注册表冻结后的写入。</p>
 */
public class ModDamageTypes {
    /** 混沌伤害标签（与 DE 对齐，供 getDamageLevel 判定）。 */
    public static TagKey<DamageType> chaoticTag() {
        return TagKey.create(Registries.DAMAGE_TYPE,
                new ResourceLocation("draconicevolution", "chaotic"));
    }

    /** 真实伤害类型的 ResourceKey（供构造 DamageSource）。 */
    public static ResourceKey<DamageType> trueDamageKey() {
        return ResourceKey.create(Registries.DAMAGE_TYPE,
                new ResourceLocation(SkillTreeMod.MOD_ID, "true_damage"));
    }

    /** 混沌伤害类型的 ResourceKey（供构造 DamageSource）。 */
    public static ResourceKey<DamageType> chaosDamageKey() {
        return ResourceKey.create(Registries.DAMAGE_TYPE, chaosDamageId());
    }

    public static ResourceLocation chaosDamageId() {
        return new ResourceLocation(SkillTreeMod.MOD_ID, "chaos_damage");
    }

    /** 试炼 Boss 破甲真伤类型的 ResourceKey（供构造 DamageSource）。 */
    public static ResourceKey<DamageType> trialBossPierceKey() {
        return ResourceKey.create(Registries.DAMAGE_TYPE, trialBossPierceId());
    }

    public static ResourceLocation trialBossPierceId() {
        return new ResourceLocation(SkillTreeMod.MOD_ID, "trial_boss_pierce");
    }
}
