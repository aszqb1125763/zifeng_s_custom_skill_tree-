package org.zifeng.skilltree.client.renderer;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.block.TrialGateBlock;
import org.zifeng.skilltree.blockentity.TrialGateBlockEntity;

/**
 * 试炼星门渲染器（目标 5 视觉升级，2026-12-20）。
 *
 * <p>完全在客户端方块实体渲染阶段绘制：固定 128 段银白金属星环 + 4×4 图集动画光幕 + 加法光晕。
 * 不创建服务端实体、不每帧重建网格、不每帧向服务端发包。
 *
 * <p>2026-12-20 第四轮：星环由 32 段提高到 128 段并提高光幕/光晕贴图分辨率、启用线性过滤和
 * mipmap，显著减轻圆环和光幕边缘锯齿；光幕旋转和 16 帧切换改用 partialTick 连续插值，
 * 相邻帧用 vertex alpha 交叉淡化，避免每 3 tick 跳帧造成的卡顿感。几何/贴图仍是固定的
 * 资源，不存在逐帧重建贴图、创建实体或向服务端发包。
 */
public class StargateRenderer implements BlockEntityRenderer<TrialGateBlockEntity> {
    private static final ResourceLocation RING_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "textures/entity/stargate_ring.png");
    private static final ResourceLocation PORTAL_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "textures/entity/stargate_portal.png");
    private static final ResourceLocation GLOW_TEXTURE = ResourceLocation.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "textures/entity/stargate_glow.png");

    private static final int SEGMENTS = 128;
    private static final float[] COS = new float[SEGMENTS + 1];
    private static final float[] SIN = new float[SEGMENTS + 1];
    private static final double RING_OUTER = 1.45;
    private static final double RING_INNER = 1.20;
    private static final float RING_HALF_DEPTH = 0.085F;
    private static final double CENTER_Y = 1.95;
    private static final double CENTER_FORWARD = 0.90;
    private static final float PORTAL_RADIUS = 1.17F;
    private static final int PORTAL_COLUMNS = 4;
    private static final int PORTAL_ROWS = 4;
    private static final int PORTAL_FRAMES = PORTAL_COLUMNS * PORTAL_ROWS;
    /** 光幕每个图集帧占用的 tick 数；用 float 时间插值以平滑帧切换。 */
    private static final float PORTAL_FRAME_TICKS = 3.0F;

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double angle = Math.PI * 2.0 * i / SEGMENTS;
            COS[i] = (float) Math.cos(angle);
            SIN[i] = (float) Math.sin(angle);
        }
    }

    /** 暴露 RenderStateShard 的 protected 常量（1.21.1）。 */
    private static final class ShardAccess extends RenderStateShard {
        private ShardAccess() {
            super("zifeng_stargate_shard", () -> {
            }, () -> {
            });
        }

        static final ShaderStateShard POSITION_TEX_SHADER_S = POSITION_TEX_SHADER;
        static final ShaderStateShard POSITION_TEX_COLOR_SHADER_S =
                new ShaderStateShard(GameRenderer::getPositionTexColorShader);
        static final TransparencyStateShard TRANSLUCENT = TRANSLUCENT_TRANSPARENCY;
        static final TransparencyStateShard ADDITIVE = ADDITIVE_TRANSPARENCY;
        static final TransparencyStateShard OPAQUE = NO_TRANSPARENCY;
        static final CullStateShard NO_CULL_S = NO_CULL;
        static final DepthTestStateShard LEQUAL = LEQUAL_DEPTH_TEST;
        static final WriteMaskStateShard COLOR_WRITE_S = COLOR_WRITE;
    }

    private static final class DirectTextureState extends RenderStateShard.TextureStateShard {
        private DirectTextureState(ResourceLocation texture, boolean blur, boolean mipmap) {
            super(texture, blur, mipmap);
        }
    }

    private static final RenderType RING_TYPE = RenderType.create(
            "zifeng_stargate_ring",
            DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS,
            65536, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(ShardAccess.POSITION_TEX_SHADER_S)
                    .setTextureState(new DirectTextureState(RING_TEXTURE, false, true))
                    .setTransparencyState(ShardAccess.OPAQUE)
                    .setCullState(ShardAccess.NO_CULL_S)
                    .setDepthTestState(ShardAccess.LEQUAL)
                    .createCompositeState(false));

    private static final RenderType PORTAL_BLEND_TYPE = RenderType.create(
            "zifeng_stargate_portal_blend",
            DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,
            2048, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(ShardAccess.POSITION_TEX_COLOR_SHADER_S)
                    // 光幕不要 mipmap：远处 mipmap 会把 4×4 漩涡图集平均成一片白，失去漩涡细节。
                    .setTextureState(new DirectTextureState(PORTAL_TEXTURE, true, false))
                    .setTransparencyState(ShardAccess.TRANSLUCENT)
                    .setCullState(ShardAccess.NO_CULL_S)
                    .setDepthTestState(ShardAccess.LEQUAL)
                    .createCompositeState(false));

    private static final RenderType GLOW_TYPE = RenderType.create(
            "zifeng_stargate_glow",
            DefaultVertexFormat.POSITION_TEX,
            VertexFormat.Mode.QUADS,
            1024, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(ShardAccess.POSITION_TEX_SHADER_S)
                    .setTextureState(new DirectTextureState(GLOW_TEXTURE, true, true))
                    // 光晕改用普通半透明混合。ADDITIVE 是 GL_ONE/GL_ONE，贴图 alpha 不参与颜色衰减，
                    // 亮天空上会直接累加成一片白。
                    .setTransparencyState(ShardAccess.TRANSLUCENT)
                    .setWriteMaskState(ShardAccess.COLOR_WRITE_S)
                    .setCullState(ShardAccess.NO_CULL_S)
                    .setDepthTestState(ShardAccess.LEQUAL)
                    .createCompositeState(false));

    public StargateRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(TrialGateBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        if (be.getLevel() == null) {
            return;
        }
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof TrialGateBlock) || !state.getValue(TrialGateBlock.CENTER)) {
            return;
        }
        Direction facing = state.getValue(TrialGateBlock.FACING);
        double time = be.getLevel().getGameTime() + partialTick;

        poseStack.pushPose();
        poseStack.translate(0.5 + facing.getStepX() * CENTER_FORWARD, CENTER_Y,
                0.5 + facing.getStepZ() * CENTER_FORWARD);
        if (facing.getAxis() == Direction.Axis.X) {
            poseStack.mulPose(Axis.YP.rotationDegrees(90.0F));
        }

        // 星门动画常驻显示：不再按玩家与门板的距离隐藏光幕/光晕。
        Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double planeCenterX = be.getBlockPos().getX() + 0.5 + facing.getStepX() * CENTER_FORWARD;
        double planeCenterZ = be.getBlockPos().getZ() + 0.5 + facing.getStepZ() * CENTER_FORWARD;
        double cameraSide = (cameraPos.x - planeCenterX) * facing.getStepX()
                + (cameraPos.z - planeCenterZ) * facing.getStepZ();
        boolean showCurtain = true;

        Matrix4f baseMatrix = poseStack.last().pose();

        // 光晕先画在光幕后面：它只负责星环外侧的柔光，不能再盖在光幕上把漩涡冲成白色。
        if (showCurtain) {
            VertexConsumer glow = bufferSource.getBuffer(GLOW_TYPE);
            float glowRadius = 1.75F;
            // 根据观察侧选择光晕平面深度，保证从星门正反两面看时它都在光幕后面。
            float glowZ = cameraSide >= 0.0 ? -0.04F : 0.04F;
            glow.addVertex(baseMatrix, -glowRadius, -glowRadius, glowZ).setUv(0.0F, 1.0F);
            glow.addVertex(baseMatrix, glowRadius, -glowRadius, glowZ).setUv(1.0F, 1.0F);
            glow.addVertex(baseMatrix, glowRadius, glowRadius, glowZ).setUv(1.0F, 0.0F);
            glow.addVertex(baseMatrix, -glowRadius, glowRadius, glowZ).setUv(0.0F, 0.0F);
        }

        // 半透明星水光幕：4×4 帧图集，用 partialTick 连续旋转并交叉淡化相邻帧。
        if (showCurtain) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees((float) ((time % 360.0) * 0.25)));
            Matrix4f portalMatrix = poseStack.last().pose();
            double framePosition = time / PORTAL_FRAME_TICKS;
            int frameBase = (int) Math.floor(framePosition);
            float frameBlend = (float) (framePosition - frameBase);
            int frameA = Math.floorMod(frameBase, PORTAL_FRAMES);
            int frameB = (frameA + 1) % PORTAL_FRAMES;
            VertexConsumer portal = bufferSource.getBuffer(PORTAL_BLEND_TYPE);
            drawPortalFrame(portal, portalMatrix, frameA, 1.0F - frameBlend);
            if (frameBlend > 0.001F) {
                drawPortalFrame(portal, portalMatrix, frameB, frameBlend);
            }
            poseStack.popPose();
        }

        Matrix4f matrix = poseStack.last().pose();
        drawRing(bufferSource.getBuffer(RING_TYPE), matrix);

        poseStack.popPose();
    }

    private static void drawRing(VertexConsumer vc, Matrix4f matrix) {
        for (int i = 0; i < SEGMENTS; i++) {
            float c0 = COS[i];
            float s0 = SIN[i];
            float c1 = COS[i + 1];
            float s1 = SIN[i + 1];
            float u0 = i / (float) SEGMENTS;
            float u1 = (i + 1) / (float) SEGMENTS;

            float outer0x = (float) (RING_OUTER * c0);
            float outer0y = (float) (RING_OUTER * s0);
            float outer1x = (float) (RING_OUTER * c1);
            float outer1y = (float) (RING_OUTER * s1);
            float inner0x = (float) (RING_INNER * c0);
            float inner0y = (float) (RING_INNER * s0);
            float inner1x = (float) (RING_INNER * c1);
            float inner1y = (float) (RING_INNER * s1);

            // 正反两面环形带
            for (int side = 0; side < 2; side++) {
                float z = side == 0 ? RING_HALF_DEPTH : -RING_HALF_DEPTH;
                quad(vc, matrix,
                        inner0x, inner0y, z, u0, 0.0F,
                        outer0x, outer0y, z, u0, 1.0F,
                        outer1x, outer1y, z, u1, 1.0F,
                        inner1x, inner1y, z, u1, 0.0F);
            }

            // 外缘和内缘，连接正反两面，形成厚度
            quad(vc, matrix,
                    outer0x, outer0y, RING_HALF_DEPTH, u0, 0.25F,
                    outer0x, outer0y, -RING_HALF_DEPTH, u0, 0.75F,
                    outer1x, outer1y, -RING_HALF_DEPTH, u1, 0.75F,
                    outer1x, outer1y, RING_HALF_DEPTH, u1, 0.25F);
            quad(vc, matrix,
                    inner0x, inner0y, -RING_HALF_DEPTH, u0, 0.25F,
                    inner0x, inner0y, RING_HALF_DEPTH, u0, 0.75F,
                    inner1x, inner1y, RING_HALF_DEPTH, u1, 0.75F,
                    inner1x, inner1y, -RING_HALF_DEPTH, u1, 0.25F);
        }
    }

    /** 绘制一帧光幕；alpha 只用于相邻帧交叉淡化，不改变整体亮度中心。 */
    private static void drawPortalFrame(VertexConsumer vc, Matrix4f matrix, int frame, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        int a = Math.round(Math.min(1.0F, alpha) * 255.0F);
        if (a <= 0) {
            return;
        }
        float u0 = (frame % PORTAL_COLUMNS) / (float) PORTAL_COLUMNS;
        float u1 = u0 + 1.0F / PORTAL_COLUMNS;
        float v0 = (frame / PORTAL_COLUMNS) / (float) PORTAL_ROWS;
        float v1 = v0 + 1.0F / PORTAL_ROWS;
        vc.addVertex(matrix, -PORTAL_RADIUS, -PORTAL_RADIUS, 0.0F)
                .setColor(255, 255, 255, a).setUv(u0, v1);
        vc.addVertex(matrix, PORTAL_RADIUS, -PORTAL_RADIUS, 0.0F)
                .setColor(255, 255, 255, a).setUv(u1, v1);
        vc.addVertex(matrix, PORTAL_RADIUS, PORTAL_RADIUS, 0.0F)
                .setColor(255, 255, 255, a).setUv(u1, v0);
        vc.addVertex(matrix, -PORTAL_RADIUS, PORTAL_RADIUS, 0.0F)
                .setColor(255, 255, 255, a).setUv(u0, v0);
    }

    private static void quad(VertexConsumer vc, Matrix4f matrix,
                             float x0, float y0, float z0, float u0, float v0,
                             float x1, float y1, float z1, float u1, float v1,
                             float x2, float y2, float z2, float u2, float v2,
                             float x3, float y3, float z3, float u3, float v3) {
        vc.addVertex(matrix, x0, y0, z0).setUv(u0, v0);
        vc.addVertex(matrix, x1, y1, z1).setUv(u1, v1);
        vc.addVertex(matrix, x2, y2, z2).setUv(u2, v2);
        vc.addVertex(matrix, x3, y3, z3).setUv(u3, v3);
    }

    @Override
    public boolean shouldRender(TrialGateBlockEntity be, Vec3 cameraPos) {
        return cameraPos.distanceToSqr(be.getBlockPos().getX() + 0.5,
                be.getBlockPos().getY() + 2.0, be.getBlockPos().getZ() + 0.5) < 96.0 * 96.0;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public AABB getRenderBoundingBox(TrialGateBlockEntity be) {
        // 星环会在底座上方与四周略微外溢，扩展包围盒避免视角在星门边缘时被剔除。
        return new AABB(be.getBlockPos().getX() - 2.2, be.getBlockPos().getY() - 0.2,
                be.getBlockPos().getZ() - 2.2, be.getBlockPos().getX() + 3.2,
                be.getBlockPos().getY() + 3.8, be.getBlockPos().getZ() + 3.2);
    }
}
