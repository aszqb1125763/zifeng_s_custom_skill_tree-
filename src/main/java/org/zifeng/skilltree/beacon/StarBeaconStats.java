package org.zifeng.skilltree.beacon;

import org.zifeng.skilltree.Config;
import org.zifeng.skilltree.SkillTreeMod;

/**
 * 星能信标的服务端扫描预算与性能日志（目标 4）。
 * 所有方块实体都在服务端线程执行；此处的每 tick 扫描预算用于限制高密度信标同时刷新目标列表。
 */
public final class StarBeaconStats {
    private static long currentTick = Long.MIN_VALUE;
    private static int scansThisTick = 0;
    private static long windowScans = 0;
    private static long windowSkipped = 0;
    private static long lastLogTick = 0;

    private StarBeaconStats() {
    }

    /** 尝试获取一次新目标列表扫描预算；预算耗尽返回 false，调用方应复用旧缓存或本次跳过扫描。 */
    public static boolean tryAcquireScan(long gameTime) {
        if (gameTime != currentTick) {
            currentTick = gameTime;
            scansThisTick = 0;
        }
        int max = Math.max(1, Config.BEACON_MAX_SCAN_OPERATIONS_PER_TICK.get());
        if (scansThisTick >= max) {
            windowSkipped++;
            return false;
        }
        scansThisTick++;
        windowScans++;
        return true;
    }

    /** 每 5 分钟最多输出一次实际有活动的性能日志。 */
    public static void logIfDue(long gameTime) {
        if (gameTime - lastLogTick < 6000L) {
            return;
        }
        lastLogTick = gameTime;
        long scans = windowScans;
        long skipped = windowSkipped;
        windowScans = 0;
        windowSkipped = 0;
        if (scans > 0 || skipped > 0) {
            SkillTreeMod.LOGGER.info("[星能信标性能] 最近5分钟目标扫描={} 预算跳过={} 每tick预算={}",
                    scans, skipped, Config.BEACON_MAX_SCAN_OPERATIONS_PER_TICK.get());
        }
    }
}
