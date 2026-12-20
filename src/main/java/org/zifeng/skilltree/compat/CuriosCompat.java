package org.zifeng.skilltree.compat;

import net.minecraftforge.fml.ModList;

/**
 * Curios 可选兼容入口。此类只引用 NeoForge 的 ModList，不直接加载 Curios 类；
 * 真正创建 Curio 物品的工厂放在 CuriosCompatFactory，只有安装 Curios 时才会被类加载。
 */
public final class CuriosCompat {
    private CuriosCompat() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded("curios");
    }
}
