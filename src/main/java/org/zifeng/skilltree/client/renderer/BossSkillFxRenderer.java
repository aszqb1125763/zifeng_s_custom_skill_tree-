package org.zifeng.skilltree.client.renderer;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.joml.Matrix4f;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.client.BossSkillFxClientState;
import org.zifeng.skilltree.client.ClientTrialState;
import org.zifeng.skilltree.client.IrisCompat;
import org.zifeng.skilltree.init.ModItems;
import org.zifeng.skilltree.trial.BossProjectileStyle;
import org.zifeng.skilltree.trial.TrialManager;

import java.util.List;

/**
 * 试炼 Boss 特效投射物与瞬移流光渲染器（2026-12-20 第四轮，追加反馈扩展瞬移流光）。
 *
 * <p>服务端每发一个投射物只发一次 {@code BossProjectileLaunchS2CPacket}；本类用
 * 当前游戏刻 + partialTick 在本地连续插值出飞剑/锤子/三叉戟的曲线飞行、
 * 加法发光拖尾、落点预警和冲击环。没有服务端实体，也没有逐帧网络包。
 *
 * <p>只允许在试炼维度且客户端试炼状态有效时绘制；退出试炼、胜利/失败、断线和
 * 离开维度都会清空本地特效状态，不产生残留。
 *
 * <p><b>26.1.2 适配</b>：即时模式渲染（RenderStateShard / BufferUploader /
 * RenderLevelStageEvent）已删除，本类改为在 {@link SubmitCustomGeometryEvent} 中提交：
 * 拖尾/落点预警/冲击环使用本类注册的加法混合 {@code POSITION_COLOR} 管线
 * （等价 1.21.1 的 {@code FX_GLOW}），飞剑/锤子/三叉戟本体使用
 * {@code ItemStackRenderState.submit}（与 {@link AuraSwordRenderer} 同一做法）。
 */
public final class BossSkillFxRenderer {

    // 26.1.2 的 ItemStack 需要物品组件绑定；本类会在 RegisterRenderPipelinesEvent 阶段被类加载，
    // 不能在静态初始化时创建 ItemStack，否则客户端启动早期会以“Components not bound yet”崩溃。
    // 因此延迟到第一次绘图时再创建缓存（SWORD 使用试炼战刃，与 Boss 手持武器/飞剑一致）。
    private static ItemStack swordStack;
    private static ItemStack hammerStack;
    private static ItemStack tridentStack;

    private static ItemStack fxItem(BossProjectileStyle style) {
        return switch (style) {
            case SWORD -> {
                if (swordStack == null) {
                    swordStack = new ItemStack(ModItems.TRIAL_BLADE.get());
                }
                yield swordStack;
            }
            case HAMMER -> {
                if (hammerStack == null) {
                    hammerStack = new ItemStack(Items.MACE);
                }
                yield hammerStack;
            }
            case TRIDENT -> {
                if (tridentStack == null) {
                    tridentStack = new ItemStack(Items.TRIDENT);
                }
                yield tridentStack;
            }
        };
    }

    private static final int RING_SEGMENTS = 48;

    /** 加法混合纯色特效管线（拖尾、落点预警、冲击环共用），等价 1.21.1 的 FX_GLOW。 */
    private static final Identifier GLOW_PIPELINE_ID = Identifier.fromNamespaceAndPath(
            SkillTreeMod.MOD_ID, "pipeline/boss_skill_fx_glow");
    private static RenderPipeline glowPipeline;
    private static RenderType glowType;

    private BossSkillFxRenderer() {
    }

    /** 在 MOD 总线上注册加法混合的 POSITION_COLOR 管线（ClientRegistrar 调用）。 */
    public static void registerPipelines(RegisterRenderPipelinesEvent event) {
        glowPipeline = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
                .withLocation(GLOW_PIPELINE_ID)
                .withColorTargetState(new ColorTargetState(BlendFunction.ADDITIVE))
                .withCull(false)
                .build();
        event.registerPipeline(glowPipeline);
    }

    private static RenderType glowType() {
        if (glowType == null) {
            glowType = RenderType.create("zifeng_boss_skill_fx_glow",
                    RenderSetup.builder(glowPipeline).bufferSize(8192).createRenderSetup());
        }
        return glowType;
    }

    private static boolean isTrialRenderContext(Minecraft mc) {
        return mc.level != null && mc.player != null
                && ClientTrialState.isInTrial()
                && mc.level.dimension().equals(TrialManager.TRIAL_DIMENSION);
    }

    private static double ageTicks(BossSkillFxClientState.Launch launch, float partialTick, long now) {
        return (now - launch.startGameTime()) + partialTick;
    }

    /** 投射物本体、拖尾、落点预警和冲击环：每帧提交一次，不产生任何服务端或网络开销。 */
    @SubscribeEvent
    public static void onSubmit(SubmitCustomGeometryEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            BossSkillFxClientState.clear();
            return;
        }
        if (IrisCompat.isShadowPass()) {
            return; // 光影阴影 pass 不绘制本地特效
        }
        if (!isTrialRenderContext(mc)) {
            BossSkillFxClientState.clear();
            return;
        }
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        List<BossSkillFxClientState.Launch> launches = BossSkillFxClientState.active(partial);
        List<BossSkillFxClientState.Teleport> teleports = BossSkillFxClientState.activeTeleports(partial);
        if (launches.isEmpty() && teleports.isEmpty()) {
            return;
        }
        long now = mc.level.getGameTime();
        PoseStack pose = event.getPoseStack();
        Vec3 camPos = event.getLevelRenderState().cameraRenderState.pos;
        SubmitNodeCollector collector = event.getSubmitNodeCollector();

        pose.pushPose();
        pose.translate(-camPos.x, -camPos.y, -camPos.z);

        // 拖尾 + 落点预警 + 冲击环：同一个加法混合通道批量提交。
        collector.submitCustomGeometry(pose, glowType(),
                (p, vc) -> submitGlowGeometry(vc, p, launches, teleports, partial, now));

        // 飞剑/锤子/三叉戟本体：用物品模型沿曲线飞行。
        for (BossSkillFxClientState.Launch launch : launches) {
            double age = ageTicks(launch, partial, now);
            float p = (float) (age / Math.max(1, launch.durationTicks()));
            if (p < 0.0F || p > 1.0F) {
                continue;
            }
            BossProjectileStyle style = launch.style();
            float e = ease(style, p);
            Vec3 ctrl = controlPoint(launch);
            Vec3 pos = bezier(launch.start(), ctrl, launch.target(), e);
            Vec3 tangent = bezierTangent(launch.start(), ctrl, launch.target(), e);
            if (tangent.lengthSqr() < 1.0E-6) {
                tangent = launch.target().subtract(launch.start());
            }
            drawItemAlong(mc, pose, collector, pos, tangent, style, particleScale(style, p));
        }

        pose.popPose();
    }

    private static void submitGlowGeometry(VertexConsumer vc, PoseStack.Pose pose,
                                           List<BossSkillFxClientState.Launch> launches,
                                           List<BossSkillFxClientState.Teleport> teleports,
                                           float partial, long now) {
        for (BossSkillFxClientState.Teleport teleport : teleports) {
            double age = (now - teleport.startGameTime()) + partial;
            drawTeleportTrail(vc, pose, teleport, (float) age);
        }
        for (BossSkillFxClientState.Launch launch : launches) {
            double age = ageTicks(launch, partial, now);
            float p = (float) (age / Math.max(1, launch.durationTicks()));
            BossProjectileStyle style = launch.style();
            double groundY = launch.target().y - 0.85;
            float radius = launch.radius();
            if (p >= 0.0F && p <= 1.0F) {
                float e = ease(style, p);
                if (e > 0.015F) {
                    drawTrail(vc, pose, launch, controlPoint(launch), e, style);
                }
            }
            if (p >= 0.0F && p < 1.0F) {
                drawTelegraph(vc, pose, launch, style, p, groundY, radius, age);
            } else if (p >= 1.0F) {
                float impact = (float) ((age - launch.durationTicks()) / Math.max(1, style.impactTicks()));
                if (impact >= 0.0F && impact <= 1.0F) {
                    drawImpact(vc, pose, launch, style, impact, groundY, radius);
                }
            }
        }
    }

    /**
     * 瞬移流光：主流光束 + 十字向辉光 + 起点/终点光环。只使用 POSITION_COLOR 加法四边形，
     * 不新增贴图或实体，随事件包年龄淡出。
     */
    private static void drawTeleportTrail(VertexConsumer vc, PoseStack.Pose pose,
                                          BossSkillFxClientState.Teleport teleport, float age) {
        float duration = Math.max(1, teleport.durationTicks());
        float p = Math.max(0.0F, Math.min(1.0F, age / duration));
        float fade = 1.0F - p;
        if (fade <= 0.015F) {
            return;
        }
        Vec3 from = teleport.from();
        Vec3 to = teleport.to();
        Vec3 delta = to.subtract(from);
        if (delta.lengthSqr() < 1.0E-4) {
            return;
        }
        Vec3 dir = delta.normalize();
        Vec3 side = horizontalPerp(dir);
        Vec3 up = dir.cross(side).normalize();
        int ordinal = Math.max(0, Math.min(3, teleport.stateOrdinal()));
        int[] color = teleportColor(ordinal);
        float scale = 1.0F + 0.18F * ordinal;
        float outerWidth = (0.20F + 0.06F * ordinal) * (0.55F + 0.45F * fade);
        float coreWidth = (0.055F + 0.014F * ordinal) * (0.45F + 0.55F * fade);
        int outerAlpha = (int) (155.0F * fade);
        int coreAlpha = (int) (235.0F * fade);
        // 主光束横截面：水平与垂直两组，保证从各个角度都能看到流光。
        drawTeleportRibbon(vc, pose, from, to, side, outerWidth, color[0], color[1], color[2], outerAlpha);
        drawTeleportRibbon(vc, pose, from, to, up, outerWidth, color[0], color[1], color[2], outerAlpha);
        drawTeleportRibbon(vc, pose, from, to, side, coreWidth, 245, 250, 255, coreAlpha);
        // 起点和终点的扩散光环，突出“刷地消失/出现”。
        float ringOuter = (0.28F + 0.85F * p) * scale;
        float ringInner = Math.max(0.06F, ringOuter - 0.20F);
        int ringAlpha = (int) (185.0F * fade);
        drawRing(pose, vc, from.x, from.y, from.z, ringInner * 0.70F, ringOuter * 0.70F,
                color[0], color[1], color[2], ringAlpha);
        drawRing(pose, vc, to.x, to.y, to.z, ringInner, ringOuter,
                color[0], color[1], color[2], ringAlpha);
        drawRing(pose, vc, to.x, to.y + 0.02, to.z, Math.max(0.04F, ringInner * 0.40F),
                Math.max(0.10F, ringOuter * 0.55F), 255, 255, 255, (int) (95.0F * fade));
    }

    private static void drawTeleportRibbon(VertexConsumer vc, PoseStack.Pose pose, Vec3 from, Vec3 to,
                                           Vec3 perp, float halfWidth, int r, int g, int b, int alpha) {
        if (alpha <= 0 || halfWidth <= 0.0F) {
            return;
        }
        int steps = 24;
        Vec3 prevA = null;
        Vec3 prevB = null;
        int prevAlpha = 0;
        for (int k = 0; k <= steps; k++) {
            float t = k / (float) steps;
            Vec3 p = from.lerp(to, t);
            float taper = (float) Math.sin(Math.PI * t);
            float width = halfWidth * (0.18F + 0.82F * taper);
            Vec3 a = p.add(perp.scale(width));
            Vec3 c = p.subtract(perp.scale(width));
            int a0 = (int) (alpha * (0.35F + 0.65F * taper));
            if (prevA != null) {
                vc.addVertex(pose, (float) prevA.x, (float) prevA.y, (float) prevA.z)
                        .setColor(r, g, b, prevAlpha);
                vc.addVertex(pose, (float) prevB.x, (float) prevB.y, (float) prevB.z)
                        .setColor(r, g, b, prevAlpha);
                vc.addVertex(pose, (float) c.x, (float) c.y, (float) c.z)
                        .setColor(r, g, b, a0);
                vc.addVertex(pose, (float) a.x, (float) a.y, (float) a.z)
                        .setColor(r, g, b, a0);
            }
            prevA = a;
            prevB = c;
            prevAlpha = a0;
        }
    }

    private static int[] teleportColor(int stateOrdinal) {
        return switch (stateOrdinal) {
            case 1 -> new int[]{255, 160, 110};
            case 2 -> new int[]{130, 195, 255};
            case 3 -> new int[]{225, 145, 255};
            default -> new int[]{190, 230, 255};
        };
    }

    private static void drawTelegraph(VertexConsumer vc, PoseStack.Pose pose,
                                      BossSkillFxClientState.Launch launch,
                                      BossProjectileStyle style, float p, double groundY, float radius, double age) {
        double x = launch.target().x;
        double z = launch.target().z;
        float pulse = 0.65F + 0.35F * (float) Math.sin(age * 0.65);
        if (style == BossProjectileStyle.HAMMER) {
            int alpha = (int) (65 + 80 * pulse);
            drawRing(pose, vc, x, groundY, z, Math.max(0.1F, radius - 0.12F), radius + 0.10F,
                    255, 185, 80, alpha);
            drawRing(pose, vc, x, groundY + 0.01, z, 0.18F, 0.34F, 255, 235, 200, alpha);
        } else {
            // 细小落点圈：既提高可读性，也让多把飞剑/三叉戟的落点形成阵列。
            int alpha = (int) (22 + 45 * p);
            drawRing(pose, vc, x, groundY, z, radius * 0.60F, radius * 0.68F,
                    style == BossProjectileStyle.SWORD ? 120 : 110,
                    style == BossProjectileStyle.SWORD ? 220 : 245,
                    style == BossProjectileStyle.SWORD ? 255 : 200,
                    alpha);
        }
    }

    private static void drawImpact(VertexConsumer vc, PoseStack.Pose pose,
                                   BossSkillFxClientState.Launch launch,
                                   BossProjectileStyle style, float wave, double groundY, float radius) {
        double x = launch.target().x;
        double z = launch.target().z;
        float fade = 1.0F - wave;
        if (fade <= 0.01F) {
            return;
        }
        if (style == BossProjectileStyle.HAMMER) {
            float outer = radius * (0.55F + 0.75F * wave);
            drawRing(pose, vc, x, groundY, z, Math.max(0.2F, outer - 0.28F - 0.35F * wave), outer,
                    255, 170, 70, (int) (210 * fade));
            drawRing(pose, vc, x, groundY, z, Math.max(0.1F, outer * 0.55F), outer * 0.78F,
                    255, 235, 190, (int) (200 * fade));
            // 向上抬一小段的副环，给重锤砸地增加高度感。
            drawRing(pose, vc, x, groundY + 0.55, z, Math.max(0.2F, outer * 0.45F), outer * 0.62F,
                    255, 200, 120, (int) (110 * fade));
        } else {
            int r = style == BossProjectileStyle.SWORD ? 135 : 110;
            int g = style == BossProjectileStyle.SWORD ? 225 : 245;
            int b = style == BossProjectileStyle.SWORD ? 255 : 195;
            float outer = radius * (0.35F + 0.85F * wave);
            drawRing(pose, vc, x, groundY, z, Math.max(0.08F, outer - 0.18F), outer,
                    r, g, b, (int) (185 * fade));
            drawRing(pose, vc, x, groundY, z, Math.max(0.05F, outer * 0.38F), outer * 0.60F,
                    245, 250, 255, (int) (150 * fade));
        }
    }

    private static void drawTrail(VertexConsumer vc, PoseStack.Pose pose,
                                  BossSkillFxClientState.Launch launch,
                                  Vec3 ctrl, float upTo, BossProjectileStyle style) {
        if (upTo <= 0.02F) {
            return;
        }
        int steps = style == BossProjectileStyle.HAMMER ? 18 : 14;
        Vec3 s0 = launch.start();
        Vec3 s1 = launch.target();
        float baseWidth = switch (style) {
            case SWORD -> 0.075F;
            case HAMMER -> 0.16F;
            case TRIDENT -> 0.055F;
        };
        int[] color = styleColor(style);
        Vec3 prevA = null;
        Vec3 prevC = null;
        int prevR = 0, prevG = 0, prevBlue = 0, prevAlpha = 0;
        for (int k = 0; k <= steps; k++) {
            float kt = k / (float) steps;
            float t = upTo * kt;
            Vec3 p = bezier(s0, ctrl, s1, t);
            Vec3 d = bezierTangent(s0, ctrl, s1, t);
            Vec3 perp = horizontalPerp(d);
            // 尾巴细、靠近弹头粗，带一点呼吸式明暗流动。
            float width = baseWidth * (0.18F + 0.82F * kt)
                    * (0.85F + 0.15F * (float) Math.sin(t * 23.0F - launch.startGameTime() * 0.3));
            Vec3 a = p.subtract(perp.scale(width));
            Vec3 b = p.add(perp.scale(width));
            int alpha = Math.min(255, (int) (210 * kt));
            int r = color[0];
            int g = color[1];
            int blue = color[2];
            if (prevA != null) {
                vc.addVertex(pose, (float) prevA.x, (float) prevA.y, (float) prevA.z).setColor(prevR, prevG, prevBlue, prevAlpha);
                vc.addVertex(pose, (float) prevC.x, (float) prevC.y, (float) prevC.z).setColor(prevR, prevG, prevBlue, prevAlpha);
                vc.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(r, g, blue, alpha);
                vc.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(r, g, blue, alpha);
            }
            prevA = a;
            prevC = b;
            prevR = r;
            prevG = g;
            prevBlue = blue;
            prevAlpha = alpha;
        }
    }

    /** 沿曲线摆放物品模型（26.1.2：ItemStackRenderState.submit，取代 1.21.1 的 renderStatic）。 */
    private static void drawItemAlong(Minecraft mc, PoseStack pose, SubmitNodeCollector collector,
                                      Vec3 position, Vec3 direction, BossProjectileStyle style, float scale) {
        Vec3 d = direction.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : direction.normalize();
        Vec3 normal = new Vec3(0.0, 1.0, 0.0).subtract(d.scale(d.y));
        if (normal.lengthSqr() < 1.0E-6) {
            normal = new Vec3(0.0, 0.0, 1.0).subtract(d.scale(d.z));
        }
        normal = normal.normalize();
        Vec3 side = d.cross(normal).normalize();
        ItemStack stack = fxItem(style);
        ItemStackRenderState state = new ItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.FIXED,
                mc.level, mc.player, 0);
        if (state.isEmpty()) {
            return;
        }
        Matrix4f basis = new Matrix4f(
                (float) side.x, (float) side.y, (float) side.z, 0.0F,
                (float) d.x, (float) d.y, (float) d.z, 0.0F,
                (float) normal.x, (float) normal.y, (float) normal.z, 0.0F,
                0.0F, 0.0F, 0.0F, 1.0F);
        float modelOffset = switch (style) {
            case SWORD -> -45.0F;
            case TRIDENT -> -45.0F;
            case HAMMER -> 0.0F;
        };
        if (modelOffset != 0.0F) {
            basis.mul(new Matrix4f().rotationZ((float) Math.toRadians(modelOffset)));
        }
        pose.pushPose();
        pose.translate(position.x, position.y, position.z);
        pose.last().pose().mul(basis);
        pose.scale(scale, scale, scale);
        state.submit(pose, collector, 0xF000F0, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }

    private static float particleScale(BossProjectileStyle style, float p) {
        return style.visualScale() * (0.86F + 0.34F * p);
    }

    private static int[] styleColor(BossProjectileStyle style) {
        return switch (style) {
            case SWORD -> new int[]{115, 225, 255};
            case HAMMER -> new int[]{255, 190, 80};
            case TRIDENT -> new int[]{115, 245, 200};
        };
    }

    private static Vec3 horizontalPerp(Vec3 dir) {
        Vec3 perp = new Vec3(-dir.z, 0.0, dir.x);
        if (perp.lengthSqr() < 1.0E-6) {
            perp = new Vec3(1.0, 0.0, 0.0);
        }
        return perp.normalize();
    }

    private static float ease(BossProjectileStyle style, float p) {
        double curve = switch (style) {
            case SWORD -> 1.38;
            case HAMMER -> 1.58;
            case TRIDENT -> 1.16;
        };
        return (float) Math.pow(Math.max(0.0F, Math.min(1.0F, p)), curve);
    }

    private static Vec3 controlPoint(BossSkillFxClientState.Launch launch) {
        Vec3 s0 = launch.start();
        Vec3 s1 = launch.target();
        Vec3 d = s1.subtract(s0);
        double len = Math.max(0.8, d.length());
        Vec3 dir = d.normalize();
        Vec3 perp = horizontalPerp(dir);
        double arc;
        double lift;
        switch (launch.style()) {
            case SWORD -> {
                arc = Math.min(1.45, len * 0.22);
                lift = 0.45;
            }
            case HAMMER -> {
                arc = 0.18;
                lift = Math.min(4.6, 1.4 + len * 0.27);
            }
            case TRIDENT -> {
                arc = Math.min(0.65, len * 0.10);
                lift = 0.12;
            }
            default -> {
                arc = 0.0;
                lift = 0.0;
            }
        }
        return s0.add(s1).scale(0.5).add(perp.scale(arc)).add(0.0, lift, 0.0);
    }

    private static Vec3 bezier(Vec3 s0, Vec3 c, Vec3 s1, float t) {
        float u = 1.0F - t;
        return s0.scale(u * u).add(c.scale(2.0F * u * t)).add(s1.scale(t * t));
    }

    private static Vec3 bezierTangent(Vec3 s0, Vec3 c, Vec3 s1, float t) {
        return c.subtract(s0).scale(2.0F * (1.0F - t))
                .add(s1.subtract(c).scale(2.0F * t));
    }

    /** 平放圆环（加法混合、无剔除；正反绕序各提交一次，避免不同管线的剔除差异）。 */
    private static void drawRing(PoseStack.Pose pose, VertexConsumer vc,
                                 double cx, double cy, double cz,
                                 float inner, float outer, int r, int g, int b, int alpha) {
        if (alpha <= 0 || outer <= inner) {
            return;
        }
        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a0 = i * (Math.PI * 2.0 / RING_SEGMENTS);
            double a1 = (i + 1) * (Math.PI * 2.0 / RING_SEGMENTS);
            float cos0 = (float) Math.cos(a0);
            float sin0 = (float) Math.sin(a0);
            float cos1 = (float) Math.cos(a1);
            float sin1 = (float) Math.sin(a1);
            vc.addVertex(pose, (float) (cx + cos0 * inner), (float) cy, (float) (cz + sin0 * inner))
                    .setColor(r, g, b, alpha);
            vc.addVertex(pose, (float) (cx + cos0 * outer), (float) cy, (float) (cz + sin0 * outer))
                    .setColor(r, g, b, Math.max(0, alpha - 28));
            vc.addVertex(pose, (float) (cx + cos1 * outer), (float) cy, (float) (cz + sin1 * outer))
                    .setColor(r, g, b, Math.max(0, alpha - 28));
            vc.addVertex(pose, (float) (cx + cos1 * inner), (float) cy, (float) (cz + sin1 * inner))
                    .setColor(r, g, b, alpha);
        }
    }
}
