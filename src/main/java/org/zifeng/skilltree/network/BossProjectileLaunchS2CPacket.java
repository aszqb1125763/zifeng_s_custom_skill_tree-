package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import org.zifeng.skilltree.client.BossSkillFxClientState;

import java.util.function.Supplier;

/**
 * 试炼 Boss 特效投射物发射包（2026-12-20 第四轮）。
 *
 * <p>每次只发送一条“发射”事件，客户端据此在本地按 {@link #durationTicks()} 插值
 * 飞剑/锤子/三叉戟的整段飞行和落点特效；不使用逐帧网络包，也不产生服务端投射物实体。
 * 命中伤害由服务端在 Boss 实体内部按 tick 延迟结算，数据不依赖客户端。
 */
public class BossProjectileLaunchS2CPacket {
    private final int styleId;
    private final Vec3 start;
    private final Vec3 target;
    private final int durationTicks;
    private final float radius;

    public BossProjectileLaunchS2CPacket(int styleId, Vec3 start, Vec3 target,
                                         int durationTicks, float radius) {
        this.styleId = styleId;
        this.start = start;
        this.target = target;
        this.durationTicks = durationTicks;
        this.radius = radius;
    }

    public int styleId() {
        return styleId;
    }

    public Vec3 start() {
        return start;
    }

    public Vec3 target() {
        return target;
    }

    public int durationTicks() {
        return durationTicks;
    }

    public float radius() {
        return radius;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(styleId);
        buf.writeDouble(start.x);
        buf.writeDouble(start.y);
        buf.writeDouble(start.z);
        buf.writeDouble(target.x);
        buf.writeDouble(target.y);
        buf.writeDouble(target.z);
        buf.writeVarInt(durationTicks);
        buf.writeFloat(radius);
    }

    public static BossProjectileLaunchS2CPacket decode(FriendlyByteBuf buf) {
        int styleId = buf.readVarInt();
        Vec3 start = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 target = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        int durationTicks = buf.readVarInt();
        float radius = buf.readFloat();
        return new BossProjectileLaunchS2CPacket(styleId, start, target, durationTicks, radius);
    }

    public static void handle(BossProjectileLaunchS2CPacket packet,
                              Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> BossSkillFxClientState.onLaunch(packet));
        ctx.setPacketHandled(true);
    }
}
