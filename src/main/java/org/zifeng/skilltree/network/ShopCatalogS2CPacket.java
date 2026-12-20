package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.client.ClientShopState;

/** 服务端下发商店目录 JSON（已由服务端校验/规范化）。 */
public record ShopCatalogS2CPacket(String catalogJson) implements CustomPacketPayload {
    public static final Type<ShopCatalogS2CPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "shop_catalog"));
    public static final StreamCodec<FriendlyByteBuf, ShopCatalogS2CPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ShopCatalogS2CPacket::catalogJson,
            ShopCatalogS2CPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ShopCatalogS2CPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.flow().isClientbound()) {
                ClientShopState.setCatalogJson(packet.catalogJson());
            }
        });
    }
}
