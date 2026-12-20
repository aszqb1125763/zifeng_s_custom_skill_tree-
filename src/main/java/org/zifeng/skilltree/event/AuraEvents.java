package org.zifeng.skilltree.event;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.bus.api.SubscribeEvent;
import org.zifeng.skilltree.combat.FinalCombat;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.data.PlayerSkillSavedData;
import org.zifeng.skilltree.skill.SkillEffects;
import org.zifeng.skilltree.skill.Skills;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 杀戮光环（AURA，独立系统，不受属性加成，由 SkillTreeMod 手动注册）：
 * <ul>
 *   <li>视觉：客户端纯渲染淡红圆环（AuraRingRenderer，零实体零剑模型）</li>
 *   <li>范围伤害：360° 球形范围（玩家为中心）内全部有效目标逐个造成伤害（参考 ProjectE attackAOE + Draconic dealAOEDamage）</li>
 *   <li>治愈光环：每级每秒治疗周围友好生物</li>
 *   <li>时之环·时间停止：锁定开启时的世界时间——用原版 gamerule advance_time（1.21.1 时代名 doDaylightCycle）停止时间流动
 *       （性能最优，平时零开销），仅在被睡觉//time 命令破坏时用时钟管理器纠正回锁定值；
 *       全部玩家关闭/登出后恢复 advance_time=true</li>
 *   <li>晴空环：锁定天气为晴天——用原版 gamerule advance_weather（旧名 doWeatherCycle）停止天气循环，
 *       仅在被 /weather 命令破坏时纠正回晴天；全部玩家关闭/登出后恢复 advance_weather=true</li>
 * </ul>
 */
public class AuraEvents {

    /** 目标模式 */
    public static final int MODE_HOSTILE = 0;
    public static final int MODE_FRIENDLY = 1;
    public static final int MODE_ALL = 2;

    // ============ 时之环/晴空环全局锁定状态（原版 gamerule 机制，多玩家共享） ============
    /** 玩家 UUID → 当前是否开启时之环（状态 diff 用） */
    private static final Map<UUID, Boolean> timeLockState = new HashMap<>();
    /** 当前开启时之环的玩家数（最后一个关闭时恢复 gamerule） */
    private static int timeLockCount = 0;
    /** 锁定的世界时间（一天内 0~23999；最后激活者开启时记录，-1 = 未锁定） */
    private static long lockedDayTime = -1;
    /** 玩家 UUID → 当前是否开启晴空环（状态 diff 用） */
    private static final Map<UUID, Boolean> weatherLockState = new HashMap<>();
    /** 当前开启晴空环的玩家数（最后一个关闭时恢复 gamerule） */
    private static int weatherLockCount = 0;
    /** 玩家 UUID → 晴空环天气模式（0=晴 1=雨 2=雷暴；2026-08-27：晴空环升级为可切换天气） */
    private static final Map<UUID, Integer> weatherModeByPlayer = new HashMap<>();
    /** 全局当前锁定天气模式（最后切换者生效；0=晴 1=雨 2=雷暴） */
    private static volatile int currentWeatherMode = 0;
    /** 最后激活时之环的玩家（2026-09-14「谁最后激活谁生效」：锁定时间点以他开启时的世界时间为准） */
    private static UUID lastTimeActivator = null;
    /** 最后激活/切换晴空环的玩家（2026-09-14「谁最后激活谁生效」：天气模式以他的选择为准） */
    private static UUID lastWeatherActivator = null;

    // ============ 寰宇法则：OP 权限门槛（2026-09-14） ============

    /**
     * 寰宇法则（时之环/晴空环/无限回路）是否允许该玩家激活/开启。
     *
     * <p><b>为什么要 OP</b>：这三个技能改的是<b>服务器全局状态</b>（gamerule 时间/天气、AE2 全局频道模式），
     * 会同时影响所有玩家。开放给普通玩家会互相顶掉、无法收拾，故限定为 OP。
     *
     * <p>⚠️ <b>单人世界</b>：开启"允许作弊"时玩家自动获得 OP（权限等级 4），
     * 因此下面的等级 2 判定为 true —— 单人作弊模式天然放行，无需特殊判断。
     *
     * <p>⚠️ 26.1.2：旧的 {@code Entity#hasPermissions(int)} 已删除，权限改为
     * {@code ServerPlayer#permissions()} 返回的 {@code PermissionSet}，用
     * {@code Permissions.COMMANDS_GAMEMASTER}（= PermissionLevel.GAMEMASTERS，数值 2）判定，
     * 与旧 {@code hasPermissions(2)} 完全等价（LevelBasedPermissionSet 只比较等级高低）。
     */
    public static boolean canUseGlobalRule(ServerPlayer player) {
        return player != null && player.permissions()
                .hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    /** 无 OP 权限提示（红字） */
    public static void sendGlobalNeedOpMessage(ServerPlayer player, String skillId) {
        if (player == null) {
            return;
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "chat.zifeng_s_custom_skill_tree.global_need_op",
                        Skills.getDisplayNameComponent(skillId))
                .withColor(0xFFFF5555));
    }

    /** 提示：寰宇法则已激活（私发给激活者） */
    private static void notifyGlobalActivated(ServerPlayer player, String skillId) {
        if (player == null) {
            return;
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                "chat.zifeng_s_custom_skill_tree.global_activated",
                Skills.getDisplayNameComponent(skillId),
                player.getDisplayName()));
    }

    /** 提示：告知被顶掉的玩家（"谁最后激活谁生效"；已被顶掉者离线则不打扰） */
    private static void notifyGlobalOverridden(ServerPlayer actor, UUID victimId, String skillId) {
        if (actor == null || victimId == null || victimId.equals(actor.getUUID())) {
            return;
        }
        // ⚠️ 26.1.2：Entity#getServer() 已删除（服务端引用统一从 level 取）
        MinecraftServer server = actor.level() != null ? actor.level().getServer() : null;
        ServerPlayer victim = server != null ? server.getPlayerList().getPlayer(victimId) : null;
        if (victim == null) {
            return;
        }
        victim.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "chat.zifeng_s_custom_skill_tree.global_overridden",
                        Skills.getDisplayNameComponent(skillId),
                        actor.getDisplayName())
                .withColor(0xFFFFFF55));
    }

    /** 玩家切换晴空环天气模式（WeatherModeC2SPacket 调用） */
    public static void setPlayerWeatherMode(ServerPlayer player, int mode) {
        weatherModeByPlayer.put(player.getUUID(), Math.max(0, Math.min(2, mode)));
        currentWeatherMode = Math.max(0, Math.min(2, mode));
        // 2026-09-14「谁最后激活谁生效」：记录最后切换者，并告知被顶掉的人
        UUID prevWeather = lastWeatherActivator;
        lastWeatherActivator = player.getUUID();
        notifyGlobalOverridden(player, prevWeather, Skills.AURA_WEATHER);
        // 事件驱动：标记全局状态变化 → tick 末合并推送（2026-08-28 架构升级，避免每次发包）
        org.zifeng.skilltree.GlobalStateSync.markDirty();
    }

    /** 服务器当前晴空环天气模式码（GlobalStateSync 推送用，2026-08-28） */
    public static int getCurrentWeatherMode() {
        return currentWeatherMode;
    }

    /**
     * 该玩家当前是否持有全局锁定状态（★ 2026-09-20 新增）。
     *
     * <p>供 {@link org.zifeng.skilltree.system.GlobalRuleModule#activeCondition} 做兜底唤醒判断：
     * 只要状态 map 里还有本玩家的条目，就必须让它继续 tick，否则锁定计数永远归不了零，
     * {@code doDaylightCycle}/{@code doWeatherCycle} 会全服永久卡死。
     */
    public static boolean hasGlobalLockFor(UUID id) {
        return id != null && (timeLockState.containsKey(id) || weatherLockState.containsKey(id));
    }

    /** 玩家登出/切换存档时清理锁定计数（防跨会话残留计数，导致 gamerule 永远锁死） */
    public static void onPlayerLogout(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        Boolean prev = timeLockState.remove(uuid);
        if (prev != null && prev) {
            timeLockCount = Math.max(0, timeLockCount - 1);
            if (timeLockCount == 0) {
                restoreTimeLock(player);
            }
            if (uuid.equals(lastTimeActivator)) {
                lastTimeActivator = null; // 最后激活者离线 → 清空（下次有人激活时重新记录）
            }
        }
        Boolean prevW = weatherLockState.remove(uuid);
        if (prevW != null && prevW) {
            weatherLockCount = Math.max(0, weatherLockCount - 1);
            if (weatherLockCount == 0) {
                restoreWeatherLock(player);
            }
        }
        weatherModeByPlayer.remove(uuid);
        // 2026-09-14「谁最后激活谁生效」：最后激活的晴空环玩家离线 → 清空记录
        if (uuid.equals(lastWeatherActivator)) {
            lastWeatherActivator = null;
        }
        // 清理光环攻击间隔 per-player 缓存（2026-08-24 多人修复：防 UUID 残留）
        cachedIntervalByPlayer.remove(uuid);
        cachedSpeedByPlayer.remove(uuid);
    }

    /**
     * Z-Link 门面迁移（2026-09-09）：原 onPlayerTick 中"时环/晴空环"部分抽为 tickGlobalLocks，
     * 由 system/GlobalRuleModule 调度调用（学了时环/晴空环任一才唤醒）。逻辑一字未改。
     * ⚠️ auraAttack/auraHeal/auraXp 已由各自 Module 调度，此处不再处理。
     */
    public static void tickGlobalLocks(ServerPlayer player, PlayerSkillRecord record) {
        if (player == null || record == null) {
            return;
        }
        // 时之环/晴空环：不依赖光环总开关（独立的时间/天气锁定，与攻击光环无关），
        // 只要学了 + 技能开关开启就生效（修复整合包中不开总开关时不生效的问题）
        boolean timeOn = record.getLearnedPoints(Skills.AURA_TIME) > 0 && record.isEnabled(Skills.AURA_TIME);
        updateTimeLock(player, timeOn);
        // ⚠️ 2026-08-28 性能：enforce 每 5 tick 检查一次（gamerule 读取/比较是每玩家每 tick 开销；与 1.20.1 对齐）
        if (timeOn && player.tickCount % 5 == 0) {
            enforceTimeLock(player);
        }
        // 晴空环：同理
        boolean weatherOn = record.getLearnedPoints(Skills.AURA_WEATHER) > 0 && record.isEnabled(Skills.AURA_WEATHER);
        updateWeatherLock(player, weatherOn);
        if (weatherOn && player.tickCount % 5 == 0) {
            enforceWeatherLock(player);
        }
    }

    // ============ 时之环：锁定世界时间为开启瞬间的值（原版 gamerule advance_time=false 机制） ============

    /** 状态 diff：计数开启玩家数；最后一个关闭时恢复 advance_time=true */
    private static void updateTimeLock(ServerPlayer player, boolean on) {
        // 2026-08-27 性能：先读后写——状态未变时连 put 都省掉（每 tick 调用的热路径）
        Boolean prev = timeLockState.get(player.getUUID());
        if (prev != null && prev == on) {
            return; // 状态未变，零开销
        }
        timeLockState.put(player.getUUID(), on);
        if (on) {
            // 2026-09-14「谁最后激活谁生效」：不再只在"第一个开启"时记录 ——
            // 每次有玩家 off→on 都重新记录锁定时间点 = 最后激活者开启时的世界时间。
            if (player.level() != null) {
                // ⚠️ 26.1.2：ServerLevel.getDayTime() 已删除，改用世界时钟（Level#getOverworldClockTime，语义同旧 getDayTime）
                lockedDayTime = Math.floorMod(player.level().getOverworldClockTime(), 24000L);
            }
            UUID prevActivator = lastTimeActivator;
            lastTimeActivator = player.getUUID();
            timeLockCount++;
            notifyGlobalActivated(player, Skills.AURA_TIME);
            notifyGlobalOverridden(player, prevActivator, Skills.AURA_TIME);
        } else {
            timeLockCount = Math.max(0, timeLockCount - 1);
            if (timeLockCount == 0) {
                lockedDayTime = -1;
                restoreTimeLock(player); // 全部关闭：恢复时间自然流动
            }
        }
        // 事件驱动：时之环开关实际变化 → 标记全局状态变化（tick 末合并推送）
        org.zifeng.skilltree.GlobalStateSync.markDirty();
    }

    /** 锁定期间每 tick 确保：advance_time=false + 时间=锁定值（仅被睡觉//time 破坏时才纠正，平时只读零开销） */
    private static void enforceTimeLock(ServerPlayer player) {
        MinecraftServer server = player.level() != null ? player.level().getServer() : null;
        if (server == null) {
            return;
        }
        ServerLevel overworld = server.overworld();
        // ⚠️ 26.1.2 游戏规则 API 大改：
        //   · doDaylightCycle 更名为 advance_time → GameRules.ADVANCE_TIME
        //   · GameRule 不再是"就地可变对象"：读用 rules.get(rule)，写用 rules.set(rule, value, server)
        //     （旧写法 getRule(...).get()/.set(...) 已不存在）
        //   游戏规则现在全局唯一：ServerLevel.getGameRules() 即 server.getGameRules()
        var rules = overworld.getGameRules();
        if (rules.get(GameRules.ADVANCE_TIME)) {
            rules.set(GameRules.ADVANCE_TIME, false, server);
        }
        // 时间校正到锁定值（保持天数不变；睡觉跳天//time 命令破坏后才纠正，平时比较一次就过）
        if (lockedDayTime < 0) {
            return; // 未锁定（理论上不会到这，防御）
        }
        // ⚠️ 26.1.2：世界时间改由时钟管理器（ServerClockManager + WorldClock）承载，
        //   ServerLevel.getDayTime/setDayTime 已删除：
        //   读 = Level#getOverworldClockTime()；写 = clockManager().setTotalTicks(主世界时钟, 值)
        //   （与 /time set 命令走同一条官方路径，TimeCommand#setTotalTicks）
        var overworldClock = overworld.registryAccess()
                .get(net.minecraft.world.clock.WorldClocks.OVERWORLD).orElse(null);
        if (overworldClock == null) {
            return; // 注册表未就绪（理论上不会到这，防御）
        }
        var clockManager = server.clockManager();
        long dayTime = clockManager.getTotalTicks(overworldClock);
        long inDay = Math.floorMod(dayTime, 24000L);
        if (inDay != lockedDayTime) {
            clockManager.setTotalTicks(overworldClock, dayTime + (lockedDayTime - inDay));
        }
    }

    /** 恢复时间自然流动（advance_time=true）；⚠️ 登出瞬间 serverLevel 可能 null，统一从 level 取服务端并兜底 */
    private static void restoreTimeLock(ServerPlayer player) {
        MinecraftServer server = player.level() != null ? player.level().getServer() : null;
        if (server == null) {
            return;
        }
        server.overworld().getGameRules().set(GameRules.ADVANCE_TIME, true, server);
    }

    // ============ 晴空环：锁定晴天（原版 gamerule advance_weather=false 机制，旧名 doWeatherCycle） ============

    /** 状态 diff：计数开启玩家数；最后一个关闭时恢复 advance_weather=true */
    private static void updateWeatherLock(ServerPlayer player, boolean on) {
        // 2026-08-27 性能：先读后写——状态未变时连 put 都省掉（每 tick 调用的热路径）
        Boolean prev = weatherLockState.get(player.getUUID());
        if (prev != null && prev == on) {
            return; // 状态未变，零开销
        }
        weatherLockState.put(player.getUUID(), on);
        if (on) {
            weatherLockCount++;
        } else {
            weatherLockCount = Math.max(0, weatherLockCount - 1);
            if (weatherLockCount == 0) {
                restoreWeatherLock(player); // 全部关闭：恢复天气自然循环
            }
        }
        // 事件驱动：晴空环开关实际变化 → 标记全局状态变化（tick 末合并推送）
        org.zifeng.skilltree.GlobalStateSync.markDirty();
    }

    /** 锁定期间每 tick 确保：advance_weather=false + 锁定玩家选择的天气模式（仅被 /weather 命令破坏时才纠正） */
    private static void enforceWeatherLock(ServerPlayer player) {
        MinecraftServer server = player.level() != null ? player.level().getServer() : null;
        if (server == null) {
            return;
        }
        ServerLevel overworld = server.overworld();
        // ⚠️ 26.1.2：doWeatherCycle → GameRules.ADVANCE_WEATHER；读写改为 rules.get/set（见 enforceTimeLock 注释）
        var rules = overworld.getGameRules();
        if (rules.get(GameRules.ADVANCE_WEATHER)) {
            rules.set(GameRules.ADVANCE_WEATHER, false, server);
        }
        // 按全局当前天气模式纠正（拉满 20 分钟倒计时，advance_weather=false 期间不递减）
        boolean wantRain = currentWeatherMode == 1 || currentWeatherMode == 2;
        boolean wantThunder = currentWeatherMode == 2;
        if (overworld.isRaining() != wantRain || overworld.isThundering() != wantThunder) {
            // ⚠️ 26.1.2：setWeatherParameters 从 ServerLevel 上移到 MinecraftServer（天气数据存在服务端全局），语义不变
            server.setWeatherParameters(24000, 0, wantRain, wantThunder);
        }
    }

    /** 恢复天气自然循环（advance_weather=true）；⚠️ 登出瞬间 serverLevel 可能 null，统一从 level 取服务端并兜底 */
    private static void restoreWeatherLock(ServerPlayer player) {
        MinecraftServer server = player.level() != null ? player.level().getServer() : null;
        if (server == null) {
            return;
        }
        server.overworld().getGameRules().set(GameRules.ADVANCE_WEATHER, true, server);
    }

    // ============ 自动攻击 ============

    /**
     * 攻击间隔 per-player 缓存（2026-08-13 起缓存，2026-08-24 多人修复）：
     * ⚠️ 原 static 单值缓存（cachedIntervalSpeed/cachedInterval）在多人服务器上不同玩家速度光环等级不同时
     *    互相踢缓存（每 tick 交替失效重算 Math.pow）→ 等价于没缓存。改为按玩家 UUID 缓存，登出清理。
     */
    private static final Map<UUID, Integer> cachedSpeedByPlayer = new HashMap<>();
    private static final Map<UUID, Integer> cachedIntervalByPlayer = new HashMap<>();

    /** 单轮光环攻击目标上限（2026-08-15 性能优化）：刷怪塔海量目标时每轮最多处理 N 个，防单轮全打卡顿 */
    private static final int MAX_AURA_TARGETS = 64;

    // ⚠️ 2026-09-09 Z-Link 门面迁移：光环方法改为 public，由 system/AuraXxxModule 调度调用；逻辑一字未改。
    public static void auraAttack(ServerPlayer player, PlayerSkillRecord record) {
        processPendingBlasts(player.level().getServer());
        // ⚠️ 2026-09-08 性能：未学 伤害光环/虚空之矛 的玩家最前 1-2 次 map 读早退（多数玩家未学，
        //    免去每 tick 的 interval 计算/缓存查询）。原 damageLevel<=0 && !voidSpear 兜底后移语义不变。
        if (record.getLearnedPoints(Skills.AURA_DAMAGE) <= 0
                && record.getLearnedPoints(Skills.AURA_VOID) <= 0) {
            return;
        }
        // ⚠️ 性能优化（2026-08-15）：间隔判断提到最前——大部分 tick 在此直接返回，
        //    后续所有开销（getLearnedPoints/isEnabled/扫描/伤害）只在触发 tick 执行。
        int interval = auraAttackInterval(player, record);
        // ⚠️ 2026-09-20 多人优化：原写法 `gameTime % interval` 中 interval 只由速度光环等级决定，
        //   而 gameTime 是维度级共享 —— **同等级的所有光环玩家会在完全相同的 tick 齐发**，
        //   造成周期性尖峰（每 interval tick 集体做 55 格球扫描 + 对最多 64 个目标逐个 hurt），
        //   其余 tick 全空。加实体 id 做错峰（本文件 auraHeal 早已用同一手法 `(gameTime + player.getId()) % 200`）。
        //   等价性：每个玩家的触发频率与间隔完全不变，只是相位不同；
        //   Java 负数取模的**整除性**不受影响（-10 % 10 == 0），玩家实体 id 为负也正确。
        if ((player.level().getGameTime() + player.getId()) % interval != 0) {
            return;
        }
        // —— 以下仅在触发 tick 执行 ——
        int damageLevel = record.getLearnedPoints(Skills.AURA_DAMAGE);
        // 虚空之矛：杀戮光环升级（2026-08-15 需求：开关分离——只跟随伤害光环开关）
        // 速度光环只加速攻击频率，不决定是否攻击；伤害光环关闭 → 光环完全停止（含虚空之矛）
        boolean voidSpear = record.getLearnedPoints(Skills.AURA_VOID) > 0
                && record.getLearnedPoints(Skills.AURA_DAMAGE) > 0
                && record.isEnabled(Skills.AURA_DAMAGE);
        // 杀戮光环·强化：学了才解锁混沌伤害/Boss混沌连击/破盾/守卫水晶特判（拆自光环本体的强化机制）
        boolean empower = record.getLearnedPoints(Skills.AURA_EMPOWER) > 0;
        if (damageLevel <= 0 && !voidSpear) {
            return;
        }
        // ⚠️ 2026-08-15 需求：伤害光环开关独立控制攻击——伤害关闭则完全停止（不再被速度光环带动）
        if (!record.isEnabled(Skills.AURA_DAMAGE)) {
            return;
        }
        // 伤害 = 玩家实际攻击伤害属性值（基础1 + 光环伤害每级+5%乘算 + 锋刃 + 增幅/全能精通百分比加成）
        float damage = (float) player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        // 2026-08-13 需求：每个光环独立目标模式（伤害光环用伤害自己的模式）
        int mode = record.getAuraTargetMode(Skills.AURA_DAMAGE);
        // 光环速度升级额外获得【无视每帧伤害】：学了速度光环且开启 → 每次攻击无视目标受击无敌帧（原版生物受伤后 1 秒内免疫，限制高频攻击）
        boolean ignoreIFrames = record.getLearnedPoints(Skills.AURA_SPEED) > 0 && record.isEnabled(Skills.AURA_SPEED);

        // 范围伤害：360° 球形（玩家为中心），固定半径 Config 可调；xyz 三轴全半径（不再压缩 Y）
        // 参考 ProjectE attackAOE（玩家自身为中心全向范围 + 谓词过滤敌友）
        // ⚠️ 虚空之矛：学了虚空之矛 → 光环攻击半径放大到 50 格（Config 可调，参考虚空之矛模组范围秒杀）
        double radius = voidSpear
                ? org.zifeng.skilltree.Config.VOID_AURA_RADIUS.get()
                : org.zifeng.skilltree.Config.AURA_ATTACK_RADIUS.get();
        // 性能优化（大型整合包 mspt）：主扫描用 LivingEntity.class（物品/经验球/箭/矿车等非攻击目标不进遍历，
        // 大整合包实体多时可减 50-80% 遍历量）；DE 守卫水晶（非 LivingEntity）用独立小查询补上。
        var box = player.getBoundingBox().inflate(radius, radius, radius);
        // ⚠️ 2026-09-08 防护选区（全服向）：区域内生物不判定为目标、直接跳过（含虚空秒杀等绕伤害
        //    事件的直杀也不触发——根本不进目标列表）。防护者列表触发 tick 只算一次。
        ServerLevel serverLevel0 = player.level();
        java.util.List<PlayerSkillRecord> protectors = serverLevel0 != null
                ? ZoneSkillEvents.protectorsCached(serverLevel0) : java.util.Collections.emptyList();
        String dim = player.level().dimension().identifier().toString();
        List<Entity> targets = new java.util.ArrayList<>();
        targets.addAll(player.level().getEntitiesOfClass(LivingEntity.class, box,
                target -> isTargetValid(player, target, mode)
                        && !ZoneSkillEvents.inAnyProtectOf(protectors, dim, target)));
        // DE 守卫水晶特判：GuardianCrystalEntity 直接继承 Entity（非 LivingEntity），单独扫一次补进目标
        if (empower) { // 只有学了光环·强化（能打水晶）才扫
            targets.addAll(player.level().getEntitiesOfClass(Entity.class, box,
                    target -> isDraconicCrystal(target) && isTargetValid(player, target, mode)
                            && !ZoneSkillEvents.inAnyProtectOf(protectors, dim, target)));
        }
        if (targets.isEmpty()) {
            return;
        }
        ServerLevel serverLevel = player.level();
        if (serverLevel == null) {
            return;
        }
        // ⚠️ 性能优化（2026-08-15）：单轮目标上限——刷怪塔海量目标时，一轮全打上百目标（每个 hurt 全链路结算）
        //    会卡死服务器。限制每轮最多处理 MAX_AURA_TARGETS 个，超出的下轮继续（视觉上仍是持续清怪）。
        if (targets.size() > MAX_AURA_TARGETS) {
            targets.subList(MAX_AURA_TARGETS, targets.size()).clear();
        }
        // 手持武器（主手）：光环伤害附带该武器全部附魔（锋利/亡灵杀手/节肢杀手/火焰附加/冰霜之刃等，伤害与效果全部生效）
        ItemStack weapon = player.getMainHandItem();
        // ★ 2026-10-21 攻击方式 = 飞剑驱动 + 多目标锁定（间距 > 15 格各一把，最多 8 把）
        //   ⚠️ 26.1.2 不用实体（新存档 API 改动大）：改为「按飞行时间调度延迟结算」，
        //   延迟 = 距离 / 1.8 格每 tick，与客户端飞剑动画时长一致。
        // ★ 冲击波半径（10 格）内不派第二把剑
        final double minSepSqr = 10.0 * 10.0;
        final java.util.List<Entity> sorted = new java.util.ArrayList<>(targets);
        sorted.sort(java.util.Comparator.comparingDouble(t -> t.distanceToSqr(player)));
        final java.util.List<Entity> picked = new java.util.ArrayList<>();
        for (Entity candidate : sorted) {
            if (picked.size() >= org.zifeng.skilltree.network.AuraSwordLaunchS2CPacket.MAX_SWORDS) {
                break;
            }
            boolean farEnough = true;
            for (Entity chosen : picked) {
                if (chosen.distanceToSqr(candidate) <= minSepSqr) {
                    farEnough = false;
                    break;
                }
            }
            if (farEnough) {
                picked.add(candidate);
            }
        }
        final var server = serverLevel.getServer();
        // ★ 2026-10-22 用户要求：默认 1 把，速度光环等级越高【同时发射的飞剑越多】
        final int speedLevel = record.getLearnedPoints(Skills.AURA_SPEED);
        // ★ 2026-10-22：多把同时发射 = max(目标数, 1+速度等级)，封顶 8
        // ★ 一把剑只锁一个目标 —— 数量 = 选中目标数（≤8）
        final int swordCount = Math.min(8, picked.size());
        final float swordSpeed = 1.0f;
        for (int i = 0; i < swordCount; i++) {
            final Entity target = picked.get(i);
            // ★ 2026-10-22 用户要求：出剑位置改到玩家脑袋两侧（左右交替）
            final float yawRad = (float) Math.toRadians(player.getYRot());
            final net.minecraft.world.phys.Vec3 rightDir =
                    new net.minecraft.world.phys.Vec3(Math.cos(yawRad), 0.0, Math.sin(yawRad));
            // ★ 2026-10-22 用户要求：从脑袋两侧飞出（更靠两侧 + 稍微后移），不挡视线
            final double side = (i % 2 == 0) ? 0.62 : -0.62;
            final net.minecraft.world.phys.Vec3 fwdDir =
                    new net.minecraft.world.phys.Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
            final net.minecraft.world.phys.Vec3 startPos = new net.minecraft.world.phys.Vec3(
                    player.getX(), player.getY() + player.getEyeHeight() + 0.05, player.getZ())
                    .add(rightDir.scale(side))
                    .add(fwdDir.scale(-0.25));
            final net.minecraft.world.phys.Vec3 center =
                    target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
            org.zifeng.skilltree.network.AuraSwordLaunchS2CPacket.sendNear(serverLevel, startPos, center, swordSpeed);
            final int delay = Math.max(2, Math.min(40,
                    (int) Math.round(startPos.distanceTo(center) / (0.85 * swordSpeed))));
            final int blastMode = mode;
            final float blastDamage = damage;
            final boolean blastVoid = voidSpear;
            final boolean blastEmpower = empower;
            final boolean blastIframes = ignoreIFrames;
            if (server != null) {
                // 26.1.2 没有 MinecraftServer.tell：用自维护队列 + 每 tick 处理
                PENDING_BLASTS.add(new PendingBlast(server.getTickCount() + delay, () -> {
                    org.zifeng.skilltree.network.AuraBurstS2CPacket.sendNear(serverLevel, center);
                    blastSphere(player, serverLevel, center, blastMode,
                            blastDamage, blastVoid, blastEmpower, blastIframes);
                }));
            }
        }
    }

    /** 延迟结算队列（26.1.2 无 TickTask） */
    private record PendingBlast(long executeAtTick, Runnable action) {
    }

    private static final java.util.List<PendingBlast> PENDING_BLASTS = new java.util.ArrayList<>();

    /** 每 tick 处理到期的飞剑爆炸（在 auraAttack 开头调用） */
    public static void processPendingBlasts(net.minecraft.server.MinecraftServer server) {
        if (server == null || PENDING_BLASTS.isEmpty()) {
            return;
        }
        final long now = server.getTickCount();
        // 先把到期的动作移出队列，再执行动作。blastSphere 击杀目标后会追加
        // “延迟搬运掉落物”的 PendingBlast；若在 removeIf 回调里直接执行动作，
        // 会在遍历 ArrayList 时再次 add，触发 ConcurrentModificationException。
        final java.util.List<PendingBlast> due = new java.util.ArrayList<>();
        final java.util.Iterator<PendingBlast> iterator = PENDING_BLASTS.iterator();
        while (iterator.hasNext()) {
            final PendingBlast pending = iterator.next();
            if (pending.executeAtTick() <= now) {
                iterator.remove();
                due.add(pending);
            }
        }
        for (final PendingBlast pending : due) {
            pending.action().run();
        }
    }

    /** 飞剑命中点的球形秒杀半径（格） */
    public static final double BLAST_RADIUS = 10.0;

    public static void blastSphere(ServerPlayer player, ServerLevel level,
                                   net.minecraft.world.phys.Vec3 center, int mode) {
        blastSphere(player, level, center, mode, 0.0f, false, false, false);
    }

    public static void blastSphere(ServerPlayer player, ServerLevel level,
                                   net.minecraft.world.phys.Vec3 center, int mode,
                                   float damage, boolean voidSpear, boolean empower, boolean ignoreIFrames) {
        if (player == null || level == null || !player.isAlive()) {
            return;
        }
        final double r = BLAST_RADIUS;
        final net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(
                center.x - r, center.y - r, center.z - r,
                center.x + r, center.y + r, center.z + r);
        final double r2 = r * r;
        final java.util.List<LivingEntity> victims = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.distanceToSqr(center) <= r2 && isTargetValid(player, e, mode));
        // 记录本次爆炸【击杀】的生物位置（只搬它们的掉落物）
        final java.util.List<net.minecraft.world.phys.Vec3> killedAt = new java.util.ArrayList<>();
        if (damage > 0.0f) {
            final ItemStack weapon = player.getMainHandItem();
            for (LivingEntity victim : victims) {
                if (victim.isAlive()) {
                    final net.minecraft.world.phys.Vec3 pos = victim.position();
                    dealAuraDamageToOne(player, level, victim, damage, voidSpear, empower, ignoreIFrames, weapon);
                    if (!victim.isAlive()) {
                        killedAt.add(pos);
                    }
                }
            }
        } else if (voidSpear && FinalCombat.isFinalAttack(getRecord(player))) {
            for (LivingEntity victim : victims) {
                if (victim.isAlive()) {
                    final net.minecraft.world.phys.Vec3 pos = victim.position();
                    voidSpearKill(level, player, victim);
                    if (!victim.isAlive()) {
                        killedAt.add(pos);
                    }
                }
            }
        }
        // ★ 2026-10-22：只搬【本次击杀】的掉落物到玩家脚下（延迟 2 tick，只搬一次）
        if (!killedAt.isEmpty()) {
            final var srv = level.getServer();
            if (srv != null) {
                PENDING_BLASTS.add(new PendingBlast(srv.getTickCount() + 2,
                        () -> transferDropsToPlayer(level, player, killedAt)));
            }
        }
    }

    /** 把玩家周围 radius 格内的掉落物一次性搬到玩家脚下（2026-10-22） */
    private static void transferDropsToPlayer(ServerLevel level, ServerPlayer player,
                                              java.util.List<net.minecraft.world.phys.Vec3> killedAt) {
        if (level == null || player == null || !player.isAlive() || killedAt.isEmpty()) {
            return;
        }
        final java.util.Set<java.util.UUID> done = new java.util.HashSet<>();
        for (net.minecraft.world.phys.Vec3 pos : killedAt) {
            final net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(
                    pos.x - 2.0, pos.y - 2.0, pos.z - 2.0,
                    pos.x + 2.0, pos.y + 2.5, pos.z + 2.0);
            for (net.minecraft.world.entity.item.ItemEntity drop :
                    level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box)) {
                if (drop.isAlive() && !drop.isRemoved() && done.add(drop.getUUID())) {
                    drop.setPos(player.getX(), player.getY() + 0.3, player.getZ());
                    drop.setDeltaMovement(0.0, 0.0, 0.0);
                }
            }
        }
    }

    /**
     * 光环攻击间隔（tick）：速度光环等级越低间隔越大；per-player 缓存 speedLevel 复用（2026-09-08 抽取，供选区攻击同款频率）。
     */
    static int auraAttackInterval(ServerPlayer player, PlayerSkillRecord record) {
        int speedLevel = record.isEnabled(Skills.AURA_SPEED) ? record.getActiveLevel(Skills.AURA_SPEED) : 0;
        UUID playerId = player.getUUID();
        Integer cachedSpeed = cachedSpeedByPlayer.get(playerId);
        Integer intervalObj = cachedIntervalByPlayer.get(playerId);
        if (cachedSpeed != null && cachedSpeed == speedLevel && intervalObj != null) {
            return intervalObj;
        }
        int baseInterval = org.zifeng.skilltree.Config.AURA_BASE_INTERVAL_TICKS.get();
        double reduction = org.zifeng.skilltree.Config.AURA_SPEED_INTERVAL_REDUCTION.get();
        int interval = Math.max(10, (int) Math.round(baseInterval * Math.pow(1 - reduction, speedLevel)));
        cachedSpeedByPlayer.put(playerId, speedLevel);
        cachedIntervalByPlayer.put(playerId, interval);
        return interval;
    }

    /**
     * 杀戮光环攻击参数（选区攻击复用同款伤害链/开关语义，2026-09-08）：
     * @return {damage, voidSpear, empower, ignoreIFrames} 由调用方按序解构使用。
     */
    static float[] auraAttackParams(ServerPlayer player, PlayerSkillRecord record) {
        float damage = (float) player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        boolean voidSpear = record.getLearnedPoints(Skills.AURA_VOID) > 0
                && record.getLearnedPoints(Skills.AURA_DAMAGE) > 0
                && record.isEnabled(Skills.AURA_DAMAGE);
        boolean empower = record.getLearnedPoints(Skills.AURA_EMPOWER) > 0;
        boolean ignoreIFrames = record.getLearnedPoints(Skills.AURA_SPEED) > 0 && record.isEnabled(Skills.AURA_SPEED);
        return new float[]{damage, voidSpear ? 1 : 0, empower ? 1 : 0, ignoreIFrames ? 1 : 0};
    }

    /**
     * 对单个目标执行完整杀戮光环伤害链（2026-09-08 从 auraAttack 抽取，供选区攻击复用同款伤害/频率逻辑）：
     * 破盾 → DE 水晶混沌连击 → 虚空秒杀 → 附魔加成 → Boss 混沌处理 → 普通 hurt + 附魔命中效果 + 混沌附加。
     */
    public static void dealAuraDamageToOne(ServerPlayer player, ServerLevel serverLevel, Entity targetEntity,
                                    float damage, boolean voidSpear, boolean empower, boolean ignoreIFrames, ItemStack weapon) {
        // 破盾（光环·强化）：目标举盾格挡 → 解除格挡 + 盾牌冷却（参考 Draconic 穿透箭破盾逻辑）
        // ⚠️ 26.1.2：Player#disableShield() 已删除（格挡彻底数据驱动，盾牌=带 BLOCKS_ATTACKS 组件的物品）。
        //    官方替代写法（Player#blockUsingItem 内部也是这么做的）：
        //    取出正在格挡的物品 → 用它的 BlocksAttacks 组件调用 disable(level, user, 秒数, 物品)。
        //    5.0F = 原版斧破盾时长；盾牌 BlocksAttacks 的 disableCooldownScale=1.0（Items.java:1867），
        //    故 5.0F → 100 tick，与旧版 disableShield() 的固定 100 tick 冷却完全一致；
        //    且只对「带 BLOCKS_ATTACKS 的物品」生效，比旧版 instanceof ShieldItem 更通用。
        if (empower && targetEntity instanceof Player p && p.isBlocking()) {
            ItemStack blockingWith = p.getItemBlockingWith();
            var blocksAttacks = blockingWith != null
                    ? blockingWith.get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS) : null;
            if (blocksAttacks != null) {
                blocksAttacks.disable(serverLevel, p, 5.0F, blockingWith);
            }
        }
        // DE 守卫水晶特判（光环·强化）：GuardianCrystalEntity 是 Entity 不是 LivingEntity，
        // 普通伤害完全免疫（getCrystalDamageModifier 返回 0），必须用混沌伤害源（chaotic 标签）攻击。
        // ⚠️ 连击削盾：DE 守卫有单次伤害上限（500）+ hitCooldown 保护（伤害 < 上次×1.1 会被忽略），
        //    用多次递增伤害（×1.15）绕过保护，一次光环攻击累计打出大量伤害。
        if (empower && isDraconicCrystal(targetEntity)) {
            DamageSource chaosSource = buildChaosSource(serverLevel, player);
            if (chaosSource != null) {
                float base = Math.max(5000.0F, damage * 400.0F);
                for (int i = 0; i < 30; i++) {
                    targetEntity.hurt(chaosSource, base * (float) Math.pow(1.15, i));
                }
                // 粒子已删除（2026-08-15 测试：排查粒子是否导致卡顿）
            }
            return; // 水晶不参与 LivingEntity 逻辑
        }
        if (!(targetEntity instanceof LivingEntity target)) {
            return; // 其他非 LivingEntity 实体（如物品/箭）跳过
        }
        // 目标 2：虚空秒杀/处决不是“点亮即秒杀”，仅当真·秒杀全部门槛满足时生效。
        boolean canVoidKill = voidSpear && FinalCombat.isFinalAttack(getRecord(player));
        // 虚空之矛秒杀（参考虚空之矛 damageLoop + forceFinish）：对普通生物直接绝对秒杀（1 亿×循环+兜底强杀）
        //   · 普通怪：混沌伤害源秒杀（3 次 hurt + forceFinish），伤害挂 Boss 判定（chaotic 标签）
        //   · Boss/DE 守卫：混沌秒杀优先（混沌伤害源可穿透 Boss 免疫），未击杀再走混沌连击削盾兜底
        if (canVoidKill && !isBossEntity(target)) {
            voidSpearKill(serverLevel, player, target);
            return;
        }
        // 无视无敌帧：每次攻击前清空目标受击无敌帧，保证每 tick 攻击都真实造成伤害（光环速度升级效果）
        if (ignoreIFrames) {
            target.invulnerableTime = 0;
        }
        float healthBefore = target.getHealth();
        DamageSource source = player.damageSources().playerAttack(player);
        // 附魔加成：modifyDamage 把武器附魔的伤害增幅算入本次光环攻击（锋利/亡灵/节肢等）
        float finalDamage = weapon.isEmpty() ? damage
                : EnchantmentHelper.modifyDamage(serverLevel, weapon, target, source, damage);
        // Boss 分支（2026-08-15 需求：虚空之矛伤害挂 Boss 判定）：
        //   · 学了虚空之矛 → 先用混沌伤害源对 Boss 尝试虚空秒杀（混沌秒杀挂 Boss 判定，可穿透 Boss 护盾/免疫）
        //   · 未学虚空之矛 或 混沌秒杀未击杀（DE 守卫水晶护盾格挡）→ 降级混沌连击削盾
        if (isBossEntity(target)) {
            DamageSource chaosSource = buildChaosSource(serverLevel, player);
            if (chaosSource != null) {
                if (canVoidKill) {
                    // 虚空之矛混沌秒杀 Boss：3 次混沌伤害（1 亿）→ 未死再 forceFinish
                    voidSpearKill(serverLevel, player, target);
                    if (!target.isAlive()) {
                        return; // 秒杀成功
                    }
                    // 未击杀（DE 守卫水晶护盾格挡）：继续走混沌连击
                }
                // 混沌连击削盾（正常伤害通道，empower 才触发；无 empower 不削盾）
                if (empower) {
                    float base = Math.max(5000.0F, finalDamage * 400.0F);
                    for (int i = 0; i < 30; i++) {
                        target.hurt(chaosSource, base * (float) Math.pow(1.15, i));
                    }
                    // 无视水晶护盾直击：DE 混沌守卫在水晶存活时 hurt 会被 onGuardianAttacked 完全格挡，
                    // 用反射调用 protected attackDragonFrom 绕过格挡直接扣血（不依赖 DE 编译，保留战斗节奏）
                    if (isDraconicGuardian(target)) {
                        attackDragonDirect(target, chaosSource, base * 2.0F);
                    }
                    // 粒子已删除（2026-08-15 测试）
                    return; // 学了【光环·强化】：混沌连击已结算，跳过普通伤害
                }
                // ★ 2026-10-21 修复：没学强化时不 return，落到普通伤害通道
            }
        }
        // ⚠️ 26.1.2：Entity#hurt 的返回值已删除（现为 void），需要「是否真的造成伤害」用 hurtOrSimulate
        if (target.hurtOrSimulate(source, finalDamage)) {
            // 触发武器附魔的命中效果（火焰附加点燃、冰霜之刃减速等）
            if (!weapon.isEmpty()) {
                EnchantmentHelper.doPostAttackEffectsWithItemSource(serverLevel, target, source, weapon);
            }
            // 混沌伤害（光环·强化）：光环攻击附带无视护甲的真实伤害（参考龙之研究混沌武器——混沌能量无视护甲/无敌帧）
            // 比例 Config 可调（默认主伤害的 20%），独立于护甲/减伤结算
            double chaosRatio = org.zifeng.skilltree.Config.AURA_CHAOS_DAMAGE_RATIO.get();
            if (empower && chaosRatio > 0) {
                float chaosDamage = Math.max(1.0F, finalDamage * (float) chaosRatio);
                // 目标 2：附加混沌伤害改用混沌源（本模组 chaos_damage = 真伤标签；
                // 若装了 DE 也可能为 chaos_implosion），让真伤支线对它生效。无可用混沌源时回退法术。
                DamageSource chaosSource = buildChaosSource(serverLevel, player);
                target.hurt(chaosSource != null ? chaosSource
                        : player.damageSources().indirectMagic(player, player), chaosDamage);
                // 混沌能量粒子已删除（2026-08-15 测试）
            }
            // 伤害指示粒子已删除（2026-08-15 测试：排查粒子是否导致卡顿）
            float damageDealt = healthBefore - target.getHealth();
        }
    }

    /** 目标有效性判定（2026-09-08 放开为包可见，供 ZoneSkillEvents 选区攻击复用同款敌我过滤） */
    static boolean isTargetValid(ServerPlayer player, Entity target, int mode) {
        if (target == player || !target.isAlive() || target.isInvulnerable()) {
            return false;
        }
        // DE 守卫水晶：非 LivingEntity（直接继承 Entity），但必须作为敌对目标（否则打不到水晶）
        if (isDraconicCrystal(target)) {
            return mode != MODE_FRIENDLY; // 敌对/所有模式可攻击，友好模式不打
        }
        if (!(target instanceof LivingEntity living)) {
            return false; // 其他非 LivingEntity 实体（物品/箭等）不是攻击目标
        }
        if (living.isDeadOrDying()) {
            return false;
        }
        // Enemy 接口覆盖面比 instanceof Monster 更广（ProjectE 最佳实践：所有敌对生物标记接口）
        boolean hostile = living instanceof Enemy;
        return switch (mode) {
            case MODE_HOSTILE -> hostile;
            case MODE_FRIENDLY -> !hostile;
            default -> true;
        };
    }

    /** DE 守卫水晶特判（已抽至 system/ZTargets 共享，2026-09-09；此处保留委托避免改调用点） */
    private static boolean isDraconicCrystal(Entity target) {
        return org.zifeng.skilltree.system.ZTargets.isDraconicCrystal(target);
    }

    /** DE 混沌守卫本体特判（已抽至 system/ZTargets 共享） */
    private static boolean isDraconicGuardian(LivingEntity target) {
        return org.zifeng.skilltree.system.ZTargets.isDraconicGuardian(target);
    }

    /** 反射缓存：DE 守卫的 protected attackDragonFrom(DamageSource, float) 方法 */
    private static java.lang.reflect.Method attackDragonFromMethod;

    /**
     * 无视水晶护盾直击 DE 混沌守卫：反射调用 protected attackDragonFrom（真正扣血通道）。
     * 守卫本体 hurt() → attackEntityPartFrom() 在水晶存活时被 onGuardianAttacked 格挡（返回 false）；
     * attackDragonFrom 绕过该格挡直接调用 super.hurt() 扣血。反射避免编译依赖 DE，失败静默降级。
     */
    private static void attackDragonDirect(LivingEntity target, DamageSource source, float amount) {
        try {
            Class<?> clazz = target.getClass();
            if (attackDragonFromMethod == null) {
                attackDragonFromMethod = clazz.getDeclaredMethod("attackDragonFrom", DamageSource.class, float.class);
                attackDragonFromMethod.setAccessible(true);
            }
            attackDragonFromMethod.invoke(target, source, amount);
        } catch (Exception ignored) {
            // 反射失败（类名变了/方法不存在）→ 静默降级，不影响其他逻辑
        }
    }

    /**
     * 构造混沌伤害源（可穿透 DE 混沌守卫/水晶护盾）：
     * <ol>
     *   <li>优先：DE 的 draconicevolution:chaos_implosion 伤害类型——数据驱动定义且自带 chaotic 标签，
     *       DE 的 getDamageLevel() 直接判定为 CHAOTIC（100% 可靠，不依赖玩家手持混沌武器）</li>
     *   <li>回退：我们自己的 zifeng_s_custom_skill_tree:chaos_damage（data JSON 定义 + 尝试打标签）</li>
     *   <li>都没有：返回 null（调用方回退普通伤害）</li>
     * </ol>
     * 攻击者是玩家（attacker=player）→ DE 守卫本体也认（attackEntityPartFrom 要求攻击者是 Player）。
     */
    /**
     * DE 混沌伤害类型键（2026-09-11 性能优化：原本<b>每次调用都重建</b> ResourceKey +
     * Identifier；虚空秒杀/水晶连击对每个目标调用一次，刷怪塔场景 N 目标 = N 次重建）。
     * 这是纯常量，静态初始化一次即可。
     */
    private static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> DE_CHAOS_IMPLOSION_KEY =
            net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.DAMAGE_TYPE,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("draconicevolution", "chaos_implosion"));

    private static DamageSource buildChaosSource(ServerLevel level, Player player) {
        // ⚠️ 26.1.2：RegistryAccess#registryOrThrow 已更名为 lookupOrThrow（返回 Registry 的语义不变）；
        //    同时 Registry#getHolder(ResourceKey) 已删除 —— 由继承自 HolderGetter 的 get(ResourceKey) 取代
        var registry = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE);
        // 1. DE chaos_implosion（自带 chaotic 标签）
        var deHolder = registry.get(DE_CHAOS_IMPLOSION_KEY).orElse(null);
        if (deHolder != null) {
            return new DamageSource(deHolder, player);
        }
        // 2. 我们自己的 chaos_damage（data JSON 定义）
        var ourKey = org.zifeng.skilltree.init.ModDamageTypes.chaosDamageKey();
        var ourHolder = registry.get(ourKey).orElse(null);
        if (ourHolder != null) {
            return new DamageSource(ourHolder, player);
        }
        return null;
    }

    /**
     * Boss 实体判定（混沌伤害特判目标，覆盖整合包无白名单的所有 Boss）：
     * <ul>
     *   <li>原版 Boss：net.minecraft.world.entity.boss 包（末影龙/凋灵）</li>
     *   <li>DE 混沌守卫/水晶：com.brandon3055.draconicevolution.entity 包的 Guardian/Crystal</li>
     *   <li>超高血量（≥500）：大多数 Boss 特征（防御性兜底，覆盖其他模组 Boss）</li>
     * </ul>
     */
    /**
     * DE 守卫/水晶类名判定缓存（2026-09-11 性能优化）。
     * <p>原实现每目标都调 {@code getClass().getName()}（分配新字符串）+ 多次 contains；
     * 改为 {@link ClassValue} 按类缓存（每个类只算一次），且不把类名字符串留在堆上。
     */
    private static final ClassValue<Boolean> DE_GUARDIAN_CLASS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            String name = type.getName();
            return name.startsWith("com.brandon3055.draconicevolution.entity.")
                    && (name.contains("DraconicGuardian") || name.contains("GuardianCrystal")
                        || name.contains("ChaosGuardian") || name.contains("ChaosCrystal"));
        }
    };

    private static boolean isBossEntity(LivingEntity target) {
        // 1. 原版 Boss（末影龙/凋灵）
        if (target instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon
                || target instanceof net.minecraft.world.entity.boss.wither.WitherBoss) {
            return true;
        }
        // 2. DE 守卫/水晶（类名匹配，不依赖 DE 编译）—— 按类缓存，不每目标重算
        if (DE_GUARDIAN_CLASS.get(target.getClass())) {
            return true;
        }
        // 3. 其他 Boss 兜底：有 Boss 血条的模组 Boss 通常有超高血量（≥500）
        //    （末影龙 200 / 凋灵 300，但混沌守卫 1000+、龙之研究/其他科技模组 Boss 常 >500）
        return target.getMaxHealth() >= 500.0f;
    }

    // ============ 杀戮光环·虚空之矛：虚空秒杀（参考虚空之矛 damageLoop + forceFinish，数值不削弱） ============

    /**
     * 虚空秒杀：对单个目标执行绝对击杀（参考虚空之矛）：
     * <ul>
     *   <li>① 秒杀循环：1 亿伤害 × 64 次，每次清零受击无敌帧（invulnerableTime/hurtTime），
     *       换魔法伤害源（无视护甲），突破不同伤害源的免疫</li>
     *   <li>② forceFinish 兜底：清吸收 + Float.MAX 强杀 + 血量归零 + die()，对伤害免疫实体也能强杀</li>
     * </ul>
     * 伤害源归属玩家（indirectMagic(player, player)）→ 击杀归功/掉落增幅/生命汲取全部生效。
     */
    /**
     * 虚空秒杀：对单个目标执行绝对击杀（参考虚空之矛，2026-08-15 性能优化）：
     * <ul>
     *   <li>① 秒杀：1 亿伤害 × 3 次（原 64 次，性能优化——刷怪塔场景 50 目标 × 64 = 3200 次 hurt 卡死服务器；
     *       1 亿伤害第 1 次即秒杀绝大多数生物，3 次兜底无敌帧/免疫，forceFinish 处理极端免疫）</li>
     *   <li>② 伤害源优先用混沌伤害（buildChaosSource，带 chaotic 标签）→ 挂 Boss 判定：DE 守卫/Boss 免疫
     *       也能被秒杀命中；无混沌伤害源时降级魔法伤害</li>
     *   <li>③ forceFinish 兜底：清吸收 + Float.MAX 强杀 + 血量归零 + die()，对伤害免疫实体也能强杀</li>
     * </ul>
     * 伤害源归属玩家（attacker=player）→ 击杀归功/掉落增幅/生命汲取全部生效。
     */
    private static void voidSpearKill(ServerLevel level, ServerPlayer player, LivingEntity target) {
        if (target == null || !target.isAlive()
                || !FinalCombat.isFinalAttack(getRecord(player))) {
            return;
        }
        // ① 混沌伤害源优先（Boss 判定挂载：chaotic 标签可穿透 DE 守卫护盾/Boss 免疫）；
        //    无混沌源（未装 DE/无自定义伤害）时降级魔法伤害
        net.minecraft.world.damagesource.DamageSource voidSource = buildChaosSource(level, player);
        if (voidSource == null) {
            voidSource = player.damageSources().indirectMagic(player, player);
        }
        final float VOID_DAMAGE = 100_000_000.0F; // 1 亿
        // ② 秒杀循环：3 次（原 64 次）——1 亿伤害第 1 次即秒杀，3 次兜底无敌帧/单次伤害上限
        for (int i = 0; i < 3; i++) {
            if (!target.isAlive()) {
                break;
            }
            target.invulnerableTime = 0;
            target.hurtTime = 0;
            target.hurt(voidSource, VOID_DAMAGE);
        }
        // ③ forceFinish 兜底（参考虚空之矛）：清吸收 + 强杀 + 血量归零 + die，对伤害免疫实体也能击杀
        if (target.isAlive()) {
            target.setAbsorptionAmount(0);
            target.hurt(player.damageSources().magic(), Float.MAX_VALUE);
            if (target.isAlive()) {
                target.setHealth(0.0F);
                target.die(voidSource);
            }
        }
        // ④ 延迟死亡型 Boss 补掉落（2026-10-21）
        //    盖亚守护者这类 Boss 的掉落挂在「延迟死亡」的后续 tick 上，被硬杀时实体当场消失、
        //    掉落表从未被抽取 → 白杀。命中配置 hardKillLoot.manualLootGrant 时按战利品表补发。
        //    ⚠️ 只在硬杀通道调用（普通 hurt() 打死走原版掉落，不能重复补）。
        if (!target.isAlive()) {
            org.zifeng.skilltree.compat.HardKillLootGrant.grantIfConfigured(player, target);
        }
        // 虚空传送门粒子已删除（2026-08-15 测试）
    }

    // ============ 治愈光环：给周围友方单位施加生命回复效果（等级 = 技能等级） ============

    public static void auraHeal(ServerPlayer player, PlayerSkillRecord record) {
        // ⚠️ 2026-09-08 性能：未学玩家每 tick 只做 1 次 map 读早退（多数玩家未学）
        if (record.getLearnedPoints(Skills.AURA_HEAL) <= 0) {
            return;
        }
        int level = record.isEnabled(Skills.AURA_HEAL) ? record.getActiveLevel(Skills.AURA_HEAL) : 0;
        if (level <= 0) {
            return; // 关闭/未点亮：不加效果（有限时长会自然过期，无需主动回收，避免遍历范围造成卡顿）
        }
        // 2026-08-31：每 200 tick（10 秒）给范围内友方施加一次 2400 tick（2 分钟）生命回复，
        // 效果在 2 分钟内自然过期——关闭技能/离开范围后无需主动移除，避免遍历实体的性能开销
        if ((player.level().getGameTime() + player.getId()) % 200 != 0) {
            return;
        }
        double radius = SkillEffects.getAuraHealRadius();
        // 2026-08-13 需求：治愈光环用自己独立的目标模式（0 敌对 / 1 友好 / 2 所有）
        int healMode = record.getAuraTargetMode(Skills.AURA_HEAL);
        // xyz 三轴全 10 格（立方体范围，不压缩 Y）
        List<LivingEntity> allies = player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(radius, radius, radius),
                target -> {
                    if (!target.isAlive() || target == player || target.getHealth() >= target.getMaxHealth()) {
                        return false;
                    }
                    boolean hostile = target instanceof Enemy;
                    return switch (healMode) {
                        case 1 -> !hostile;      // 友好：只奶非敌对
                        case 2 -> true;          // 所有：全奶
                        default -> !hostile;     // 敌对模式（默认）：非敌对（治愈默认奶友好）
                    };
                });
        applyHealEffect(allies, level);
    }

    /**
     * 把“治愈光环”的最终效果应用到目标列表（供玩家光环与星能信标共用）。
     * 目标筛选仍由调用方负责；这里只复用等级→药水等级/额外治疗量的原有结算。
     */
    public static void applyHealEffect(List<LivingEntity> allies, int skillLevel) {
        // 生命回复效果：时长 2400 tick = 2 分钟
        //
        // ⚠️ amplifier 封顶 6（★ 2026-09-20 修复用户报的「几十级以后再升就无效」）：
        //   原版生命回复的触发间隔是 `50 >> amplifier`：
        //     amp 0→50t / amp 1→25t / amp 2→12t / amp 3→6t / amp 4→3t / amp 5→1t
        //     **amp 6→0 → 变成「每 tick 回 1 血」（= 20 血/秒，已是原版最快）**
        //   即 amp 7~49 与 amp 6 效果完全相同。
        //   而本技能上限 50 级、amplifier 原本取 level-1 → **7 级之后 44 级全白学**，
        //   但面板/行内显示照常从 +6 涨到 +49 → 「看着在涨、实际不变」。
        //   现改为：1~7 级走原版药水；7 级以上的成长由「额外直接治疗」承担（线性）。
        final int REGEN_AMP_CAP = 6;
        final int amp = Math.min(REGEN_AMP_CAP, skillLevel - 1);
        // 7 级起每级额外 +1 血（直接治疗，绕过原版药水等级上限）：50 级 = +44 血/周期
        final float extraHeal = Math.max(0, skillLevel - 6);
        var regen = new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.REGENERATION, 2400, amp, false, false, true);
        for (LivingEntity ally : allies) {
            // 只在效果缺失或等级不够/剩余不足 2 分钟时补（避免每 10 秒覆盖刷新造成粒子闪烁）
            var cur = ally.getEffect(net.minecraft.world.effect.MobEffects.REGENERATION);
            if (cur == null || cur.getAmplifier() < amp || cur.getDuration() < 2400) {
                ally.addEffect(regen);
            }
            // 额外直接治疗：与药水效果的每 tick 回血叠加（7 级起才有）
            if (extraHeal > 0) {
                ally.heal(extraHeal);
            }
        }
    }

    // ============ 汲灵之环（AURA_XP，2026-09-06）：每秒获得经验点数 ============
    // 1 级 = 每秒 1000 经验点，每级 +1000（100 级 = 每秒 100000 点）。
    // 用原版 Player.giveExperiencePoints 直接加经验（绕弯实现：不走经验倍率/事件，简单快速），
    // 触发原版升级/附魔消耗统一结算。
    public static void auraXp(ServerPlayer player, PlayerSkillRecord record) {
        // ⚠️ 2026-09-08 性能：未学玩家每 tick 只做 1 次 map 读早退（多数玩家未学）
        if (record.getLearnedPoints(Skills.AURA_XP) <= 0) {
            return; // 未学：零开销
        }
        int level = record.isEnabled(Skills.AURA_XP) ? record.getActiveLevel(Skills.AURA_XP) : 0;
        if (level <= 0) {
            return; // 已学但关闭
        }
        if (player.tickCount % 20 != 0) {
            return; // 每秒一次
        }
        applyXpEffect(player, level);
    }

    /** 把“汲灵之环”的每秒经验结算应用到目标玩家（供玩家光环与星能信标共用）。 */
    public static void applyXpEffect(ServerPlayer target, int skillLevel) {
        if (target != null && skillLevel > 0) {
            target.giveExperiencePoints(1000 * skillLevel);
        }
    }

    /** Z-Link 门面迁移用：模块取玩家技能记录（原 private，改 public 供 system 包调用） */
    public static PlayerSkillRecord getRecord(ServerPlayer player) {
        // 防御：登出瞬间 serverLevel 可能为 null（多模组环境下事件时序不可控）
        if (player == null || player.level() == null) {
            return new PlayerSkillRecord(player != null ? player.getUUID() : java.util.UUID.randomUUID());
        }
        return PlayerSkillSavedData.get(player.level()).getOrCreatePlayer(player.getUUID());
    }
}
