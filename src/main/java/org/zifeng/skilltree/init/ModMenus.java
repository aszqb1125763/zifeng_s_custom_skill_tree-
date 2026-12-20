package org.zifeng.skilltree.init;

import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.menu.SkillPointConverterMenu;
import org.zifeng.skilltree.menu.StarBeaconMenu;
import org.zifeng.skilltree.menu.TrialGateMenu;

public class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(net.minecraft.core.registries.Registries.MENU, SkillTreeMod.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<SkillPointConverterMenu>> SKILL_POINT_CONVERTER =
            MENUS.register("star_energy_converter",
                    () -> new MenuType<>(SkillPointConverterMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public static final DeferredHolder<MenuType<?>, MenuType<StarBeaconMenu>> STAR_BEACON =
            MENUS.register("star_beacon",
                    () -> new MenuType<>(StarBeaconMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public static final DeferredHolder<MenuType<?>, MenuType<TrialGateMenu>> TRIAL_GATE =
            MENUS.register("trial_gate",
                    () -> new MenuType<>(TrialGateMenu::new, FeatureFlags.DEFAULT_FLAGS));
}
