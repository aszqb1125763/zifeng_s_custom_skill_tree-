package org.zifeng.skilltree.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.zifeng.skilltree.block.TrialGateBlock;
import org.zifeng.skilltree.init.ModBlockEntities;
import org.zifeng.skilltree.init.ModParticles;

/**
 * 试炼星门中心方块实体（目标 5 视觉升级）。
 * 服务端只负责低频率星尘粒子；星环/光幕动画完全由客户端方块实体渲染器完成。
 */
public class TrialGateBlockEntity extends BlockEntity {
    private static final int PARTICLE_INTERVAL = 6;
    private static final double RING_CENTER_Y = 1.95;
    private static final double RING_CENTER_OFFSET = 0.9;
    private static final double PARTICLE_PLAYER_RANGE = 48.0;

    public TrialGateBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TRIAL_GATE.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TrialGateBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        long time = level.getGameTime();
        if (Math.floorMod(time + pos.hashCode(), PARTICLE_INTERVAL) != 0) {
            return;
        }
        double cx = pos.getX() + 0.5 + state.getValue(TrialGateBlock.FACING).getStepX() * RING_CENTER_OFFSET;
        double cy = pos.getY() + RING_CENTER_Y;
        double cz = pos.getZ() + 0.5 + state.getValue(TrialGateBlock.FACING).getStepZ() * RING_CENTER_OFFSET;
        if (serverLevel.getNearestPlayer(cx, cy, cz, PARTICLE_PLAYER_RANGE, false) == null) {
            return;
        }
        if (be.onlyRemoved()) {
            return;
        }
        RandomSource random = serverLevel.random;
        double angle = random.nextDouble() * Math.PI * 2.0;
        double radius = 1.15 + random.nextDouble() * 0.45;
        double px = cx + Math.cos(angle) * radius;
        double py = cy + Math.sin(angle) * radius;
        double pz = cz;
        // 星环平面垂直于 FACING；在东西朝向时把水平轴转到 Z 方向。
        if (state.getValue(TrialGateBlock.FACING).getAxis() == net.minecraft.core.Direction.Axis.X) {
            px = cx;
            pz = cz + Math.cos(angle) * radius;
        }
        serverLevel.sendParticles(ModParticles.STAR_SPARK.get(), px, py, pz, 1,
                0.01, 0.01, 0.01, 0.0);
    }

    private boolean onlyRemoved() {
        return this.isRemoved();
    }

    /** 1.20.1 Forge：星环会在底座上方与四周略微外溢，扩展包围盒避免视角在星门边缘时被剔除。 */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition.getX() - 2.2, worldPosition.getY() - 0.2,
                worldPosition.getZ() - 2.2, worldPosition.getX() + 3.2,
                worldPosition.getY() + 3.8, worldPosition.getZ() + 3.2);
    }
}
