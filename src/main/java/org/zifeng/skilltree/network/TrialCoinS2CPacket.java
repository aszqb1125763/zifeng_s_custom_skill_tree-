package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.zifeng.skilltree.client.ClientTrialCoinState;

import java.util.function.Supplier;

/**
 * 试炼金币余额同步（S2C）。金币按账号存储，不生成物品。
 * 只发送余额与本次变化量，商店/世界界面以服务端为准。
 */
public record TrialCoinS2CPacket(int balance, int delta) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(balance);
        buf.writeVarInt(delta);
    }

    public static TrialCoinS2CPacket decode(FriendlyByteBuf buf) {
        return new TrialCoinS2CPacket(buf.readVarInt(), buf.readVarInt());
    }

    public static void send(ServerPlayer player, int balance, int delta) {
        if (player != null) {
            ModNetwork.sendToPlayer(player, new TrialCoinS2CPacket(balance, delta));
        }
    }

    public static void handle(TrialCoinS2CPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientTrialCoinState.setBalance(packet.balance()));
        ctx.setPacketHandled(true);
    }
}
