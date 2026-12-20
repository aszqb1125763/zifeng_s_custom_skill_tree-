package org.zifeng.skilltree.init;

import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.menu.SkillPointConverterMenu;
import org.zifeng.skilltree.menu.StarBeaconMenu;
import org.zifeng.skilltree.menu.TrialGateMenu;

public class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(net.minecraftforge.registries.ForgeRegistries.MENU_TYPES, SkillTreeMod.MOD_ID);

    public static final RegistryObject<MenuType<SkillPointConverterMenu>> SKILL_POINT_CONVERTER =
            MENUS.register("star_energy_converter",
                    () -> new MenuType<>(SkillPointConverterMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public static final RegistryObject<MenuType<StarBeaconMenu>> STAR_BEACON =
            MENUS.register("star_beacon",
                    () -> new MenuType<>(StarBeaconMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public static final RegistryObject<MenuType<TrialGateMenu>> TRIAL_GATE =
            MENUS.register("trial_gate",
                    () -> new MenuType<>(TrialGateMenu::new, FeatureFlags.DEFAULT_FLAGS));
}
