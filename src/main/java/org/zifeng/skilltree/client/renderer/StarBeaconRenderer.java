package org.zifeng.skilltree.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.zifeng.skilltree.block.StarBeaconBlock;
import org.zifeng.skilltree.blockentity.StarBeaconBlockEntity;

/**
 * 星能信标光柱渲染（目标 4 视觉升级，2026-12-20）。
 * 复用原版信标光柱渲染管线，颜色为银白/冷青；星座星尘由服务端低频粒子提供。
 */
public class StarBeaconRenderer implements BlockEntityRenderer<StarBeaconBlockEntity> {
    private static final int BEAM_HEIGHT = 256;
    private static final int BEAM_COLOR = 0xCDEEFF;

    public StarBeaconRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(StarBeaconBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        if (be.getLevel() == null) {
            return;
        }
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof StarBeaconBlock) || !state.getValue(StarBeaconBlock.LIT)) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0.0, 1.0, 0.0);
        BeaconRenderer.renderBeaconBeam(poseStack, bufferSource, BeaconRenderer.BEAM_LOCATION,
                partialTick, 1.0F, be.getLevel().getGameTime(), 0, BEAM_HEIGHT, BEAM_COLOR,
                0.18F, 0.28F);
        poseStack.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(StarBeaconBlockEntity be) {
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
