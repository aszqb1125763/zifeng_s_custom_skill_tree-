package org.zifeng.skilltree.init;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.entity.ZifengBossEntity;

/**
 * 实体注册（26.1.2 新增）：试炼 Boss「子枫投影」（目标 6）。
 * <p>26.1.2：EntityType.Builder#build 需要 ResourceKey，使用 {@link DeferredRegister.Entities}
 * 的 {@code registerEntityType} 由注册名推导 key（与 NeoForge MDK 推荐写法一致）。
 */
public class ModEntities {
    public static final DeferredRegister.Entities ENTITIES = DeferredRegister.createEntities(SkillTreeMod.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<ZifengBossEntity>> ZIFENG_BOSS =
            ENTITIES.registerEntityType("zifeng_boss", ZifengBossEntity::new, MobCategory.MONSTER,
                    builder -> builder
                            .sized(0.6F, 1.8F)
                            .clientTrackingRange(10)
                            .updateInterval(2));
}
