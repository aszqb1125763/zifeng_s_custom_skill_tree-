package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.zifeng.skilltree.SkillTreeMod;

/**
 * 试炼 Boss 空中瞬移的流光事件包（2026-12-20 追加反馈）。
 *
 * <p>每次瞬移只发送一条“起点/终点中心 + 持续 tick + 状态”事件，客户端本地绘制
 * 带辉光的瞬移流线；不产生实体、不逐 tick 同步，也不影响服务端命中结算。
 */
public record BossTeleportFxS2CPacket(Vec3 from, Vec3 to, int durationTicks, int stateOrdinal)
        implements CustomPacketPayload {

    public static final Type<BossTeleportFxS2CPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "boss_teleport_fx"));

    public static final StreamCodec<FriendlyByteBuf, BossTeleportFxS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                writeVec(buf, packet.from());
                writeVec(buf, packet.to());
                buf.writeVarInt(packet.durationTicks());
                buf.writeVarInt(packet.stateOrdinal());
            },
            buf -> new BossTeleportFxS2CPacket(
                    readVec(buf), readVec(buf), buf.readVarInt(), buf.readVarInt()));

    private static void writeVec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static Vec3 readVec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BossTeleportFxS2CPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> org.zifeng.skilltree.client.BossSkillFxClientState.onTeleport(packet));
    }
}
