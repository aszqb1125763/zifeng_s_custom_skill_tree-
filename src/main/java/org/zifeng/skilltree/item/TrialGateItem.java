package org.zifeng.skilltree.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.zifeng.skilltree.block.TrialGateBlock;

import java.util.function.Consumer;

/**
 * 试炼之门物品：一次放置 3×3、半格高的平台（目标 5）。
 * 先校验 9 个位置都为空再整体放置，避免只放下一部分或覆盖建筑。
 */
public class TrialGateItem extends BlockItem {
    public TrialGateItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null || !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        BlockPos center = context.getClickedPos().relative(context.getClickedFace());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos part = center.offset(dx, 0, dz);
                if (!level.isInWorldBounds(part) || !level.isEmptyBlock(part)) {
                    return InteractionResult.FAIL;
                }
            }
        }
        if (!level.isClientSide()) {
            BlockState baseState = getBlock().defaultBlockState();
            net.minecraft.core.Direction facing = player.getDirection();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos part = center.offset(dx, 0, dz);
                    boolean isCenter = dx == 0 && dz == 0;
                    level.setBlock(part, baseState
                            .setValue(TrialGateBlock.CENTER, isCenter)
                            .setValue(TrialGateBlock.FACING, facing), 3);
                }
            }
            ItemStack stack = context.getItemInHand();
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            SoundType sound = baseState.getSoundType(level, center, player);
            level.playSound(null, center, sound.getPlaceSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.trial_gate.1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.trial_gate.2")
                .withStyle(ChatFormatting.AQUA));
        tooltip.accept(Component.translatable("tooltip.zifeng_s_custom_skill_tree.trial_gate.3")
                .withStyle(ChatFormatting.DARK_PURPLE));
    }
}
