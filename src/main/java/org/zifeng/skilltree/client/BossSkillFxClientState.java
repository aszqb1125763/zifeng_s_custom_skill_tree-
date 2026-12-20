package org.zifeng.skilltree.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.zifeng.skilltree.network.BossProjectileLaunchS2CPacket;
import org.zifeng.skilltree.network.BossTeleportFxS2CPacket;
import org.zifeng.skilltree.trial.BossProjectileStyle;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 客户端：试炼 Boss 特效投射物与瞬移流光的本地动画状态（2026-12-20 第四轮 + 追加反馈）。
 *
 * <p>服务端每个投射物/每次瞬移只发一次事件包；这里记录起始游戏刻，渲染时用当前游戏刻 +
 * partialTick 连续插值，因此不需要逐 tick 同步，也不会在服务端产生投射物实体。
 * 视觉状态有最大数量硬上限，超时自动移除；试炼结束/退出、断线、离开试炼维度时清空。
 */
public final class BossSkillFxClientState {
    /** 最多同时存在的 Boss 特效投射物（防止异常包或极端情况堆积；第七轮提高到 96 以容纳弹幕）。 */
    public static final int MAX_VISUALS = 96;
    /** 最多同时存在的瞬移流光。 */
    public static final int MAX_TELEPORT_VISUALS = 8;

    /**
     * 一次发射记录。startGameTime 为客户端收到包时的本地游戏刻，之后完全由本地时间插值。
     */
    public record Launch(int styleId, Vec3 start, Vec3 target, int durationTicks, float radius,
                         long startGameTime) {
        public BossProjectileStyle style() {
            return BossProjectileStyle.byId(styleId);
        }
    }

    /**
     * 一次瞬移流光记录。from/to 为 Boss 身体中心的世界坐标。
     */
    public record Teleport(Vec3 from, Vec3 to, int durationTicks, int stateOrdinal,
                           long startGameTime) {
    }

    private static final List<Launch> LAUNCHES = new ArrayList<>();
    private static final List<Teleport> TELEPORTS = new ArrayList<>();

    private BossSkillFxClientState() {
    }

    public static void onLaunch(BossProjectileLaunchS2CPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();
        synchronized (LAUNCHES) {
            LAUNCHES.add(new Launch(packet.styleId(), packet.start(), packet.target(),
                    Math.max(1, packet.durationTicks()), packet.radius(), now));
            while (LAUNCHES.size() > MAX_VISUALS) {
                LAUNCHES.remove(0);
            }
        }
    }

    public static void onTeleport(BossTeleportFxS2CPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        long now = mc.level.getGameTime();
        synchronized (TELEPORTS) {
            TELEPORTS.add(new Teleport(packet.from(), packet.to(),
                    Math.max(1, packet.durationTicks()), packet.stateOrdinal(), now));
            while (TELEPORTS.size() > MAX_TELEPORT_VISUALS) {
                TELEPORTS.remove(0);
            }
        }
    }

    /**
     * 返回尚未播放完的发射记录（会顺带清理过期项）。调用方应在渲染线程上调用。
     */
    public static List<Launch> active(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        List<Launch> out = new ArrayList<>();
        if (mc.level == null) {
            clear();
            return out;
        }
        long now = mc.level.getGameTime();
        synchronized (LAUNCHES) {
            Iterator<Launch> it = LAUNCHES.iterator();
            while (it.hasNext()) {
                Launch launch = it.next();
                BossProjectileStyle style = launch.style();
                double lifetime = launch.durationTicks() + style.impactTicks() + 2.0;
                double age = (now - launch.startGameTime()) + partialTick;
                if (age > lifetime || age < -60.0) {
                    it.remove();
                } else {
                    out.add(launch);
                }
            }
        }
        return out;
    }

    /** 返回尚未播放完的瞬移流光（会顺带清理过期项）。调用方应在渲染线程上调用。 */
    public static List<Teleport> activeTeleports(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        List<Teleport> out = new ArrayList<>();
        if (mc.level == null) {
            clear();
            return out;
        }
        long now = mc.level.getGameTime();
        synchronized (TELEPORTS) {
            Iterator<Teleport> it = TELEPORTS.iterator();
            while (it.hasNext()) {
                Teleport teleport = it.next();
                double lifetime = teleport.durationTicks() + 4.0;
                double age = (now - teleport.startGameTime()) + partialTick;
                if (age > lifetime || age < -60.0) {
                    it.remove();
                } else {
                    out.add(teleport);
                }
            }
        }
        return out;
    }

    public static void clear() {
        synchronized (LAUNCHES) {
            LAUNCHES.clear();
        }
        synchronized (TELEPORTS) {
            TELEPORTS.clear();
        }
    }
}
