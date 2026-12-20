package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.zifeng.skilltree.shop.TrialShopManager;

import java.util.function.Supplier;

/** 客户端提交商品 ID + 购买次数；服务端从自己的目录读取价格和物品。 */
public record ShopPurchaseC2SPacket(String productId, int count) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(productId == null ? "" : productId);
        buf.writeVarInt(count);
    }

    public static ShopPurchaseC2SPacket decode(FriendlyByteBuf buf) {
        return new ShopPurchaseC2SPacket(buf.readUtf(), buf.readVarInt());
    }

    public static void handle(ShopPurchaseC2SPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                TrialShopManager.handlePurchase(player, packet.productId(), packet.count());
            }
        });
        ctx.setPacketHandled(true);
    }
}
