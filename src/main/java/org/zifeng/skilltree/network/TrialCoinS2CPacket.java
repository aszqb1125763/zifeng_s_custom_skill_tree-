package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.client.ClientTrialCoinState;

/**
 * 试炼金币余额同步（S2C）。金币按账号存储，不生成物品。
 * 只发送余额与本次变化量，商店/世界界面以服务端为准。
 */
public record TrialCoinS2CPacket(int balance, int delta) implements CustomPacketPayload {
    public static final Type<TrialCoinS2CPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "trial_coin_balance"));
    public static final StreamCodec<FriendlyByteBuf, TrialCoinS2CPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TrialCoinS2CPacket::balance,
            ByteBufCodecs.VAR_INT, TrialCoinS2CPacket::delta,
            TrialCoinS2CPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player, int balance, int delta) {
        if (player != null) {
            ModNetwork.sendToPlayer(player, new TrialCoinS2CPacket(balance, delta));
        }
    }

    public static void handle(TrialCoinS2CPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.flow().isClientbound()) {
                ClientTrialCoinState.setBalance(packet.balance());
            }
        });
    }
}
