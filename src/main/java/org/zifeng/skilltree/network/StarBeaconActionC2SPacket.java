package org.zifeng.skilltree.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.zifeng.skilltree.beacon.StarBeaconAbility;
import org.zifeng.skilltree.blockentity.StarBeaconBlockEntity;
import org.zifeng.skilltree.menu.StarBeaconMenu;

import java.util.function.Supplier;

/**
 * 星能信标 GUI 动作（客户端 → 服务端）。
 * action: 0=选择能力，1=选择半径档位，2=开关。服务端再次校验菜单/距离/权限。
 */
public record StarBeaconActionC2SPacket(BlockPos pos, int action, int value) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(action);
        buf.writeVarInt(value);
    }

    public static StarBeaconActionC2SPacket decode(FriendlyByteBuf buf) {
        return new StarBeaconActionC2SPacket(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(StarBeaconActionC2SPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) {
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
        ctx.setPacketHandled(true);
    }
}
