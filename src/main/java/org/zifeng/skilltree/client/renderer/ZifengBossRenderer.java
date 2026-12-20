package org.zifeng.skilltree.client.renderer;

import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.entity.ZifengBossEntity;

/**
 * 子枫 Boss 渲染器（目标 6）：原版玩家模型（classic/宽臂）+ 64×64 皮肤纹理。
 * 1×–4× 体型由 Attributes.SCALE 驱动，LivingEntityRenderer 会自动缩放模型、碰撞箱显示与影子。
 * <p>26.1.2：渲染器改为「状态提炼 + submit」模型；{@link PlayerModel} 绑定 {@link AvatarRenderState}，
 * 因此用其子类状态携带 Boss 情绪档位（决定纹理）。
 * <p>第七轮追加：挂载 {@link ItemInHandLayer} 显示主手试炼战刃。26.1.2 的手持层要求
 * 渲染状态提供 {@code rightHandItemState/leftHandItemState}，这些手工物品状态由
 * {@link HumanoidMobRenderer#extractHumanoidRenderState} 提取；由于 Boss 的 State 是
 * AvatarRenderState 的子类，而官方 {@code ItemInHandLayer} 的泛型要求模型精确匹配
 * {@code EntityModel<S>}，这里沿用原版 {@code PlayerModel<AvatarRenderState>} 并以受控的
 * 未检查转换挂层（运行时 State 仍是 AvatarRenderState，行为与原版玩家一致）。
 */
public class ZifengBossRenderer extends LivingEntityRenderer<ZifengBossEntity, ZifengBossRenderer.State, PlayerModel> {
    private static final Identifier[] TEXTURES = {
            texture("zifeng_boss_calm.png"),
            texture("zifeng_boss_angry.png"),
            texture("zifeng_boss_sorrow.png"),
            texture("zifeng_boss_madness.png")
    };

    /** 渲染状态：AvatarRenderState + Boss 档位序号。 */
    public static class State extends AvatarRenderState {
        public int bossState;
    }

    private static Identifier texture(String file) {
        return Identifier.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "textures/entity/" + file);
    }

    public ZifengBossRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        // 手持武器只做外观与挥剑动画：物品由服务端 EquipmentSlot.MAINHAND 同步。
        this.addWeaponLayer();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void addWeaponLayer() {
        this.addLayer(new ItemInHandLayer(this));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(ZifengBossEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        // 提取左右手物品渲染状态/挥砍动画时间；否则 ItemInHandLayer 没有可绘制的手持物。
        HumanoidMobRenderer.extractHumanoidRenderState(entity, state, partialTicks, this.itemModelResolver);
        state.bossState = entity.getState().ordinal();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return TEXTURES[Math.max(0, Math.min(TEXTURES.length - 1, state.bossState))];
    }
}
