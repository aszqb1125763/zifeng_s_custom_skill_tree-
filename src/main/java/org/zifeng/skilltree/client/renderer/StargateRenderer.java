package org.zifeng.skilltree.client.renderer;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.block.TrialGateBlock;
import org.zifeng.skilltree.blockentity.TrialGateBlockEntity;

import java.util.function.Supplier;

/**
 * 试炼星门渲染器（目标 5 视觉升级，2026-12-20；26.1.2 渲染模型适配）。
 *
 * <p>26.1.2 删除了即时模式渲染（RenderStateShard / BufferUploader / RenderSystem.enable*）。
 * 旧版三个 {@code RenderType.create(...)} 改为：经 {@link RegisterRenderPipelinesEvent} 注册的
 * POSITION_TEX 管线 + {@link RenderSetup} 指定贴图，几何通过 {@link SubmitNodeCollector} 提交。
 * 完全在客户端方块实体渲染阶段绘制：固定 128 段银白金属星环 + 4×4 图集动画光幕 + 加法光晕。
 *
 * <p>2026-12-20 第四轮：星环由 32 段提高到 128 段并提高光幕/光晕贴图分辨率、启用线性过滤和
 * mipmap，显著减轻圆环和光幕边缘锯齿；光幕旋转和 16 帧切换改用 partialTick 连续插值，
 * 相邻帧用 vertex alpha 交叉淡化，避免每 3 tick 跳帧造成的卡顿感。几何/贴图仍是固定的
 * 资源，不存在逐帧重建贴图、创建实体或向服务端发包。
 */
public class StargateRenderer implements BlockEntityRenderer<TrialGateBlockEntity, StargateRenderer.State> {
    private static final Identifier RING_TEXTURE = Identifier.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "textures/entity/stargate_ring.png");
    private static final Identifier PORTAL_TEXTURE = Identifier.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "textures/entity/stargate_portal.png");
    private static final Identifier GLOW_TEXTURE = Identifier.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "textures/entity/stargate_glow.png");

    private static final Identifier RING_PIPELINE_ID = Identifier.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "pipeline/stargate_ring");
    private static final Identifier PORTAL_PIPELINE_ID = Identifier.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "pipeline/stargate_portal");
    private static final Identifier GLOW_PIPELINE_ID = Identifier.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "pipeline/stargate_glow");

    private static RenderPipeline ringPipeline;
    private static RenderPipeline portalPipeline;
    private static RenderPipeline glowPipeline;
    private static RenderType ringType;
    private static RenderType portalType;
    private static RenderType glowType;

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

    /**
     * 26.1.2 贴图过滤在 RenderSetup 的 sampler 上声明：星环近邻采样，光幕/光晕线性采样。
     * 与 1.21.1 一样请求 mipmap；独立贴图（非图集）的 mip 级别由 26.1.2 的贴图加载路径决定。
     */
    private static final Supplier<GpuSampler> RING_SAMPLER = () -> RenderSystem.getSamplerCache()
            .getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                    FilterMode.NEAREST, FilterMode.NEAREST, true);
    private static final Supplier<GpuSampler> LINEAR_SAMPLER = () -> RenderSystem.getSamplerCache()
            .getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                    FilterMode.LINEAR, FilterMode.LINEAR, true);

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double angle = Math.PI * 2.0 * i / SEGMENTS;
            COS[i] = (float) Math.cos(angle);
            SIN[i] = (float) Math.sin(angle);
        }
    }

    /** 渲染状态：面朝向、游戏时间与光幕可见性在 extract 阶段算好，submit 阶段只画。 */
    public static class State extends BlockEntityRenderState {
        public boolean valid;
        public Direction facing = Direction.NORTH;
        /** 已叠加 partialTick 的连续时间（单位 tick），用于平滑旋转与交叉淡化。 */
        public double time;
        public boolean showCurtain;
        /** 相机在星门平面法线方向上的有符号位置，用来决定光晕放在光幕哪一侧。 */
        public double cameraSide;
    }

    public StargateRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** 在 MOD 总线上注册三条 POSITION_TEX 管线（ClientsRegistrar 调用）。 */
    public static void registerPipelines(RegisterRenderPipelinesEvent event) {
        ringPipeline = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                .withLocation(RING_PIPELINE_ID)
                .withVertexShader("core/position_tex")
                .withFragmentShader("core/position_tex")
                .withSampler("Sampler0")
                .withCull(false)
                .withColorTargetState(ColorTargetState.DEFAULT)
                .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true))
                .withVertexFormat(DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS)
                .build();
        event.registerPipeline(ringPipeline);
        portalPipeline = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                .withLocation(PORTAL_PIPELINE_ID)
                .withVertexShader("core/position_tex_color")
                .withFragmentShader("core/position_tex_color")
                .withSampler("Sampler0")
                .withCull(false)
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false))
                .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
                .build();
        event.registerPipeline(portalPipeline);
        glowPipeline = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET)
                .withLocation(GLOW_PIPELINE_ID)
                .withVertexShader("core/position_tex")
                .withFragmentShader("core/position_tex")
                .withSampler("Sampler0")
                .withCull(false)
                // 光晕改用普通半透明混合。ADDITIVE 的贴图 alpha 不参与颜色衰减，亮天空上会发白。
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false))
                .withVertexFormat(DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS)
                .build();
        event.registerPipeline(glowPipeline);
    }

    private static RenderType ringType() {
        if (ringType == null) {
            ringType = RenderType.create("zifeng_stargate_ring",
                    RenderSetup.builder(ringPipeline)
                            .withTexture("Sampler0", RING_TEXTURE, RING_SAMPLER).createRenderSetup());
        }
        return ringType;
    }

    private static RenderType portalType() {
        if (portalType == null) {
            portalType = RenderType.create("zifeng_stargate_portal",
                    RenderSetup.builder(portalPipeline)
                            .withTexture("Sampler0", PORTAL_TEXTURE, LINEAR_SAMPLER)
                            .sortOnUpload().createRenderSetup());
        }
        return portalType;
    }

    private static RenderType glowType() {
        if (glowType == null) {
            glowType = RenderType.create("zifeng_stargate_glow",
                    RenderSetup.builder(glowPipeline)
                            .withTexture("Sampler0", GLOW_TEXTURE, LINEAR_SAMPLER)
                            .sortOnUpload().createRenderSetup());
        }
        return glowType;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TrialGateBlockEntity be, State state, float partialTick,
                                   Vec3 cameraPosition, ModelFeatureRenderer.CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTick, cameraPosition, breakProgress);
        BlockState blockState = be.getBlockState();
        if (!(blockState.getBlock() instanceof TrialGateBlock) || !blockState.getValue(TrialGateBlock.CENTER)) {
            state.valid = false;
            state.showCurtain = false;
            return;
        }
        state.valid = true;
        state.facing = blockState.getValue(TrialGateBlock.FACING);
        state.time = (be.getLevel() != null ? be.getLevel().getGameTime() : 0L) + partialTick;
        // 星门动画常驻显示：不再按玩家与门板的距离隐藏光幕/光晕。
        double planeCenterX = state.blockPos.getX() + 0.5 + state.facing.getStepX() * CENTER_FORWARD;
        double planeCenterZ = state.blockPos.getZ() + 0.5 + state.facing.getStepZ() * CENTER_FORWARD;
        state.cameraSide = (cameraPosition.x - planeCenterX) * state.facing.getStepX()
                + (cameraPosition.z - planeCenterZ) * state.facing.getStepZ();
        state.showCurtain = true;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector,
                       CameraRenderState camera) {
        if (!state.valid) {
            return;
        }
        Direction facing = state.facing;
        double time = state.time;

        poseStack.pushPose();
        poseStack.translate(0.5 + facing.getStepX() * CENTER_FORWARD, CENTER_Y,
                0.5 + facing.getStepZ() * CENTER_FORWARD);
        if (facing.getAxis() == Direction.Axis.X) {
            poseStack.mulPose(Axis.YP.rotationDegrees(90.0F));
        }

        // 光晕先画在光幕后面：它只负责星环外侧的柔光，不能再盖在光幕上把漩涡冲成白色。
        if (state.showCurtain) {
            final float glowRadius = 1.75F;
            // 根据观察侧选择光晕平面深度，保证从星门正反两面看时它都在光幕后面。
            final float glowZ = state.cameraSide >= 0.0 ? -0.04F : 0.04F;
            submitNodeCollector.submitCustomGeometry(poseStack, glowType(), (pose, vc) -> {
                vc.addVertex(pose, -glowRadius, -glowRadius, glowZ).setUv(0.0F, 1.0F);
                vc.addVertex(pose, glowRadius, -glowRadius, glowZ).setUv(1.0F, 1.0F);
                vc.addVertex(pose, glowRadius, glowRadius, glowZ).setUv(1.0F, 0.0F);
                vc.addVertex(pose, -glowRadius, glowRadius, glowZ).setUv(0.0F, 0.0F);
            });
        }

        // 半透明星水光幕：4×4 帧图集，用 partialTick 连续旋转并交叉淡化相邻帧。
        if (state.showCurtain) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees((float) ((time % 360.0) * 0.25)));
            double framePosition = time / PORTAL_FRAME_TICKS;
            int frameBase = (int) Math.floor(framePosition);
            float frameBlend = (float) (framePosition - frameBase);
            final int frameA = Math.floorMod(frameBase, PORTAL_FRAMES);
            final int frameB = (frameA + 1) % PORTAL_FRAMES;
            final float blend = frameBlend;
            submitNodeCollector.submitCustomGeometry(poseStack, portalType(), (pose, vc) -> {
                drawPortalFrame(vc, pose, frameA, 1.0F - blend);
                if (blend > 0.001F) {
                    drawPortalFrame(vc, pose, frameB, blend);
                }
            });
            poseStack.popPose();
        }

        submitNodeCollector.submitCustomGeometry(poseStack, ringType(), StargateRenderer::drawRing);

        poseStack.popPose();
    }

    private static void drawRing(PoseStack.Pose pose, VertexConsumer vc) {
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
                quad(vc, pose,
                        inner0x, inner0y, z, u0, 0.0F,
                        outer0x, outer0y, z, u0, 1.0F,
                        outer1x, outer1y, z, u1, 1.0F,
                        inner1x, inner1y, z, u1, 0.0F);
            }

            // 外缘和内缘，连接正反两面，形成厚度
            quad(vc, pose,
                    outer0x, outer0y, RING_HALF_DEPTH, u0, 0.25F,
                    outer0x, outer0y, -RING_HALF_DEPTH, u0, 0.75F,
                    outer1x, outer1y, -RING_HALF_DEPTH, u1, 0.75F,
                    outer1x, outer1y, RING_HALF_DEPTH, u1, 0.25F);
            quad(vc, pose,
                    inner0x, inner0y, -RING_HALF_DEPTH, u0, 0.25F,
                    inner0x, inner0y, RING_HALF_DEPTH, u0, 0.75F,
                    inner1x, inner1y, RING_HALF_DEPTH, u1, 0.75F,
                    inner1x, inner1y, -RING_HALF_DEPTH, u1, 0.25F);
        }
    }

    /** 绘制一帧光幕；alpha 只用于相邻帧交叉淡化，不改变整体亮度中心。 */
    private static void drawPortalFrame(VertexConsumer vc, PoseStack.Pose pose, int frame, float alpha) {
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
        vc.addVertex(pose, -PORTAL_RADIUS, -PORTAL_RADIUS, 0.0F)
                .setColor(255, 255, 255, a).setUv(u0, v1);
        vc.addVertex(pose, PORTAL_RADIUS, -PORTAL_RADIUS, 0.0F)
                .setColor(255, 255, 255, a).setUv(u1, v1);
        vc.addVertex(pose, PORTAL_RADIUS, PORTAL_RADIUS, 0.0F)
                .setColor(255, 255, 255, a).setUv(u1, v0);
        vc.addVertex(pose, -PORTAL_RADIUS, PORTAL_RADIUS, 0.0F)
                .setColor(255, 255, 255, a).setUv(u0, v0);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose,
                             float x0, float y0, float z0, float u0, float v0,
                             float x1, float y1, float z1, float u1, float v1,
                             float x2, float y2, float z2, float u2, float v2,
                             float x3, float y3, float z3, float u3, float v3) {
        vc.addVertex(pose, x0, y0, z0).setUv(u0, v0);
        vc.addVertex(pose, x1, y1, z1).setUv(u1, v1);
        vc.addVertex(pose, x2, y2, z2).setUv(u2, v2);
        vc.addVertex(pose, x3, y3, z3).setUv(u3, v3);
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
