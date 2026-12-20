package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.zifeng.skilltree.client.ClientShopState;

import java.util.function.Supplier;

/**
 * 商店购买的服务端结果（S2C），让商店界面在打开时也能立即显示结果，
 * 不必关闭界面去聊天栏查看。普通聊天提示仍会发送，作为历史记录。
 */
public record ShopPurchaseResultS2CPacket(int code, String productId, int count, int totalCost,
                                          int balance, boolean dropped) {
    public static final int RESULT_SUCCESS = 0;
    public static final int RESULT_INVALID = 1;
    public static final int RESULT_UNKNOWN = 2;
    public static final int RESULT_DISABLED = 3;
    public static final int RESULT_LIMIT = 4;
    public static final int RESULT_NO_BALANCE = 5;
    public static final int RESULT_LOCKED = 6;

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(code);
        buf.writeUtf(productId == null ? "" : productId);
        buf.writeVarInt(count);
        buf.writeVarInt(totalCost);
        buf.writeVarInt(balance);
        buf.writeBoolean(dropped);
    }

    public static ShopPurchaseResultS2CPacket decode(FriendlyByteBuf buf) {
        return new ShopPurchaseResultS2CPacket(buf.readVarInt(), buf.readUtf(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
    }

    public static void send(ServerPlayer player, int code, String productId, int count,
                            int totalCost, int balance, boolean dropped) {
        if (player != null) {
            ModNetwork.sendToPlayer(player, new ShopPurchaseResultS2CPacket(code,
                    productId == null ? "" : productId, count, totalCost, balance, dropped));
        }
    }

    public static void handle(ShopPurchaseResultS2CPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientShopState.setPurchaseResult(packet));
        ctx.setPacketHandled(true);
    }
}
