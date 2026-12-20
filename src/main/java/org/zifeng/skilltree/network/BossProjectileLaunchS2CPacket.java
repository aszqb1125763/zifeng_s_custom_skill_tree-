package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.zifeng.skilltree.SkillTreeMod;

/**
 * 试炼 Boss 特效投射物发射包（2026-12-20 第四轮）。
 *
 * <p>每次只发送一条“发射”事件，客户端据此在本地按 {@link #durationTicks()} 插值
 * 飞剑/锤子/三叉戟的整段飞行和落点特效；不使用逐帧网络包，也不产生服务端投射物实体。
 * 命中伤害由服务端在 Boss 实体内部按 tick 延迟结算，数据不依赖客户端。
 */
public record BossProjectileLaunchS2CPacket(int styleId, Vec3 start, Vec3 target,
                                            int durationTicks, float radius) implements CustomPacketPayload {

    public static final Type<BossProjectileLaunchS2CPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "boss_projectile_launch"));

    public static final StreamCodec<FriendlyByteBuf, BossProjectileLaunchS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeVarInt(packet.styleId());
                writeVec(buf, packet.start());
                writeVec(buf, packet.target());
                buf.writeVarInt(packet.durationTicks());
                buf.writeFloat(packet.radius());
            },
            buf -> new BossProjectileLaunchS2CPacket(
                    buf.readVarInt(), readVec(buf), readVec(buf), buf.readVarInt(), buf.readFloat()));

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

    public static void handle(BossProjectileLaunchS2CPacket packet, IPayloadContext ctx) {
        ctx.enqueueWork(() -> org.zifeng.skilltree.client.BossSkillFxClientState.onLaunch(packet));
    }
}
