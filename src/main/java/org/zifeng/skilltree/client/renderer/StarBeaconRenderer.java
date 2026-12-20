package org.zifeng.skilltree.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.zifeng.skilltree.block.StarBeaconBlock;
import org.zifeng.skilltree.blockentity.StarBeaconBlockEntity;

/**
 * 星能信标光柱渲染（目标 4 视觉升级，2026-12-20）。
 * <p>26.1.2：方块实体渲染改为「创建渲染状态 → 提取字段 → submit 提交几何」三步模型；
 * 光柱几何复用原版 {@link BeaconRenderer#submitBeaconBeam}，颜色为银白/冷青；
 * 星座星尘由服务端低频粒子提供。
 */
public class StarBeaconRenderer implements BlockEntityRenderer<StarBeaconBlockEntity, StarBeaconRenderer.State> {
    private static final int BEAM_HEIGHT = 256;
    // 26.1.2：submitBeaconBeam 的 color 直接传给 VertexConsumer#setColor(int)（ARGB），必须带 FF alpha。
    private static final int BEAM_COLOR = 0xFFCDEEFF;

    /** 渲染状态：只保存本渲染器需要的数据（世界空间光柱不需要方块实体引用）。 */
    public static class State extends BlockEntityRenderState {
        public boolean lit;
        public float animationTime;
    }

    public StarBeaconRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(StarBeaconBlockEntity be, State state, float partialTick,
                                   Vec3 cameraPosition, ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTick, cameraPosition, breakProgress);
        BlockState blockState = be.getBlockState();
        state.lit = blockState.getBlock() instanceof StarBeaconBlock
                && blockState.getValue(StarBeaconBlock.LIT);
        state.animationTime = be.getLevel() != null
                ? Math.floorMod(be.getLevel().getGameTime(), 40) + partialTick : 0.0F;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector,
                       CameraRenderState camera) {
        if (!state.lit) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0.0, 1.0, 0.0);
        BeaconRenderer.submitBeaconBeam(poseStack, submitNodeCollector, BeaconRenderer.BEAM_LOCATION,
                1.0F, state.animationTime, 0, BEAM_HEIGHT, BEAM_COLOR, 0.18F, 0.28F);
        poseStack.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public AABB getRenderBoundingBox(StarBeaconBlockEntity be) {
        return new AABB(be.getBlockPos()).expandTowards(1.0, BEAM_HEIGHT + 1.0, 1.0);
    }

    @Override
    public boolean shouldRender(StarBeaconBlockEntity be, Vec3 cameraPos) {
        if (be.getLevel() == null) {
            return false;
        }
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof StarBeaconBlock) || !state.getValue(StarBeaconBlock.LIT)) {
            return false;
        }
        return cameraPos.distanceToSqr(be.getBlockPos().getX() + 0.5,
                be.getBlockPos().getY() + 0.5, be.getBlockPos().getZ() + 0.5) < 96.0 * 96.0;
    }
}
