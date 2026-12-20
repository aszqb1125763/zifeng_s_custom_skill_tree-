package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;
import org.zifeng.skilltree.client.BossSkillFxClientState;

import java.util.function.Supplier;

/**
 * 试炼 Boss 空中瞬移的流光事件包（2026-12-20 追加反馈，1.20.1 Forge 移植）。
 *
 * <p>每次瞬移只发送一条“起点/终点中心 + 持续 tick + 状态”事件，客户端本地绘制
 * 带辉光的瞬移流线；不产生实体、不逐 tick 同步，也不影响服务端命中结算。
 */
public class BossTeleportFxS2CPacket {
    private final Vec3 from;
    private final Vec3 to;
    private final int durationTicks;
    private final int stateOrdinal;

    public BossTeleportFxS2CPacket(Vec3 from, Vec3 to, int durationTicks, int stateOrdinal) {
        this.from = from;
        this.to = to;
        this.durationTicks = durationTicks;
        this.stateOrdinal = stateOrdinal;
    }

    public Vec3 from() {
        return from;
    }

    public Vec3 to() {
        return to;
    }

    public int durationTicks() {
        return durationTicks;
    }

    public int stateOrdinal() {
        return stateOrdinal;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeDouble(from.x);
        buf.writeDouble(from.y);
        buf.writeDouble(from.z);
        buf.writeDouble(to.x);
        buf.writeDouble(to.y);
        buf.writeDouble(to.z);
        buf.writeVarInt(durationTicks);
        buf.writeVarInt(stateOrdinal);
    }

    public static BossTeleportFxS2CPacket decode(FriendlyByteBuf buf) {
        Vec3 from = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 to = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        int durationTicks = buf.readVarInt();
        int stateOrdinal = buf.readVarInt();
        return new BossTeleportFxS2CPacket(from, to, durationTicks, stateOrdinal);
    }

    public static void handle(BossTeleportFxS2CPacket packet,
                              Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> BossSkillFxClientState.onTeleport(packet));
        ctx.setPacketHandled(true);
    }
}
