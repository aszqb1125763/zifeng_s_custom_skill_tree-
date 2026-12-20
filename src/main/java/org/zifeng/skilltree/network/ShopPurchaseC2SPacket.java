package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.shop.TrialShopManager;

/** 客户端提交商品 ID + 购买次数；服务端从自己的目录读取价格和物品。 */
public record ShopPurchaseC2SPacket(String productId, int count) implements CustomPacketPayload {
    public static final Type<ShopPurchaseC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "shop_purchase"));
    public static final StreamCodec<FriendlyByteBuf, ShopPurchaseC2SPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ShopPurchaseC2SPacket::productId,
            ByteBufCodecs.VAR_INT, ShopPurchaseC2SPacket::count,
            ShopPurchaseC2SPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ShopPurchaseC2SPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.flow().isServerbound() && ctx.player() instanceof ServerPlayer player) {
                TrialShopManager.handlePurchase(player, packet.productId(), packet.count());
            }
        });
    }
}
