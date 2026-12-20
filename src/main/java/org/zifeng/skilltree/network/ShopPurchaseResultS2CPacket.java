package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.client.ClientShopState;

/**
 * 商店购买的服务端结果（S2C），让商店界面在打开时也能立即显示结果，
 * 不必关闭界面去聊天栏查看。普通聊天提示仍会发送，作为历史记录。
 */
public record ShopPurchaseResultS2CPacket(int code, String productId, int count, int totalCost,
                                          int balance, boolean dropped) implements CustomPacketPayload {
    public static final int RESULT_SUCCESS = 0;
    public static final int RESULT_INVALID = 1;
    public static final int RESULT_UNKNOWN = 2;
    public static final int RESULT_DISABLED = 3;
    public static final int RESULT_LIMIT = 4;
    public static final int RESULT_NO_BALANCE = 5;
    public static final int RESULT_LOCKED = 6;

    public static final Type<ShopPurchaseResultS2CPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "shop_purchase_result"));
    public static final StreamCodec<FriendlyByteBuf, ShopPurchaseResultS2CPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ShopPurchaseResultS2CPacket::code,
            ByteBufCodecs.STRING_UTF8, ShopPurchaseResultS2CPacket::productId,
            ByteBufCodecs.VAR_INT, ShopPurchaseResultS2CPacket::count,
            ByteBufCodecs.VAR_INT, ShopPurchaseResultS2CPacket::totalCost,
            ByteBufCodecs.VAR_INT, ShopPurchaseResultS2CPacket::balance,
            ByteBufCodecs.BOOL, ShopPurchaseResultS2CPacket::dropped,
            ShopPurchaseResultS2CPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player, int code, String productId, int count,
                            int totalCost, int balance, boolean dropped) {
        if (player != null) {
            ModNetwork.sendToPlayer(player, new ShopPurchaseResultS2CPacket(code,
                    productId == null ? "" : productId, count, totalCost, balance, dropped));
        }
    }

    public static void handle(ShopPurchaseResultS2CPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.flow().isClientbound()) {
                ClientShopState.setPurchaseResult(packet);
            }
        });
    }
}
