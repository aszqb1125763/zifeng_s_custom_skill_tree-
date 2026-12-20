package org.zifeng.skilltree.init;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.compat.CuriosCompat;
import org.zifeng.skilltree.compat.CuriosCompatFactory;
import org.zifeng.skilltree.item.StardustFlaskItem;
import org.zifeng.skilltree.item.StarBeaconItem;
import org.zifeng.skilltree.item.TrialAccessoryItem;
import org.zifeng.skilltree.item.TrialBladeItem;
import org.zifeng.skilltree.item.TrialGateItem;

public class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SkillTreeMod.MOD_ID);

    public static final DeferredItem<BlockItem> SKILL_POINT_CONVERTER_ITEM = ITEMS.registerSimpleBlockItem("star_energy_converter", ModBlocks.STAR_ENERGY_CONVERTER);
    public static final DeferredItem<BlockItem> CREATIVE_ENERGY_ITEM = ITEMS.registerSimpleBlockItem("creative_energy_block", ModBlocks.CREATIVE_ENERGY);
    public static final DeferredItem<StarBeaconItem> STAR_BEACON_ITEM = ITEMS.registerItem(
            "star_beacon",
            props -> new StarBeaconItem(ModBlocks.STAR_BEACON.get(), props),
            props -> props.useBlockDescriptionPrefix());
    public static final DeferredItem<TrialGateItem> TRIAL_GATE_ITEM = ITEMS.registerItem(
            "trial_gate",
            props -> new TrialGateItem(ModBlocks.TRIAL_GATE.get(), props),
            props -> props.useBlockDescriptionPrefix());

    // ============ 目标 7/8：试炼奖励与商店物品 ============
    public static final DeferredItem<Item> STARDUST_FLASK = ITEMS.registerItem(
            "stardust_flask",
            StardustFlaskItem::new,
            props -> props.stacksTo(16).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> TRIAL_BLADE = ITEMS.registerItem(
            "trial_blade",
            TrialBladeItem::new,
            // 2026-12-20 第二轮试炼调整：基础攻击 13 + 下界合金材质加成 4 → 最终攻击伤害 18。
            props -> props.sword(ToolMaterial.NETHERITE, 13.0F, -2.3F)
                    .fireResistant().rarity(Rarity.RARE));
    public static final DeferredItem<Item> STARLIGHT_RING = ITEMS.registerItem("starlight_ring", props -> {
        Item.Properties properties = props.stacksTo(1).rarity(Rarity.RARE);
        return CuriosCompat.isLoaded()
                ? CuriosCompatFactory.createStarlightRing(properties)
                : new TrialAccessoryItem(properties, "ring", true,
                        "tooltip.zifeng_s_custom_skill_tree.starlight_ring.1");
    }, () -> new Item.Properties());
    public static final DeferredItem<Item> ECHO_AMULET = ITEMS.registerItem("echo_amulet", props -> {
        Item.Properties properties = props.stacksTo(1).rarity(Rarity.EPIC);
        return CuriosCompat.isLoaded()
                ? CuriosCompatFactory.createEchoAmulet(properties)
                : new TrialAccessoryItem(properties, "necklace", false,
                        "tooltip.zifeng_s_custom_skill_tree.echo_amulet.1");
    }, () -> new Item.Properties());
}
