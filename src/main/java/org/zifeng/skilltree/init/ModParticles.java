package org.zifeng.skilltree.init;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.zifeng.skilltree.SkillTreeMod;

/** 新增粒子类型（目标 4/5 视觉升级）：星尘/星芒粒子。 */
public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, SkillTreeMod.MOD_ID);

    public static final RegistryObject<SimpleParticleType> STAR_SPARK =
            PARTICLE_TYPES.register("star_spark", () -> new SimpleParticleType(false));

    private ModParticles() {
    }
}
