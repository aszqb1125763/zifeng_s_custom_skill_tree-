package org.zifeng.skilltree.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.beacon.StarBeaconAbility;
import org.zifeng.skilltree.blockentity.StarBeaconBlockEntity;
import org.zifeng.skilltree.menu.StarBeaconMenu;

/**
 * 星能信标 GUI 动作（客户端 → 服务端）。
 * action: 0=选择能力，1=选择半径档位，2=开关。服务端再次校验菜单/距离/权限。
 */
public record StarBeaconActionC2SPacket(BlockPos pos, int action, int value) implements CustomPacketPayload {
    public static final Type<StarBeaconActionC2SPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "star_beacon_action"));
    public static final StreamCodec<FriendlyByteBuf, StarBeaconActionC2SPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, StarBeaconActionC2SPacket::pos,
            ByteBufCodecs.VAR_INT, StarBeaconActionC2SPacket::action,
            ByteBufCodecs.VAR_INT, StarBeaconActionC2SPacket::value,
            StarBeaconActionC2SPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(StarBeaconActionC2SPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!ctx.flow().isServerbound() || !(ctx.player() instanceof ServerPlayer player)) {
                return;
            }
            StarBeaconBlockEntity beacon = null;
            if (player.containerMenu instanceof StarBeaconMenu menu) {
                beacon = menu.getBlockEntity();
            }
            if (beacon == null && player.blockPosition().closerThan(packet.pos(), 64.0)
                    && player.level().getBlockEntity(packet.pos()) instanceof StarBeaconBlockEntity be) {
                beacon = be;
            }
            if (beacon == null || !beacon.canManage(player)
                    || !player.blockPosition().closerThan(beacon.getBlockPos(), 64.0)) {
                return;
            }
            switch (packet.action()) {
                case 0 -> {
                    StarBeaconAbility[] values = StarBeaconAbility.values();
                    if (packet.value() >= 0 && packet.value() < values.length) {
                        StarBeaconAbility ability = values[packet.value()];
                        if (beacon.ownerSkillLevel(ability) > 0) {
                            beacon.setAbility(ability);
                        }
                    }
                }
                case 1 -> beacon.setRadiusTier(packet.value());
                case 2 -> beacon.setEnabled(packet.value() != 0);
                default -> {
                }
            }
        });
    }
}
