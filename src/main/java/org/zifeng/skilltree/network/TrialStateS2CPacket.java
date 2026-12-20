package org.zifeng.skilltree.network;

import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import org.zifeng.skilltree.client.ClientTrialState;

import java.util.function.Supplier;

/** 服务端同步“是否处于试炼中”，客户端据此禁止打开技能树。 */
public record TrialStateS2CPacket(boolean inTrial) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(inTrial);
    }

    public static TrialStateS2CPacket decode(FriendlyByteBuf buf) {
        return new TrialStateS2CPacket(buf.readBoolean());
    }

    public static void send(ServerPlayer player, boolean inTrial) {
        if (player != null) {
            ModNetwork.sendToPlayer(player, new TrialStateS2CPacket(inTrial));
        }
    }

    public static void handle(TrialStateS2CPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ClientTrialState.setInTrial(packet.inTrial());
            if (!packet.inTrial()) {
                org.zifeng.skilltree.client.BossSkillFxClientState.clear();
            }
            if (packet.inTrial()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen instanceof org.zifeng.skilltree.client.screen.SkillTreeScreen) {
                    mc.setScreen(null);
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
