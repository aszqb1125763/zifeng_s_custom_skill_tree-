package org.zifeng.skilltree.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/**
 * 星尘精华瓶（目标 7/8 商店与试炼奖励消耗品）。
 * 使用后恢复生命并获得一段时间的生命再生 II；不涉及技能点、金币或任何试炼状态。
 */
public class StardustFlaskItem extends Item {
    private static final int COOLDOWN_TICKS = 400;

    public StardustFlaskItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            player.heal(12.0F);
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 1));
            player.getCooldowns().addCooldown(stack, COOLDOWN_TICKS);
            level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS,
                    1.0F, 1.0F);
            if (!(player instanceof ServerPlayer sp) || !sp.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.stardust_flask.1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.stardust_flask.2")
                .withStyle(ChatFormatting.AQUA));
    }
}
