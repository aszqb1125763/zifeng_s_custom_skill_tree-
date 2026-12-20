package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import org.zifeng.skilltree.client.ClientShopState;

import java.util.function.Supplier;

/** 服务端下发商店目录 JSON（已由服务端校验/规范化）。 */
public record ShopCatalogS2CPacket(String catalogJson) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(catalogJson == null ? "{}" : catalogJson);
    }

    public static ShopCatalogS2CPacket decode(FriendlyByteBuf buf) {
        return new ShopCatalogS2CPacket(buf.readUtf());
    }

    public static void handle(ShopCatalogS2CPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientShopState.setCatalogJson(packet.catalogJson()));
        ctx.setPacketHandled(true);
    }
}
