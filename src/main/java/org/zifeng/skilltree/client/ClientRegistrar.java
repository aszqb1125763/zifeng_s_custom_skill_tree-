package org.zifeng.skilltree.client;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.zifeng.skilltree.init.ModItems;
import org.zifeng.skilltree.client.screen.SkillPointConverterScreen;
import org.zifeng.skilltree.client.screen.StarBeaconScreen;
import org.zifeng.skilltree.client.screen.TrialGateScreen;

/**
 * 客户端 MOD 总线事件手动注册（NeoForge 1.21 推荐方式，避免 @EventBusSubscriber 扫描顺序问题）。
 */
public class ClientRegistrar {

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ClientRegistrar::onRegisterEntityRenderers);
        modEventBus.addListener(ClientRegistrar::onRegisterParticleProviders);
        modEventBus.addListener(ClientRegistrar::onRegisterClientExtensions);
        modEventBus.addListener(ModKeyBindings::registerKeyBindings);
        modEventBus.addListener(SkillPointConverterScreen::registerScreens);
        modEventBus.addListener(StarBeaconScreen::registerScreens);
        modEventBus.addListener(TrialGateScreen::registerScreens);
        // GAME 总线客户端事件手动注册（确保触发）
        NeoForge.EVENT_BUS.register(ModKeyBindingEvents.class);
        // 客户端会话层（2026-09-09：认链接/世界时钟/会话回收广播——死亡重生等场景清模块临时态，修木棍概率失效）
        NeoForge.EVENT_BUS.register(ClientSession.class);
        // 凤凰涅槃冷却 HUD 提示（RenderGuiEvent.Post）
        NeoForge.EVENT_BUS.register(org.zifeng.skilltree.client.ReviveHudRenderer.class);
        // 碧波清眸：水下/岩浆清晰视野（2026-08-27，ViewportEvent.RenderFog）
        NeoForge.EVENT_BUS.register(org.zifeng.skilltree.client.ClientVisionEvents.class);
        // 御风止步：飞行无惯性（2026-08-27，客户端输入驱动）
        NeoForge.EVENT_BUS.register(org.zifeng.skilltree.client.ClientFlightEvents.class);
        // 寻宝大师：64格内战利品容器/考古点发光轮廓（2026-08-27，RenderLevelStageEvent）
        NeoForge.EVENT_BUS.register(org.zifeng.skilltree.client.ClientTreasureEvents.class);
        // 杀戮光环·飞剑（2026-10-21）：剑阵 + 贝塞尔飞剑 + 10 格冲击波
        NeoForge.EVENT_BUS.register(org.zifeng.skilltree.client.renderer.AuraSwordRenderer.class);
        // 试炼 Boss 特效投射物（2026-12-20 第四轮）：服务端单包发射 + 客户端本地曲线插值
        NeoForge.EVENT_BUS.register(org.zifeng.skilltree.client.renderer.BossSkillFxRenderer.class);
        // 方块扫描：已标记方块 id 的同类方块高亮（★ 2026-10-11，主动扫描 + RenderLevelStageEvent）
        NeoForge.EVENT_BUS.register(org.zifeng.skilltree.client.ClientBlockScanEvents.class);
        if (org.zifeng.skilltree.compat.CuriosCompat.isLoaded()) {
            NeoForge.EVENT_BUS.register(
                    org.zifeng.skilltree.client.ClientCurioTooltipEvents.class);
        }
        // 技能点 HUD（2026-09-11）：改用 GUI 层注册（MOD 总线），层级在聊天栏之下、血条类层之上。
        // ⚠️ 必须从 GAME 总线的 register(...) 中移除——该类已无 @SubscribeEvent 方法，
        //    NeoForge 会直接崩："has no @SubscribeEvent methods, but register was called anyway"。
        modEventBus.addListener(org.zifeng.skilltree.client.SkillPointHudRenderer::registerGuiLayers);
        // 真实血量数字（2026-09-11）：同样改用 GUI 层注册，置于最顶层，避免被其他血条模组（layered draw）覆盖
        modEventBus.addListener(org.zifeng.skilltree.client.HealthNumberRenderer::registerGuiLayers);
        // 磁铁屏蔽区：木棍左键选区 + 选区渲染（2026-09-07）
        NeoForge.EVENT_BUS.register(MagnetExclusionInputHandler.class);
        NeoForge.EVENT_BUS.register(MagnetExclusionRenderer.class);
        // 机械共鸣·操作区：框选 + 渲染（2026-09-08，木棍工具模式 2-5）
        NeoForge.EVENT_BUS.register(ZoneSelectionInputHandler.class);
        NeoForge.EVENT_BUS.register(ZoneSkillRenderer.class);
        // 木棍工具层屏幕信息栏（2026-09-08：右上角状态/模式/操作提示）
        NeoForge.EVENT_BUS.register(org.zifeng.skilltree.client.StickToolHudRenderer.class);
        // 容器绑定瞄准提示（2026-09-08：BIND 模式下准星指向可绑容器时黄绿选框）
        NeoForge.EVENT_BUS.register(BindTargetRenderer.class);
        // 断开连接清空客户端缓存（2026-08-25 多人防跨服数据残留：HUD 技能点/凤凰涅槃冷却/技能缓存）
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) -> {
            org.zifeng.skilltree.client.SkillPointHudRenderer.onDisconnect();
            org.zifeng.skilltree.client.ReviveHudRenderer.setCooldown(false, 0);
            org.zifeng.skilltree.client.ModKeyBindingEvents.onDisconnect();
            org.zifeng.skilltree.client.MagnetExclusionClientState.onDisconnect(); // 磁铁屏蔽区缓存重置（防跨服残留）
            org.zifeng.skilltree.client.ZoneExclusionClientState.onDisconnect(); // 机械共鸣选区第一角重置（防跨服残留）
            org.zifeng.skilltree.client.ClientGlobalState.reset(); // 2026-08-28：全局状态缓存重置（防跨服残留）
            org.zifeng.skilltree.client.ClientTrialState.reset();
            org.zifeng.skilltree.client.ClientTrialCoinState.reset();
            org.zifeng.skilltree.client.ClientShopState.reset();
            org.zifeng.skilltree.client.BossSkillFxClientState.clear();
        });
    }

    private static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new AccessoryClientExtensions(),
                ModItems.STARLIGHT_RING.get(), ModItems.ECHO_AMULET.get());
    }

    /** 实体渲染器注册（MOD 总线） */
    private static void onRegisterEntityRenderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(org.zifeng.skilltree.init.ModEntities.AURA_SWORD.get(),
                org.zifeng.skilltree.client.renderer.AuraSwordEntityRenderer::new);
        event.registerEntityRenderer(org.zifeng.skilltree.init.ModEntities.ZIFENG_BOSS.get(),
                org.zifeng.skilltree.client.renderer.ZifengBossRenderer::new);
        event.registerBlockEntityRenderer(org.zifeng.skilltree.init.ModBlockEntities.TRIAL_GATE.get(),
                org.zifeng.skilltree.client.renderer.StargateRenderer::new);
        event.registerBlockEntityRenderer(org.zifeng.skilltree.init.ModBlockEntities.STAR_BEACON.get(),
                org.zifeng.skilltree.client.renderer.StarBeaconRenderer::new);
    }

    private static void onRegisterParticleProviders(
            net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(org.zifeng.skilltree.init.ModParticles.STAR_SPARK.get(),
                org.zifeng.skilltree.client.particle.StarSparkParticle.Provider::new);
    }
}
