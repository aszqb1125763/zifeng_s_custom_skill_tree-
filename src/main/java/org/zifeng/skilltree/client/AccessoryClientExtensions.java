package org.zifeng.skilltree.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.zifeng.skilltree.item.TrialAccessoryItem;

/**
 * 戒指/护符的客户端手持微动效（目标 7 用户补充）。
 * 纯本地渲染变换：小幅漂浮 + 缓慢摆动，不发送任何网络包，也不改变碰撞/属性。
 */
public final class AccessoryClientExtensions implements IClientItemExtensions {
    @Override
    public boolean applyForgeHandTransform(PoseStack poseStack, LocalPlayer player, HumanoidArm arm,
                                           ItemStack itemInHand, float partialTick, float equipProcess,
                                           float swingProcess) {
        if (!(itemInHand.getItem() instanceof TrialAccessoryItem)) {
            return false;
        }
        float time = player.tickCount + partialTick;
        float bob = Mth.sin(time * 0.13F) * 0.035F;
        float yaw = Mth.sin(time * 0.07F) * 5.0F;
        float roll = Mth.sin(time * 0.11F + 1.0F) * 2.2F;
        poseStack.translate(0.0F, bob, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
        poseStack.mulPose(Axis.ZP.rotationDegrees(roll));
        return false;
    }
}
