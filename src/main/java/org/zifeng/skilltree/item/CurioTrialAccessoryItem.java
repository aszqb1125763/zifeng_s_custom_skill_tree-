package org.zifeng.skilltree.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import org.zifeng.skilltree.SkillTreeMod;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.function.Consumer;

/**
 * Curios 兼容版试炼饰品。
 *
 * <p>星辉指环（ring）是“自占槽”饰品：装备时向同类型槽位申请额外 1 个槽位，并限制同类只允许
 * 一件，避免无限叠槽。槽位修改器使用 transient 方式，退出/死亡/重登后由物品重新装备或
 * curioTick 补回，避免把临时状态写死进玩家存档。
 */
public class CurioTrialAccessoryItem extends TrialAccessoryItem implements ICurioItem {
    private static final Identifier SELF_SLOT_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "self_slot_extra");

    public CurioTrialAccessoryItem(Properties properties, String slotId, boolean selfSlot,
                                   String bonusTooltipKey) {
        super(properties, slotId, selfSlot, bonusTooltipKey);
    }

    @Override
    public Multimap<Holder<Attribute>, AttributeModifier> getAttributeModifiers(SlotContext slotContext,
                                                                                 Identifier id,
                                                                                 ItemStack stack) {
        ImmutableMultimap.Builder<Holder<Attribute>, AttributeModifier> builder = ImmutableMultimap.builder();
        if ("ring".equals(getSlotId())) {
            builder.put(Attributes.ATTACK_DAMAGE,
                    new AttributeModifier(id, 2.0D, AttributeModifier.Operation.ADD_VALUE));
        } else if ("necklace".equals(getSlotId())) {
            builder.put(Attributes.MAX_HEALTH,
                    new AttributeModifier(id, 4.0D, AttributeModifier.Operation.ADD_VALUE));
            builder.put(Attributes.ARMOR,
                    new AttributeModifier(id, 2.0D, AttributeModifier.Operation.ADD_VALUE));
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
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        addAccessoryTooltip(tooltip, true);
        if (CuriosApi.getSlot(getSlotId(), true).isEmpty()) {
            tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.accessory.slot_missing",
                            Component.translatable("tooltip.zifeng_s_custom_skill_tree.slot." + getSlotId()))
                    .withStyle(ChatFormatting.RED));
        }
    }

    private void ensureSelfSlot(SlotContext slotContext) {
        if (!isSelfSlot() || slotContext.entity() == null
                || slotContext.entity().level().isClientSide()) {
            return;
        }
        CuriosApi.getCuriosInventory(slotContext.entity()).ifPresent(handler -> {
            boolean has = handler.getModifiers().get(getSlotId()).stream()
                    .anyMatch(modifier -> modifier.id().equals(SELF_SLOT_MODIFIER_ID));
            if (!has) {
                handler.addTransientSlotModifier(getSlotId(), SELF_SLOT_MODIFIER_ID, 1.0D,
                        AttributeModifier.Operation.ADD_VALUE);
            }
        });
    }

    private void removeSelfSlot(SlotContext slotContext) {
        if (!isSelfSlot() || slotContext.entity() == null
                || slotContext.entity().level().isClientSide()) {
            return;
        }
        CuriosApi.getCuriosInventory(slotContext.entity())
                .ifPresent(handler -> handler.removeSlotModifier(getSlotId(), SELF_SLOT_MODIFIER_ID));
    }
}
