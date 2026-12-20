package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.trial.TrialDifficulty;
import org.zifeng.skilltree.trial.TrialManager;

/** 试炼之门界面选择难度并开始倒计时（客户端 → 服务端）。 */
public record TrialGateStartC2SPacket(int difficulty) implements CustomPacketPayload {
    public static final Type<TrialGateStartC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "trial_gate_start"));
    public static final StreamCodec<FriendlyByteBuf, TrialGateStartC2SPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TrialGateStartC2SPacket::difficulty,
            TrialGateStartC2SPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TrialGateStartC2SPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.flow().isServerbound() && ctx.player() instanceof ServerPlayer player) {
                TrialManager.requestStart(player, TrialDifficulty.byIndex(packet.difficulty()));
            }
        });
    }
}
