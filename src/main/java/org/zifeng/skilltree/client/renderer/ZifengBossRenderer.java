package org.zifeng.skilltree.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.entity.ZifengBossEntity;

/**
 * 子枫 Boss 渲染器（目标 6）：原版玩家模型（classic/宽臂）+ 64×64 皮肤纹理。
 * 1×–4× 体型由 Attributes.SCALE 驱动，LivingEntityRenderer 会自动缩放模型、碰撞箱显示与影子。
 */
public class ZifengBossRenderer extends LivingEntityRenderer<ZifengBossEntity, PlayerModel<ZifengBossEntity>> {
    private static final ResourceLocation[] TEXTURES = {
            texture("zifeng_boss_calm.png"),
            texture("zifeng_boss_angry.png"),
            texture("zifeng_boss_sorrow.png"),
            texture("zifeng_boss_madness.png")
    };

    private static ResourceLocation texture(String file) {
        return new ResourceLocation(SkillTreeMod.MOD_ID, "textures/entity/" + file);
    }

    public ZifengBossRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        // 近身阶段手持的战刃与挥剑动画（物品由服务端 EquipmentSlot.MAINHAND 同步）。
        this.addLayer(new ItemInHandLayer<>(this, context.getItemInHandRenderer()));
    }

    @Override
    protected void scale(ZifengBossEntity entity, PoseStack poseStack, float partialTick) {
        // 1.20.1 没有 Attributes.SCALE 自动缩放，在渲染器中按四档状态缩放模型。
        float scale = entity.getState().scale();
        poseStack.scale(scale, scale, scale);
    }

    @Override
    public ResourceLocation getTextureLocation(ZifengBossEntity entity) {
        return TEXTURES[entity.getState().ordinal()];
    }
}
