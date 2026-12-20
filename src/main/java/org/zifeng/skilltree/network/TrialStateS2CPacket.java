package org.zifeng.skilltree.network;

import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.client.ClientTrialState;

/** 服务端同步“是否处于试炼中”，客户端据此禁止打开技能树。 */
public record TrialStateS2CPacket(boolean inTrial) implements CustomPacketPayload {
    public static final Type<TrialStateS2CPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "trial_state"));
    public static final StreamCodec<FriendlyByteBuf, TrialStateS2CPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, TrialStateS2CPacket::inTrial,
            TrialStateS2CPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player, boolean inTrial) {
        if (player != null) {
            ModNetwork.sendToPlayer(player, new TrialStateS2CPacket(inTrial));
        }
    }

    public static void handle(TrialStateS2CPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.flow().isClientbound()) {
                ClientTrialState.setInTrial(packet.inTrial());
                if (!packet.inTrial()) {
                    org.zifeng.skilltree.client.BossSkillFxClientState.clear();
                }
                if (packet.inTrial()) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.screen instanceof org.zifeng.skilltree.client.screen.SkillTreeScreen) {
                        mc.setScreen(null);
                    }
                }
            }
        });
    }
}
