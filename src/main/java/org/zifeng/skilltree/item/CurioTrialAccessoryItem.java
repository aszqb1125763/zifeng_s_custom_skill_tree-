package org.zifeng.skilltree.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * Curios 兼容版试炼饰品（1.20.1 / Curios 5.x）。
 *
 * <p>星缘指环（ring）是“自占槽”饰品：装备时向同类型槽位申请额外 1 个槽位，并限制同类只允许
 * 一件，避免无限叠槽。槽位修改器使用 transient 方式，退出/死亡/重登后由物品重新装备或
 * curioTick 补回，避免把临时状态写死进玩家存档。
 *
 * <p>1.20.1 适配：Curios 5.x 的属性修饰器使用 {@code UUID} 标识，返回类型为
 * {@code Multimap<Attribute, AttributeModifier>}；{@code getCuriosInventory} 返回
 * {@code LazyOptional}。
 */
public class CurioTrialAccessoryItem extends TrialAccessoryItem implements ICurioItem {
    /** 固定 UUID + 名称，供 transient 槽位修改器识别与移除（不写入存档）。 */
    private static final UUID SELF_SLOT_MODIFIER_UUID =
            UUID.nameUUIDFromBytes("zifeng_s_custom_skill_tree:self_slot_extra".getBytes(StandardCharsets.UTF_8));
    private static final String SELF_SLOT_MODIFIER_NAME = "zifeng_s_custom_skill_tree:self_slot_extra";

    public CurioTrialAccessoryItem(Properties properties, String slotId, boolean selfSlot,
                                   String bonusTooltipKey) {
        super(properties, slotId, selfSlot, bonusTooltipKey);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(SlotContext slotContext,
                                                                       UUID id, ItemStack stack) {
        ImmutableMultimap.Builder<Attribute, AttributeModifier> builder = ImmutableMultimap.builder();
        if ("ring".equals(getSlotId())) {
            builder.put(Attributes.ATTACK_DAMAGE,
                    new AttributeModifier(id, "zifeng_s_custom_skill_tree.accessory.ring",
                            2.0D, AttributeModifier.Operation.ADDITION));
        } else if ("necklace".equals(getSlotId())) {
            builder.put(Attributes.MAX_HEALTH,
                    new AttributeModifier(id, "zifeng_s_custom_skill_tree.accessory.necklace.health",
                            4.0D, AttributeModifier.Operation.ADDITION));
            builder.put(Attributes.ARMOR,
                    new AttributeModifier(id, "zifeng_s_custom_skill_tree.accessory.necklace.armor",
                            2.0D, AttributeModifier.Operation.ADDITION));
        }
        return builder.build();
    }

    @Override
    public void onEquip(SlotContext slotContext, ItemStack previousStack, ItemStack stack) {
        ensureSelfSlot(slotContext);
    }

    @Override
    public void onUnequip(SlotContext slotContext, ItemStack newStack, ItemStack stack) {
        removeSelfSlot(slotContext);
    }

    @Override
    public void curioTick(SlotContext slotContext, ItemStack stack) {
        ensureSelfSlot(slotContext);
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        if (isSelfSlot() && slotContext.entity() != null) {
            boolean another = CuriosApi.getCuriosInventory(slotContext.entity())
                    .map(inv -> inv.findFirstCurio(s -> s.getItem() instanceof TrialAccessoryItem item
                            && item.isSelfSlot()).isPresent())
                    .orElse(false);
            if (another) {
                return false;
            }
        }
        return ICurioItem.super.canEquip(slotContext, stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level context, List<Component> tooltip,
                                TooltipFlag flag) {
        addAccessoryTooltip(tooltip, true);
        if (CuriosApi.getSlot(getSlotId(), true).isEmpty()) {
            tooltip.add(Component.translatable("tooltip.zifeng_s_custom_skill_tree.accessory.slot_missing",
                            Component.translatable("tooltip.zifeng_s_custom_skill_tree.slot." + getSlotId()))
                    .withStyle(ChatFormatting.RED));
        }
    }

    private void ensureSelfSlot(SlotContext slotContext) {
        if (!isSelfSlot() || slotContext.entity() == null
                || slotContext.entity().level().isClientSide) {
            return;
        }
        CuriosApi.getCuriosInventory(slotContext.entity()).ifPresent(handler -> {
            boolean has = handler.getModifiers().get(getSlotId()).stream()
                    .anyMatch(modifier -> SELF_SLOT_MODIFIER_UUID.equals(modifier.getId()));
            if (!has) {
                handler.addTransientSlotModifier(getSlotId(), SELF_SLOT_MODIFIER_UUID,
                        SELF_SLOT_MODIFIER_NAME, 1.0D, AttributeModifier.Operation.ADDITION);
            }
        });
    }

    private void removeSelfSlot(SlotContext slotContext) {
        if (!isSelfSlot() || slotContext.entity() == null
                || slotContext.entity().level().isClientSide) {
            return;
        }
        CuriosApi.getCuriosInventory(slotContext.entity())
                .ifPresent(handler -> handler.removeSlotModifier(getSlotId(), SELF_SLOT_MODIFIER_UUID));
    }
}
