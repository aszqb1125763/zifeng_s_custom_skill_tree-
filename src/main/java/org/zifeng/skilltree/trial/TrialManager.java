package org.zifeng.skilltree.trial;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.block.TrialGateBlock;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.data.PlayerSkillSavedData;
import org.zifeng.skilltree.entity.ZifengBossEntity;
import org.zifeng.skilltree.event.UltimateEvents;
import org.zifeng.skilltree.menu.TrialGateMenu;
import org.zifeng.skilltree.network.TrialStateS2CPacket;
import org.zifeng.skilltree.skill.SkillEffects;
import org.zifeng.skilltree.skill.SkillGate;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 天劫试炼运行时（目标 5，2026-12-20）。
 *
 * <p>MVP 为单人单场：全服同一时间只允许一个倒计时或一场试炼。试炼内通过
 * {@link SkillGate#beginTrial(UUID, java.util.Map, java.util.Collection)} 固定预设等级，
 * 玩家原技能开关/生效等级不会被改写，退出后统一恢复。
 *
 * <p>进入前把原维度、坐标、朝向写入 {@link TrialSavedData}；正常离开时删除；
 * 掉线、崩溃、重启后登录时据此送回原地。
 */
public final class TrialManager {
    public static final ResourceKey<Level> TRIAL_DIMENSION = ResourceKey.create(
            net.minecraft.core.registries.Registries.DIMENSION,
            Identifier.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "trial"));

    public static final int ARENA_MIN = -16;
    public static final int ARENA_MAX = 16;
    public static final int ARENA_FLOOR_Y = 64;
    public static final int ARENA_CEILING_Y = 81;
    public static final double SPAWN_X = 0.5;
    public static final double SPAWN_Y = 65.0;
    public static final double SPAWN_Z = 8.5;
    public static final float SPAWN_YAW = 180.0F;
    public static final int COUNTDOWN_TICKS = 200;

    private record PendingStart(UUID playerId, BlockPos gate, TrialDifficulty difficulty,
                                long deadline, int lastSecond) {
        PendingStart withSecond(int second) {
            return new PendingStart(playerId, gate, difficulty, deadline, second);
        }
    }

    public record ActiveTrial(UUID playerId, TrialSavedData.RestorePoint origin,
                              TrialDifficulty difficulty, UUID bossId) {
    }

    private enum TrialEnd {
        LEFT,
        FAILED,
        VICTORY
    }

    private static PendingStart pendingStart;
    private static ActiveTrial activeTrial;
    private static final Set<UUID> onGate = new HashSet<>();
    private static final int STALE_BOSS_PURGE_TICKS = 60;
    private static int staleBossPurgeTicks;

    private TrialManager() {
    }

    public static boolean isActive(UUID playerId) {
        return activeTrial != null && activeTrial.playerId().equals(playerId);
    }

    public static boolean isPending(UUID playerId) {
        return pendingStart != null && pendingStart.playerId().equals(playerId);
    }

    public static boolean isBusy() {
        return activeTrial != null || pendingStart != null;
    }

    public static ActiveTrial activeTrial() {
        return activeTrial;
    }

    public static boolean isInTrial(ServerPlayer player) {
        return player != null && isActive(player.getUUID());
    }

    /**
     * 玩家当前是否站在 3×3 试炼平台上；平台每个部件是半格高，因此玩家脚部所在方块
     * （blockPosition）就是脚下的平台部件，再在水平 3×3 内找 CENTER 中心块。
     */
    public static BlockPos findGateCenterUnder(ServerPlayer player) {
        if (player == null || !player.onGround()) {
            return null;
        }
        BlockPos feet = player.blockPosition();
        BlockState feetState = player.level().getBlockState(feet);
        if (!(feetState.getBlock() instanceof TrialGateBlock)) {
            return null;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos cand = feet.offset(dx, 0, dz);
                BlockState candState = player.level().getBlockState(cand);
                if (candState.getBlock() instanceof TrialGateBlock && candState.getValue(TrialGateBlock.CENTER)) {
                    return cand;
                }
            }
        }
        return null;
    }

    public static boolean openGateMenu(Player rawPlayer) {
        if (!(rawPlayer instanceof ServerPlayer player)) {
            return false;
        }
        if (isBusy()) {
            player.sendSystemMessage(Component.translatable("chat.zifeng_s_custom_skill_tree.trial_busy"));
            return false;
        }
        if (SkillGate.isInTrial(player.getUUID())) {
            player.sendSystemMessage(Component.translatable("chat.zifeng_s_custom_skill_tree.trial_currently_in_trial"));
            return false;
        }
        player.openMenu(new SimpleMenuProvider(
                (containerId, inventory, p) -> new TrialGateMenu(containerId, inventory),
                Component.translatable("block.zifeng_s_custom_skill_tree.trial_gate")));
        return true;
    }

    public static void requestStart(ServerPlayer player, TrialDifficulty difficulty) {
        if (player == null || difficulty == null) {
            return;
        }
        if (isBusy()) {
            player.sendSystemMessage(Component.translatable("chat.zifeng_s_custom_skill_tree.trial_busy"));
            return;
        }
        if (SkillGate.isInTrial(player.getUUID())) {
            player.sendSystemMessage(Component.translatable("chat.zifeng_s_custom_skill_tree.trial_currently_in_trial"));
            return;
        }
        BlockPos gate = findGateCenterUnder(player);
        if (gate == null) {
            player.sendSystemMessage(Component.translatable("chat.zifeng_s_custom_skill_tree.trial_must_stand_on_gate"));
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        pendingStart = new PendingStart(player.getUUID(), gate, difficulty,
                now + COUNTDOWN_TICKS, 10);
        onGate.add(player.getUUID());
        SkillTreeMod.LOGGER.info("[天劫试炼] 玩家 {} 开始倒计时，难度={}，平台={}",
                player.getScoreboardName(), difficulty.ordinal() + 1, gate);
        player.closeContainer();
        player.sendSystemMessage(Component.translatable(
                "chat.zifeng_s_custom_skill_tree.trial_countdown", 10), true);
    }

    /**
     * OP 测试/验收入口：跳过门与倒计时直接按难度开始一场试炼。
     * 正常玩家流程不会调用它；仍走同样的恢复记录、预设、Boss 与清理逻辑。
     */
    public static boolean adminStart(ServerPlayer player, TrialDifficulty difficulty) {
        if (player == null || difficulty == null || isBusy() || SkillGate.isInTrial(player.getUUID())) {
            return false;
        }
        SkillTreeMod.LOGGER.info("[天劫试炼] OP 测试启动 player={} tier={}",
                player.getScoreboardName(), difficulty.ordinal() + 1);
        beginTrial(player, new PendingStart(player.getUUID(), BlockPos.ZERO, difficulty, 0L, 0));
        return activeTrial != null;
    }

    public static void tick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        tickPending(server, now);
        tickGateWatchers(server);
        // 旧版金刚不坏留下的无限时长抗性提升：每秒兜底压回 IV 以下。
        if (now % 20 == 0) {
            clampLegacyPlayerResistance(server);
        }
        // 试炼内玩家、Boss 与生物都不得拥有抗性提升 V 及以上；逐 tick 兜底，最高压回 IV。
        if (activeTrial != null) {
            sanitizeTrialResistance(server);
        }
        if (staleBossPurgeTicks > 0) {
            staleBossPurgeTicks--;
            purgeStaleBosses(server);
        }
    }

    private static void clampLegacyPlayerResistance(MinecraftServer server) {
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            UltimateEvents.clampInfiniteResistance(online);
        }
    }

    private static void sanitizeTrialResistance(MinecraftServer server) {
        ServerLevel arena = server.getLevel(TRIAL_DIMENSION);
        if (arena == null) {
            return;
        }
        for (Entity entity : arena.getAllEntities()) {
            if (entity instanceof net.minecraft.world.entity.LivingEntity living) {
                UltimateEvents.clampResistanceEffect(living, 3);
            }
        }
    }

    private static void tickPending(MinecraftServer server, long now) {
        if (pendingStart == null) {
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(pendingStart.playerId());
        if (player == null) {
            pendingStart = null;
            return;
        }
        BlockPos gate = findGateCenterUnder(player);
        if (gate == null || !gate.equals(pendingStart.gate())) {
            cancelPending(player, "off_gate");
            return;
        }
        long remaining = pendingStart.deadline() - now;
        if (remaining <= 0) {
            PendingStart starting = pendingStart;
            pendingStart = null;
            beginTrial(player, starting);
            return;
        }
        int seconds = (int) Math.ceil(remaining / 20.0);
        if (seconds != pendingStart.lastSecond()) {
            pendingStart = pendingStart.withSecond(seconds);
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_countdown", seconds), true);
        }
    }

    private static void tickGateWatchers(MinecraftServer server) {
        onGate.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            BlockPos gate = findGateCenterUnder(player);
            if (gate == null) {
                onGate.remove(player.getUUID());
                continue;
            }
            if (onGate.contains(player.getUUID())) {
                continue;
            }
            if (isBusy() || SkillGate.isInTrial(player.getUUID())) {
                continue;
            }
            if (player.isSpectator() || !(player.containerMenu instanceof InventoryMenu)) {
                continue;
            }
            onGate.add(player.getUUID());
            openGateMenu(player);
        }
    }

    private static void beginTrial(ServerPlayer player, PendingStart pending) {
        if (player == null || activeTrial != null) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        ServerLevel arena = server.getLevel(TRIAL_DIMENSION);
        if (arena == null) {
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_dimension_missing"));
            return;
        }
        try {
            prepareArena(arena);
        } catch (RuntimeException e) {
            SkillTreeMod.LOGGER.error("[天劫试炼] 生成竞技场失败", e);
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_arena_failed"));
            return;
        }

        TrialDifficulty difficulty = pending.difficulty();
        TrialSavedData.RestorePoint origin = new TrialSavedData.RestorePoint(
                player.level().dimension(), player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot(), difficulty);
        TrialSavedData.get(player.level()).put(player.getUUID(), origin);
        SkillGate.beginTrial(player.getUUID(), difficulty.preset(), TrialDifficulty.permanentlyBanned());
        activeTrial = new ActiveTrial(player.getUUID(), origin, difficulty, null);
        player.closeContainer();
        player.teleportTo(arena, SPAWN_X, SPAWN_Y, SPAWN_Z, Set.of(), SPAWN_YAW, 0.0F, false);
        player.setDeltaMovement(0.0, 0.0, 0.0);
        player.resetFallDistance();
        player.setRemainingFireTicks(0);
        UltimateEvents.clearPlayerFlight(player);
        SkillTreeMod.LOGGER.info("[天劫试炼] 玩家 {} 已传送到试炼维度，准备生成 Boss（难度={}）",
                player.getScoreboardName(), difficulty.ordinal() + 1);

        PlayerSkillSavedData data = PlayerSkillSavedData.get(player.level());
        PlayerSkillRecord record = data.getOrCreatePlayer(player.getUUID());
        SkillEffects.applyAll(player, record);
        // 传送后区块已完全加载，再清一次旧实体：避免崩溃/重启遗留的旧 Boss 在重新载入区块后混入本场。
        discardArenaEntities(arena);

        TrialBossState bossState = TrialBossState.forDifficulty(difficulty);
        ZifengBossEntity boss = ZifengBossEntity.createForTrial(arena, bossState, player);
        if (boss == null || !arena.addFreshEntity(boss)) {
            SkillTreeMod.LOGGER.error("[天劫试炼] 生成子枫 Boss 失败 difficulty={}", difficulty);
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_boss_failed"));
            exitTrial(player, TrialEnd.FAILED);
            return;
        }
        activeTrial = new ActiveTrial(player.getUUID(), origin, difficulty, boss.getUUID());
        boss.setTarget(player);
        // 新 Boss 生成后短暂持续清理同区域的旧 Boss；覆盖区块延迟加载导致旧实体
        // 在 prepareArena 清场之后才进入世界的情况，但始终保留本场 activeTrial 的 Boss。
        ensureArenaChunksLoaded(arena);
        staleBossPurgeTicks = STALE_BOSS_PURGE_TICKS;
        SkillTreeMod.LOGGER.info("[天劫试炼] Boss 已生成 player={} bossId={} state={}",
                player.getScoreboardName(), boss.getUUID(), bossState);
        TrialStateS2CPacket.send(player, true);
        player.sendSystemMessage(Component.translatable("chat.zifeng_s_custom_skill_tree.trial_started",
                Component.translatable("ui.zifeng_s_custom_skill_tree." + difficulty.nameKey())));
    }

    /**
     * 在独立试炼维度中重建 33×33 的隔离竞技场。
     * 地面中心 y=64，地面高度为 65；边界有 1 格可见围栏，向上用屏障围住 15 格，
     * 顶部再用屏障封顶，防止 4× Boss 或意外飞行逃出。
     */
    public static void prepareArena(ServerLevel arena) {
        BlockState floor = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        BlockState rim = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        BlockState borderFloor = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
        BlockState light = Blocks.SEA_LANTERN.defaultBlockState();
        BlockState barrier = Blocks.BARRIER.defaultBlockState();
        for (int x = ARENA_MIN; x <= ARENA_MAX; x++) {
            for (int z = ARENA_MIN; z <= ARENA_MAX; z++) {
                boolean border = x == ARENA_MIN || x == ARENA_MAX || z == ARENA_MIN || z == ARENA_MAX;
                BlockState floorState;
                if (border) {
                    floorState = borderFloor;
                } else if (x % 8 == 0 && z % 8 == 0) {
                    floorState = light;
                } else {
                    floorState = floor;
                }
                arena.setBlock(new BlockPos(x, ARENA_FLOOR_Y, z), floorState, 2);
                if (border) {
                    arena.setBlock(new BlockPos(x, ARENA_FLOOR_Y + 1, z), rim, 2);
                    for (int y = ARENA_FLOOR_Y + 2; y <= ARENA_CEILING_Y - 1; y++) {
                        arena.setBlock(new BlockPos(x, y, z), barrier, 2);
                    }
                }
            }
        }
        for (int x = ARENA_MIN; x <= ARENA_MAX; x++) {
            for (int z = ARENA_MIN; z <= ARENA_MAX; z++) {
                arena.setBlock(new BlockPos(x, ARENA_CEILING_Y, z), barrier, 2);
            }
        }
        discardArenaEntities(arena);
    }

    private static void discardArenaEntities(ServerLevel arena) {
        AABB box = new AABB(ARENA_MIN, ARENA_FLOOR_Y, ARENA_MIN,
                ARENA_MAX + 1, ARENA_CEILING_Y + 2, ARENA_MAX + 1);
        for (Entity entity : arena.getEntitiesOfClass(Entity.class, box, e -> !(e instanceof Player))) {
            entity.discard();
        }
    }

    /** 显式加载竞技场涉及的区块，确保尚未进入实体管理器的遗留 Boss 也能被看到。 */
    private static void ensureArenaChunksLoaded(ServerLevel arena) {
        if (arena == null) {
            return;
        }
        int minChunk = Math.floorDiv(ARENA_MIN, 16);
        int maxChunk = Math.floorDiv(ARENA_MAX + 1, 16);
        for (int cx = minChunk; cx <= maxChunk; cx++) {
            for (int cz = minChunk; cz <= maxChunk; cz++) {
                arena.getChunkAt(new BlockPos(cx * 16, ARENA_FLOOR_Y, cz * 16));
            }
        }
    }

    /** 清理已加载竞技场区域内不属于当前试炼的遗留子枫 Boss。 */
    private static void purgeStaleBosses(MinecraftServer server) {
        if (server == null) {
            return;
        }
        ServerLevel arena = server.getLevel(TRIAL_DIMENSION);
        if (arena == null) {
            return;
        }
        AABB box = new AABB(ARENA_MIN, ARENA_FLOOR_Y, ARENA_MIN,
                ARENA_MAX + 1, ARENA_CEILING_Y + 2, ARENA_MAX + 1);
        UUID activeBossId = activeTrial == null ? null : activeTrial.bossId();
        for (ZifengBossEntity stale : arena.getEntitiesOfClass(ZifengBossEntity.class, box, e -> true)) {
            if (activeBossId != null && activeBossId.equals(stale.getUUID())) {
                continue;
            }
            SkillTreeMod.LOGGER.info("[天劫试炼] 清理竞技场遗留 Boss id={}", stale.getUUID());
            stale.discard();
        }
    }

    private static void cancelPending(ServerPlayer player, String reason) {
        if (pendingStart == null || player == null || !pendingStart.playerId().equals(player.getUUID())) {
            return;
        }
        pendingStart = null;
        SkillTreeMod.LOGGER.info("[天劫试炼] 倒计时取消 player={} reason={}",
                player.getScoreboardName(), reason);
        onGate.add(player.getUUID());
        player.sendSystemMessage(Component.translatable(
                "chat.zifeng_s_custom_skill_tree.trial_cancelled"), true);
        player.sendSystemMessage(Component.translatable(
                "chat.zifeng_s_custom_skill_tree.trial_cancelled"));
    }

    public static void onIncomingDamage(ServerPlayer player, float amount) {
        if (player != null && amount > 0.0F && isPending(player.getUUID())) {
            cancelPending(player, "damage:" + amount);
        }
    }

    /** 由 TrialEvents 在玩家死亡事件里调用；试炼中致命伤害会被拦下并安全送回原地。 */
    public static boolean interceptDeath(ServerPlayer player) {
        if (player == null || !isActive(player.getUUID())) {
            return false;
        }
        player.setHealth(1.0F);
        MinecraftServer server = player.level().getServer();
        if (server != null) {
            server.execute(() -> {
                if (player.isAlive() && isActive(player.getUUID())) {
            exitTrial(player, TrialEnd.FAILED);
                }
            });
        }
        return true;
    }

    public static void leaveTrial(ServerPlayer player) {
        if (player == null) {
            return;
        }
        if (isPending(player.getUUID())) {
            cancelPending(player, "command");
            return;
        }
        if (isActive(player.getUUID())) {
            exitTrial(player, TrialEnd.LEFT);
            return;
        }
        player.sendSystemMessage(Component.translatable("chat.zifeng_s_custom_skill_tree.trial_not_in_trial"));
    }

    private static void exitTrial(ServerPlayer player, TrialEnd end) {
        if (player == null || activeTrial == null || !activeTrial.playerId().equals(player.getUUID())) {
            return;
        }
        ActiveTrial session = activeTrial;
        activeTrial = null;
        SkillTreeMod.LOGGER.info("[天劫试炼] 结束试炼 player={} reason={} bossId={}",
                player.getScoreboardName(), end, session.bossId());
        MinecraftServer server = player.level().getServer();
        // 无论胜利、失败还是主动退出，都显式清理本场 Boss。胜利路径虽然
        // 正在处理 Boss 的死亡事件，但实体移除与区块保存存在时序差，显式
        // discard 可避免生命值为 0 的 Boss 残留在试炼维度。
        if (server != null) {
            removeBoss(server, session.bossId());
        }
        TrialSavedData saved = TrialSavedData.get(player.level());
        TrialSavedData.RestorePoint origin = session.origin() != null ? session.origin() : saved.get(player.getUUID());
        saved.remove(player.getUUID());
        SkillGate.endTrial(player.getUUID());
        if (server == null) {
            return;
        }
        ServerLevel target = origin == null ? null : server.getLevel(origin.dimension());
        double tx = origin == null ? 0.5 : origin.x();
        double ty = origin == null ? 0.0 : origin.y();
        double tz = origin == null ? 0.5 : origin.z();
        float yaw = origin == null ? 0.0F : origin.yaw();
        float pitch = origin == null ? 0.0F : origin.pitch();
        if (target == null) {
            target = server.overworld();
            BlockPos spawn = target.getRespawnData().pos();
            tx = spawn.getX() + 0.5;
            ty = spawn.getY();
            tz = spawn.getZ() + 0.5;
            yaw = target.getRespawnData().yaw();
            pitch = target.getRespawnData().pitch();
            pitch = 0.0F;
        }
        player.closeContainer();
        player.teleportTo(target, tx, ty, tz, Set.of(), yaw, pitch, false);
        if (player.getHealth() <= 0.0F) {
            player.setHealth(1.0F);
        }
        player.resetFallDistance();
        player.setRemainingFireTicks(0);
        PlayerSkillSavedData data = PlayerSkillSavedData.get(player.level());
        PlayerSkillRecord record = data.getOrCreatePlayer(player.getUUID());
        SkillEffects.applyAll(player, record);
        onGate.add(player.getUUID());
        TrialStateS2CPacket.send(player, false);
        if (end == TrialEnd.VICTORY) {
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_victory",
                    Component.translatable("ui.zifeng_s_custom_skill_tree."
                            + TrialBossState.forDifficulty(session.difficulty()).nameKey())));
            TrialRewards.grantVictory(player, session.difficulty());
        } else {
            player.sendSystemMessage(Component.translatable(end == TrialEnd.FAILED
                    ? "chat.zifeng_s_custom_skill_tree.trial_failed_left"
                    : "chat.zifeng_s_custom_skill_tree.trial_left"));
        }
    }

    /** 战斗中 Boss/Boss 死亡事件完成后，由事件层调用。 */
    public static void onBossDefeated(ZifengBossEntity boss) {
        SkillTreeMod.LOGGER.info("[天劫试炼] Boss 死亡事件 bossId={} owner={}",
                boss == null ? null : boss.getUUID(), boss == null ? null : boss.getTrialOwner());
        if (boss == null || boss.level().getServer() == null || activeTrial == null
                || activeTrial.bossId() == null
                || !activeTrial.bossId().equals(boss.getUUID())) {
            return;
        }
        ServerPlayer owner = boss.level().getServer().getPlayerList().getPlayer(activeTrial.playerId());
        if (owner != null) {
            exitTrial(owner, TrialEnd.VICTORY);
        }
    }

    private static void removeBoss(MinecraftServer server, UUID bossId) {
        if (server == null || bossId == null) {
            return;
        }
        ServerLevel arena = server.getLevel(TRIAL_DIMENSION);
        if (arena == null) {
            return;
        }
        // 退出/掉线/停服时玩家可能已不在试炼维度，目标区块可能已卸载；
        // 先强制取得竞技场区块，避免仅按 UUID 在已加载实体中查找而漏删 Boss。
        ensureArenaChunksLoaded(arena);
        Entity boss = arena.getEntity(bossId);
        if (boss != null) {
            boss.discard();
        }
        purgeStaleBosses(server);
    }

    public static void onPlayerLogin(ServerPlayer player) {
        if (player == null) {
            return;
        }
        onGate.remove(player.getUUID());
        TrialSavedData data = TrialSavedData.get(player.level());
        TrialSavedData.RestorePoint origin = data.remove(player.getUUID());
        if (origin != null) {
            if (activeTrial != null && activeTrial.playerId().equals(player.getUUID())) {
                activeTrial = null;
            }
            SkillGate.endTrial(player.getUUID());
            ServerLevel target = player.level().getServer() == null ? null
                    : player.level().getServer().getLevel(origin.dimension());
            if (target == null) {
                target = player.level().getServer().overworld();
                BlockPos spawn = target.getRespawnData().pos();
                player.teleportTo(target, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5,
                        Set.of(), target.getRespawnData().yaw(), target.getRespawnData().pitch(), false);
                player.sendSystemMessage(Component.translatable(
                        "chat.zifeng_s_custom_skill_tree.trial_restore_dimension_missing"));
            } else {
                player.teleportTo(target, origin.x(), origin.y(), origin.z(), Set.of(),
                        origin.yaw(), origin.pitch(), false);
            }
            if (player.getHealth() <= 0.0F) {
                player.setHealth(1.0F);
            }
            player.resetFallDistance();
            player.setRemainingFireTicks(0);
            PlayerSkillSavedData skillData = PlayerSkillSavedData.get(player.level());
            PlayerSkillRecord record = skillData.getOrCreatePlayer(player.getUUID());
            SkillEffects.applyAll(player, record);
            onGate.add(player.getUUID());
            player.sendSystemMessage(Component.translatable(
                    "chat.zifeng_s_custom_skill_tree.trial_restored"));
            if (player.level().getServer() != null) {
                ServerLevel arena = player.level().getServer().getLevel(TRIAL_DIMENSION);
                if (arena != null) {
                    ensureArenaChunksLoaded(arena);
                    purgeStaleBosses(player.level().getServer());
                }
            }
        }
        TrialStateS2CPacket.send(player, false);
    }

    public static void onPlayerLogout(ServerPlayer player) {
        if (player == null) {
            return;
        }
        onGate.remove(player.getUUID());
        if (pendingStart != null && pendingStart.playerId().equals(player.getUUID())) {
            pendingStart = null;
        }
        if (activeTrial != null && activeTrial.playerId().equals(player.getUUID())) {
            if (player.level().getServer() != null) {
                removeBoss(player.level().getServer(), activeTrial.bossId());
            }
            activeTrial = null;
            SkillGate.endTrial(player.getUUID());
            PlayerSkillSavedData data = PlayerSkillSavedData.get(player.level());
            PlayerSkillRecord record = data.getOrCreatePlayer(player.getUUID());
            SkillEffects.applyAll(player, record);
        }
    }

    public static void onServerStopped(MinecraftServer server) {
        // 实体清理已在 ServerStoppingEvent（onServerStopping）完成。此时区块系统
        // 已经关闭，不能再调用 getChunkAt/removeBoss，否则会抛出 RejectedExecutionException。
        pendingStart = null;
        activeTrial = null;
        onGate.clear();
        staleBossPurgeTicks = 0;
        SkillGate.clearAllTrials();
    }

    /**
     * 停服前先清理当前 Boss 和遗留 Boss。ServerStoppingEvent 在存档关闭前触发，
     * 比 ServerStoppedEvent 更早，避免服务器已经开始卸载维度时找不到实体。
     */
    public static void onServerStopping(MinecraftServer server) {
        if (server == null) {
            return;
        }
        ServerLevel arena = server.getLevel(TRIAL_DIMENSION);
        if (arena == null) {
            return;
        }
        ensureArenaChunksLoaded(arena);
        if (activeTrial != null) {
            removeBoss(server, activeTrial.bossId());
        }
        purgeStaleBosses(server);
        // 停服流程到此结束本场会话；避免随后 ServerStoppedEvent 再次尝试
        // 在已关闭的区块系统中按 UUID 加载/移除实体。
        pendingStart = null;
        activeTrial = null;
        onGate.clear();
        staleBossPurgeTicks = 0;
        SkillGate.clearAllTrials();
    }
}
