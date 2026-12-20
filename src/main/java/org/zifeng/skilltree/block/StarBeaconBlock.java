package org.zifeng.skilltree.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import org.zifeng.skilltree.blockentity.StarBeaconBlockEntity;
import org.zifeng.skilltree.data.PlayerSkillSavedData;
import org.zifeng.skilltree.init.ModBlockEntities;

/**
 * 星能信标（目标 4，2026-12-20）。
 *
 * <p>方块只负责 UI 权限门与生命周期；投影能力/耗能由 {@link StarBeaconBlockEntity} 负责。
 * 只有主人或主人授权的玩家能打开管理界面；未授权交互会被拒绝。
 */
public class StarBeaconBlock extends BaseEntityBlock {
    public static final MapCodec<StarBeaconBlock> CODEC = simpleCodec(StarBeaconBlock::new);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public StarBeaconBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StarBeaconBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        return level.isClientSide ? null : (lvl, pos, st, be) -> {
            if (be instanceof StarBeaconBlockEntity beacon) {
                StarBeaconBlockEntity.serverTick(lvl, pos, st, beacon);
            }
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hitResult) {
        if (!level.isClientSide) {
            if (level.getBlockEntity(pos) instanceof StarBeaconBlockEntity beacon) {
                if (beacon.canManage(player)) {
                    player.openMenu(beacon);
                    return InteractionResult.CONSUME;
                }
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "chat.zifeng_s_custom_skill_tree.beacon_no_permission"));
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel) {
            // 方块被替换/拆除时解除主人计数绑定；区块卸载不经过 Block.onRemove。
            PlayerSkillSavedData.get(serverLevel)
                    .unbindMachine(StarBeaconBlockEntity.machineKey(serverLevel, pos));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
