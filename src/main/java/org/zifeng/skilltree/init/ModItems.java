package org.zifeng.skilltree.init;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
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
    public static final DeferredItem<StarBeaconItem> STAR_BEACON_ITEM = ITEMS.register(
            "star_beacon", () -> new StarBeaconItem(ModBlocks.STAR_BEACON.get(), new net.minecraft.world.item.Item.Properties()));
    public static final DeferredItem<TrialGateItem> TRIAL_GATE_ITEM = ITEMS.register(
            "trial_gate", () -> new TrialGateItem(ModBlocks.TRIAL_GATE.get(), new net.minecraft.world.item.Item.Properties()));

    // ============ 目标 7/8：试炼奖励与商店物品 ============
    public static final DeferredItem<Item> STARDUST_FLASK = ITEMS.register(
            "stardust_flask", () -> new StardustFlaskItem(new Item.Properties().stacksTo(16)
                    .rarity(Rarity.UNCOMMON)));
    public static final DeferredItem<Item> TRIAL_BLADE = ITEMS.register(
            "trial_blade", () -> new TrialBladeItem(new Item.Properties()
                    .attributes(SwordItem.createAttributes(Tiers.NETHERITE, 13.0F, -2.3F))
                    .fireResistant().rarity(Rarity.RARE)));
    public static final DeferredItem<Item> STARLIGHT_RING = ITEMS.register("starlight_ring", () -> {
        Item.Properties properties = new Item.Properties().stacksTo(1).rarity(Rarity.RARE);
        return CuriosCompat.isLoaded()
                ? CuriosCompatFactory.createStarlightRing(properties)
                : new TrialAccessoryItem(properties, "ring", true,
                        "tooltip.zifeng_s_custom_skill_tree.starlight_ring.1");
    });
    public static final DeferredItem<Item> ECHO_AMULET = ITEMS.register("echo_amulet", () -> {
        Item.Properties properties = new Item.Properties().stacksTo(1).rarity(Rarity.EPIC);
        return CuriosCompat.isLoaded()
                ? CuriosCompatFactory.createEchoAmulet(properties)
                : new TrialAccessoryItem(properties, "necklace", false,
                        "tooltip.zifeng_s_custom_skill_tree.echo_amulet.1");
    });
}
