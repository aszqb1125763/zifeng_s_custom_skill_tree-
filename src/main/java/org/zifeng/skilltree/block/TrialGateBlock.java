package org.zifeng.skilltree.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.zifeng.skilltree.blockentity.TrialGateBlockEntity;
import org.zifeng.skilltree.init.ModBlockEntities;
import org.zifeng.skilltree.init.ModItems;
import org.zifeng.skilltree.trial.TrialManager;

/**
 * 试炼之门平台的一个 1×1 半格方块（目标 5，2026-12-20）。
 * 9 个方块组成 3×3 平台，由 TrialGateItem 原子放置；CENTER 标记中心块。
 * 中心块带方块实体，负责渲染上方的星门光幕与星环；FACING 决定星门朝向。
 * 拆除任意一块会整组拆除平台并只掉落一个试炼之门物品。
 */
public class TrialGateBlock extends BaseEntityBlock {
    public static final MapCodec<TrialGateBlock> CODEC = simpleCodec(TrialGateBlock::new);
    public static final BooleanProperty CENTER = BooleanProperty.create("center");
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape PLATFORM = Shapes.box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0);
    private static final ThreadLocal<Boolean> DISMANTLING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public TrialGateBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(CENTER, true)
                .setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(CENTER, FACING);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return PLATFORM;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return PLATFORM;
    }

    @Override
    protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return PLATFORM;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(CENTER) ? new TrialGateBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide() || !state.getValue(CENTER)) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (be instanceof TrialGateBlockEntity gate) {
                TrialGateBlockEntity.serverTick(lvl, pos, st, gate);
            }
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hitResult) {
        if (!level.isClientSide()) {
            TrialManager.openGateMenu(player);
        }
        return InteractionResult.SUCCESS;
    }

    /** 找平台中心块：当前是中心直接返回；否则在水平 3×3 中找 CENTER=true 的块。 */
    public static BlockPos findCenter(Level level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof TrialGateBlock && state.getValue(CENTER)) {
            return pos;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos cand = pos.offset(dx, 0, dz);
                BlockState candState = level.getBlockState(cand);
                if (candState.getBlock() instanceof TrialGateBlock && candState.getValue(CENTER)) {
                    return cand;
                }
            }
        }
        return null;
    }

    /** 移除中心周围 3×3 的全部平台块；内部重入由 DISMANTLING 隔离。 */
    public static void dismantle(Level level, BlockPos center) {
        boolean previous = DISMANTLING.get();
        DISMANTLING.set(true);
        try {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos part = center.offset(dx, 0, dz);
                    if (level.getBlockState(part).getBlock() instanceof TrialGateBlock) {
                        level.setBlock(part, Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            }
        } finally {
            DISMANTLING.set(previous);
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && !DISMANTLING.get()) {
            BlockPos center = findCenter(level, pos, state);
            if (center != null) {
                dismantle(level, center);
                if (!player.isCreative()) {
                    net.minecraft.world.level.block.Block.popResource(level, center,
                            new ItemStack(ModItems.TRIAL_GATE_ITEM.get()));
                }
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        if (!DISMANTLING.get()) {
            BlockPos center = findCenter(level, pos, state);
            if (center != null) {
                dismantle(level, center);
                net.minecraft.world.level.block.Block.popResource(level, center,
                        new ItemStack(ModItems.TRIAL_GATE_ITEM.get()));
            }
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }
}
