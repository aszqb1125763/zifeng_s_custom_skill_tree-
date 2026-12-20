package org.zifeng.skilltree.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.zifeng.skilltree.trial.TrialDifficulty;
import org.zifeng.skilltree.trial.TrialManager;

import java.util.function.Supplier;

/** 试炼之门界面选择难度并开始倒计时（客户端 → 服务端）。 */
public record TrialGateStartC2SPacket(int difficulty) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(difficulty);
    }

    public static TrialGateStartC2SPacket decode(FriendlyByteBuf buf) {
        return new TrialGateStartC2SPacket(buf.readVarInt());
    }

    public static void handle(TrialGateStartC2SPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                TrialManager.requestStart(player, TrialDifficulty.byIndex(packet.difficulty()));
            }
        });
        ctx.setPacketHandled(true);
    }
}
