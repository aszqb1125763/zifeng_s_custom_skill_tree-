package org.zifeng.skilltree.compat;

import net.minecraft.world.item.Item;
import org.zifeng.skilltree.item.CurioTrialAccessoryItem;

/**
 * 仅在 Curios 已加载时调用的工厂，避免未安装 Curios 的整合包加载 Curios API 类。
 */
public final class CuriosCompatFactory {
    private CuriosCompatFactory() {
    }

    public static Item createStarlightRing(Item.Properties properties) {
        return new CurioTrialAccessoryItem(properties, "ring", true,
                "tooltip.zifeng_s_custom_skill_tree.starlight_ring.1");
    }

    public static Item createEchoAmulet(Item.Properties properties) {
        return new CurioTrialAccessoryItem(properties, "necklace", false,
                "tooltip.zifeng_s_custom_skill_tree.echo_amulet.1");
    }
}
