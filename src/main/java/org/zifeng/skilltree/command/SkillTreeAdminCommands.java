package org.zifeng.skilltree.command;

import net.minecraft.server.players.NameAndId;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.data.PlayerSkillSavedData;
import org.zifeng.skilltree.event.AuraEvents;
import org.zifeng.skilltree.event.GiftEvents;
import org.zifeng.skilltree.event.UltimateEvents;
import org.zifeng.skilltree.network.SkillTreeDataS2CPacket;
import org.zifeng.skilltree.skill.SkillEffects;
import org.zifeng.skilltree.skill.SkillPointSource;
import org.zifeng.skilltree.skill.Skills;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 玩家技能数据管理指令（2026-09-04，1.3.7 新增；参照原版 Passive Skill Tree 的 PSTCommands
 * 语义，适配本模组的 PlayerSkillSavedData 存档体系）：
 * <ul>
 *   <li><b>/zifengskilltree reset &lt;player&gt;</b> —— 硬清空目标玩家的技能数据（全部技能移除 + 技能点归零，不返还）</li>
 *   <li><b>/zifengskilltree points set &lt;player&gt; &lt;amount&gt;</b> —— 设置目标玩家技能点（0 = 归零）</li>
 *   <li><b>/zifengskilltree points add &lt;player&gt; &lt;amount&gt;</b> —— 增加/扣除目标玩家技能点（负数 = 扣除）</li>
 * </ul>
 * 权限等级 2（OP / 服务器管理员 / 单机开作弊）。<br>
 * 目标玩家用 {@link GameProfileArgument}：支持在线选择器（@s/@p/@a 等）、玩家名（需在本服 usercache
 * 出现过）与 UUID —— 因此<b>可以清空离线玩家的数据</b>：离线只改主世界 SavedData，下次登录自动生效；
 * 在线玩家则即时移除属性修饰符/回收飞行/解除光环全局锁定并全量同步。
 *
 * <p>⚠️ <b>2026-09-30 指令改名（修复与 Passive Skill Tree 的冲突）</b>：
 * 原指令根为 {@code /skilltree}，而 Passive Skill Tree 用的也是 {@code /skilltree}
 * 且子指令路径<b>逐字相同</b>（{@code reset} / {@code points set} / {@code points add}）——
 * Brigadier 对同名节点是<b>合并</b>的，先注册者优先，导致安装两个模组时
 * {@code /skilltree points add} 落到本模组上（PST 的技能点不加、加的是本模组的）。
 * 现改为独立命名空间 {@code /zifengskilltree} 彻底避开。
 * <p>⚠️ <b>不能再保留 {@code /skilltree} 作为兼容别名</b>：只要还注册该名字，
 * 合并冲突就依旧存在（这正是本 bug 的成因）。改后 {@code /skilltree} 完全归 Passive Skill Tree。
 */
public class SkillTreeAdminCommands {
    private static final String LANG = "chat.zifeng_s_custom_skill_tree.";
    private static final String PLAYER_ARGUMENT_NAME = "player";
    private static final String AMOUNT_ARGUMENT_NAME = "amount";
    private static final String SKILL_ARGUMENT_NAME = "skill";
    private static final String LEVEL_ARGUMENT_NAME = "level";
    /** 掉落黑名单条目的参数名（物品 id 或 #标签） */
    private static final String ENTRY_ARGUMENT_NAME = "entry";

    /**
     * 指令帮助的行顺序（★ 2026-09-30 新增）。
     * <p>文本全部走语言文件（{@code chat.zifeng_s_custom_skill_tree.help_*}），
     * 会跟随游戏语言设置自动切中/英 —— 不要在 Java 里写任何显示文本。
     */
    private static final String[] HELP_KEYS = {
            "help_title",
            "help_l_help",
            "help_l_reset",
            "help_l_sources",
            "help_l_skill_set",
            "help_l_trial_start",
            "help_l_trial_menu",
            "help_l_coins",
            "help_l_shop_reload",
            "help_l_points_set",
            "help_l_points_add",
            "help_l_points_quest",
            "help_l_points_quest_team",
            "help_l_hmd",
            "help_l_delhmd",
            "help_l_lootbl",
            "help_hint"
    };

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("zifengskilltree")
                // ⚠️ 2026-09-30：根节点权限改为 0（所有人可用）—— 这样【帮助】对普通玩家开放；
                //    管理子指令各自再声明 requires(2)，权限语义与改动前完全一致。
                .requires(Commands.hasPermission(Commands.LEVEL_ALL))
                // 裸 /zifengskilltree → 直接显示帮助（对玩家友好，不用记子指令名）
                .executes(SkillTreeAdminCommands::executeHelp)
                // /zifengskilltree help
                .then(Commands.literal("help")
                        .executes(SkillTreeAdminCommands::executeHelp))
                // /zifengskilltree sources —— 普通玩家也可查询当前技能点来源开关
                .then(Commands.literal("sources")
                        .executes(SkillTreeAdminCommands::executeSources))
                // /zifengskilltree selftest —— 开发/验收用，OP only
                .then(Commands.literal("selftest")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .executes(SkillTreeAdminCommands::executeSelfTest))
                // /zifengskilltree reset <player>（权限 2）
                .then(Commands.literal("reset")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                .executes(SkillTreeAdminCommands::executeReset)))
                // /zifengskilltree points set|add（权限 2）
                .then(Commands.literal("points")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("set")
                                .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                        .then(Commands.argument(AMOUNT_ARGUMENT_NAME, IntegerArgumentType.integer(0))
                                                .executes(SkillTreeAdminCommands::executeSetPoints))))
                        // /zifengskilltree points add <player> <amount>（负数 = 扣除）
                        .then(Commands.literal("add")
                                .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                        .then(Commands.argument(AMOUNT_ARGUMENT_NAME, IntegerArgumentType.integer())
                                                .executes(SkillTreeAdminCommands::executeAddPoints))))
                        // /zifengskilltree points quest <player> <amount>（任务奖励来源；供 FTB Quests 权限奖励调用）
                        .then(Commands.literal("quest")
                                .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                        .then(Commands.argument(AMOUNT_ARGUMENT_NAME, IntegerArgumentType.integer(1))
                                                .executes(SkillTreeAdminCommands::executeQuestPoints))))
                        // /zifengskilltree points questteam <player> <amount>（FTB Teams 队伍奖励；按来源开关）
                        .then(Commands.literal("questteam")
                                .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                        .then(Commands.argument(AMOUNT_ARGUMENT_NAME, IntegerArgumentType.integer(1))
                                        .executes(SkillTreeAdminCommands::executeQuestTeamPoints)))))
                // /zifengskilltree coins set|add（权限 2；目标 8 试炼金币的 OP 测试入口）
                .then(Commands.literal("coins")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("set")
                                .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                        .then(Commands.argument(AMOUNT_ARGUMENT_NAME, IntegerArgumentType.integer(0))
                                                .executes(SkillTreeAdminCommands::executeSetCoins))))
                        .then(Commands.literal("add")
                                .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                        .then(Commands.argument(AMOUNT_ARGUMENT_NAME, IntegerArgumentType.integer())
                                                .executes(SkillTreeAdminCommands::executeAddCoins)))))
                // /zifengskilltree skill set <player> <skill> <level>（权限 2；测试/恢复用）
                .then(Commands.literal("skill")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("set")
                                .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                        .then(Commands.argument(SKILL_ARGUMENT_NAME, StringArgumentType.word())
                                                .suggests((context, builder) -> {
                                                    String typed = builder.getRemainingLowerCase();
                                                    for (String id : Skills.ALL_SKILLS) {
                                                        if (id.toLowerCase(java.util.Locale.ROOT).startsWith(typed)) {
                                                            builder.suggest(id);
                                                        }
                                                    }
                                                    return builder.buildFuture();
                                                })
                                                .then(Commands.argument(LEVEL_ARGUMENT_NAME, IntegerArgumentType.integer(0))
                                                        .executes(SkillTreeAdminCommands::executeSetSkill))))))
                // /zifengskilltree trial start <player> <tier 1-4>（权限 2；OP 测试/验收）
                .then(Commands.literal("trial")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("start")
                                .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                        .then(Commands.argument("tier", IntegerArgumentType.integer(1, 4))
                                                .executes(SkillTreeAdminCommands::executeAdminTrialStart))))
                        .then(Commands.literal("menu")
                                .then(Commands.argument(PLAYER_ARGUMENT_NAME, GameProfileArgument.gameProfile())
                                        .executes(SkillTreeAdminCommands::executeAdminTrialMenu))))
                // /zifengskilltree shop reload（权限 2；目标 8 商品目录热重载）
                .then(Commands.literal("shop")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("reload")
                                .executes(SkillTreeAdminCommands::executeShopReload)))
                // /zifengskilltree lootblacklist [add|remove] <物品id 或 #标签>（★ 2026-09-30）
                // 权限 0：这是玩家自己的掉落过滤配置，不需 OP
                .then(Commands.literal("lootblacklist")
                        .executes(SkillTreeAdminCommands::executeLootBlacklistList)
                        .then(Commands.literal("add")
                                .then(Commands.argument(ENTRY_ARGUMENT_NAME, StringArgumentType.greedyString())
                                        .suggests(SkillTreeAdminCommands::suggestHeldItemAndTags)
                                        .executes(ctx -> modifyLootBlacklist(ctx, true))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument(ENTRY_ARGUMENT_NAME, StringArgumentType.greedyString())
                                        .suggests(SkillTreeAdminCommands::suggestLootBlacklist)
                                        .executes(ctx -> modifyLootBlacklist(ctx, false))))));
    }

    /**
     * 显示本模组的指令帮助（★ 2026-09-30 新增）。
     *
     * <p>逐行发送，每行一个 {@code Component.translatable} → 自动跟随客户端游戏语言
     * （中文客户看中文，英文客户看英文）。权限 0，普通玩家也能看。
     */
    private static int executeHelp(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        for (String key : HELP_KEYS) {
            source.sendSuccess(() -> Component.translatable(LANG + key), false);
        }
        return 1;
    }

    /** /zifengskilltree sources：查询技能点来源开关（全体玩家可见）。 */
    private static int executeSources(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.translatable(LANG + "sources_title"), false);
        for (SkillPointSource src : SkillPointSource.values()) {
            Component label = Component.translatable(src.translationKey());
            Component state = Component.translatable(LANG + (src.isEnabled() ? "source_on" : "source_off"));
            source.sendSuccess(() -> Component.translatable(LANG + "source_line", label, state), false);
        }
        return 1;
    }

    /**
     * /zifengskilltree selftest：1.21.1 新功能基础层回归（OP only，可重复执行）。
     * 不修改任何玩家数据；试炼测试使用临时 UUID。
     */
    private static int executeSelfTest(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        List<String> lines = new ArrayList<>();
        int failed = 0;

        int over = 0;
        int rawOver = 0;
        for (String id : Skills.ALL_SKILLS) {
            if (Skills.getMaxPoints(id) > Skills.GLOBAL_MAX_SKILL_LEVEL) {
                over++;
            }
            if (Skills.getUncappedMaxPoints(id) > Skills.GLOBAL_MAX_SKILL_LEVEL) {
                rawOver++;
            }
        }
        lines.add("全局技能等级≤100: " + (over == 0 ? "PASS" : "FAIL " + over));
        failed += over == 0 ? 0 : 1;
        lines.add("技能原始上限无 >100（越界数应为 0，当前 " + rawOver + "）: " + (rawOver == 0 ? "PASS" : "FAIL"));
        failed += rawOver == 0 ? 0 : 1;

        boolean rawCapOk = Skills.getUncappedMaxPoints(Skills.LOOT_BOMB) == Skills.GLOBAL_MAX_SKILL_LEVEL;
        lines.add("loot_bomb 原始上限=100: " + (rawCapOk ? "PASS" : "FAIL"));
        failed += rawCapOk ? 0 : 1;

        // load migration: 1000-level loot_bomb -> 100-level and full refund of removed levels
        UUID migrationOwner = UUID.randomUUID();
        CompoundTag root = new CompoundTag();
        root.putIntArray("Owner", net.minecraft.core.UUIDUtil.uuidToIntArray(migrationOwner));
        root.putDouble("SkillPoints", 0.0);
        ListTag learnedList = new ListTag();
        CompoundTag lootTag = new CompoundTag();
        lootTag.putString("Id", Skills.LOOT_BOMB);
        lootTag.putInt("Points", 1000);
        learnedList.add(lootTag);
        root.put("LearnedSkills", learnedList);
        PlayerSkillRecord migrated = PlayerSkillRecord.load(root);
        boolean migrationOk = migrated != null
                && migrated.getRawLearnedPoints(Skills.LOOT_BOMB) == Skills.GLOBAL_MAX_SKILL_LEVEL
                && migrated.getSkillPoints() > 0.0;
        lines.add("旧存档 1000→100 级退点迁移: " + (migrationOk ? "PASS" : "FAIL"));
        failed += migrationOk ? 0 : 1;

        // legacy BODY: both pre-1.4.2 (uncompressed) and 1.4.2+ (already compressed) saves
        PlayerSkillRecord bodyOld = loadSingleSkill(Skills.BODY, 1000, false);
        PlayerSkillRecord bodyCompressed = loadSingleSkill(Skills.BODY, 100, true);
        boolean bodyOldOk = bodyOld != null && bodyOld.getRawLearnedPoints(Skills.BODY) == 0
                && Math.abs(bodyOld.getSkillPoints() - 500500.0) < 1e-6;
        boolean bodyCompressedOk = bodyCompressed != null && bodyCompressed.getRawLearnedPoints(Skills.BODY) == 0
                && Math.abs(bodyCompressed.getSkillPoints() - 500500.0) < 1e-6;
        boolean bodyOk = bodyOldOk && bodyCompressedOk;
        lines.add("旧 BODY 未压缩/已压缩退点迁移: " + (bodyOk ? "PASS" : "FAIL"));
        failed += bodyOk ? 0 : 1;

        // compression must run before global cap, otherwise old 1000-level base skills are double-refunded/cut
        PlayerSkillRecord baseOld = loadSingleSkill(Skills.BODY_HP, 1000, false);
        boolean compressionOrderOk = baseOld != null
                && baseOld.getRawLearnedPoints(Skills.BODY_HP) == 100
                && Math.abs(baseOld.getSkillPoints()) < 1e-6;
        lines.add("旧 1000 级基础技能先压缩、不二次退点: " + (compressionOrderOk ? "PASS" : "FAIL"));
        failed += compressionOrderOk ? 0 : 1;

        // learning cap (skip if this pack disabled loot_bomb)
        if (org.zifeng.skilltree.skill.SkillGate.isDisabledByAuthor(Skills.LOOT_BOMB)) {
            lines.add("学习上限: SKIP（本整合包禁用了 loot_bomb）");
        } else {
            PlayerSkillRecord learner = new PlayerSkillRecord(UUID.randomUUID());
            learner.setSkillPoints(1_000_000_000.0);
            int learnedLevels = 0;
            while (learnedLevels < 200 && learner.learnSkill(Skills.LOOT_BOMB)) {
                learnedLevels++;
            }
            boolean learnCapOk = learnedLevels == Skills.GLOBAL_MAX_SKILL_LEVEL
                    && learner.getRawLearnedPoints(Skills.LOOT_BOMB) == Skills.GLOBAL_MAX_SKILL_LEVEL
                    && !learner.learnSkill(Skills.LOOT_BOMB);
            lines.add("第 101 级被拒绝（实际到 " + learnedLevels + " 级）: " + (learnCapOk ? "PASS" : "FAIL"));
            failed += learnCapOk ? 0 : 1;
        }

        // runtime gate: trial preset / banned / normal toggle
        PlayerSkillRecord gateRecord = new PlayerSkillRecord(UUID.randomUUID());
        gateRecord.setLearnedPoints("selftest_preset", 10);
        gateRecord.setLearnedPoints("selftest_banned", 10);
        boolean normalOk = gateRecord.getLearnedPoints("selftest_preset") == 10
                && gateRecord.isEnabled("selftest_banned");
        org.zifeng.skilltree.skill.SkillGate.beginTrial(gateRecord.getOwner(),
                Map.of("selftest_preset", 5), List.of("selftest_banned"));
        boolean duringOk = gateRecord.getLearnedPoints("selftest_preset") == 5
                && gateRecord.getActiveLevel("selftest_preset") == 5
                && gateRecord.getLearnedPoints("selftest_banned") == 0
                && !gateRecord.isEnabled("selftest_banned");
        org.zifeng.skilltree.skill.SkillGate.endTrial(gateRecord.getOwner());
        boolean afterOk = gateRecord.getLearnedPoints("selftest_preset") == 10
                && gateRecord.getLearnedPoints("selftest_banned") == 10;
        boolean gateOk = normalOk && duringOk && afterOk;
        lines.add("试炼预设/禁用/恢复 gate: " + (gateOk ? "PASS" : "FAIL"));
        failed += gateOk ? 0 : 1;

        // missing optional mod gate (conditional; test server has no optional mods)
        String missingSkill = null;
        for (String id : Skills.ALL_SKILLS) {
            if (org.zifeng.skilltree.compat.ModDependencies.isMissing(id)) {
                missingSkill = id;
                break;
            }
        }
        if (missingSkill == null) {
            lines.add("缺可选模组 gate: SKIP（当前环境无缺失依赖技能）");
        } else {
            PlayerSkillRecord missingGate = new PlayerSkillRecord(UUID.randomUUID());
            missingGate.setLearnedPoints(missingSkill, 3);
            boolean missingOk = missingGate.getLearnedPoints(missingSkill) == 0
                    && !missingGate.isEnabled(missingSkill);
            lines.add("缺可选模组 gate（" + missingSkill + "）: " + (missingOk ? "PASS" : "FAIL"));
            failed += missingOk ? 0 : 1;
        }

        // author-disable gate (conditional; run with disabledSkills set in test config for coverage)
        String authorDisabledSkill = null;
        for (String id : Skills.ALL_SKILLS) {
            if (org.zifeng.skilltree.skill.SkillGate.isDisabledByAuthor(id)) {
                authorDisabledSkill = id;
                break;
            }
        }
        if (authorDisabledSkill == null) {
            lines.add("作者技能禁用 gate: SKIP（当前 disabledSkills 为空）");
        } else {
            PlayerSkillRecord authorGate = new PlayerSkillRecord(UUID.randomUUID());
            authorGate.setLearnedPoints(authorDisabledSkill, 1);
            boolean authorOk = authorGate.getLearnedPoints(authorDisabledSkill) == 0
                    && !authorGate.isEnabled(authorDisabledSkill);
            lines.add("作者技能禁用 gate（" + authorDisabledSkill + "）: " + (authorOk ? "PASS" : "FAIL"));
            failed += authorOk ? 0 : 1;

            // 旧存档里已有被禁技能：效果被冻结，但保留 raw 点数且允许重置退款，不能静默吞点。
            double beforeReset = authorGate.getSkillPoints();
            double refunded = authorGate.resetSkill(authorDisabledSkill);
            boolean legacyFrozenRefund = authorGate.getRawLearnedPoints(authorDisabledSkill) == 0
                    && refunded > 0
                    && near(authorGate.getSkillPoints(), beforeReset + refunded);
            lines.add("作者禁用技能旧存档冻结/退款: " + (legacyFrozenRefund ? "PASS" : "FAIL"));
            failed += legacyFrozenRefund ? 0 : 1;
        }

        // source switch gate: temporarily turn the quest source off/on, then restore the user's value.
        // Runs synchronously on the server thread; SPEC.save() makes sure a watcher save cannot keep
        // the temporary value on disk.
        boolean originalQuestSource = org.zifeng.skilltree.Config.SOURCE_QUEST_REWARDS.get();
        boolean originalTrialSource = org.zifeng.skilltree.Config.SOURCE_TRIAL_REWARD.get();
        boolean sourceOk;
        try {
            org.zifeng.skilltree.Config.SOURCE_QUEST_REWARDS.set(false);
            org.zifeng.skilltree.Config.SOURCE_TRIAL_REWARD.set(true);
            PlayerSkillRecord sourceRecord = new PlayerSkillRecord(UUID.randomUUID());
            boolean denied = !SkillPointSource.QUEST_REWARDS.isEnabled()
                    && !SkillPointSource.QUEST_REWARDS.grant(sourceRecord, 10)
                    && sourceRecord.getSkillPoints() == 0.0;
            org.zifeng.skilltree.Config.SOURCE_QUEST_REWARDS.set(true);
            boolean allowed = SkillPointSource.QUEST_REWARDS.isEnabled()
                    && SkillPointSource.QUEST_REWARDS.grant(sourceRecord, 10)
                    && Math.abs(sourceRecord.getSkillPoints() - 10.0) < 1e-6;
            // 目标 5：试炼内普通来源暂停，管理员/试炼结算不暂停
            PlayerSkillRecord trialSourceRecord = new PlayerSkillRecord(UUID.randomUUID());
            org.zifeng.skilltree.skill.SkillGate.beginTrial(
                    trialSourceRecord.getOwner(), Map.of(), List.of());
            boolean trialPaused = !SkillPointSource.QUEST_REWARDS.grant(trialSourceRecord, 10)
                    && trialSourceRecord.getSkillPoints() == 0.0
                    && SkillPointSource.TRIAL_REWARD.grant(trialSourceRecord, 10)
                    && Math.abs(trialSourceRecord.getSkillPoints() - 10.0) < 1e-6;
            org.zifeng.skilltree.skill.SkillGate.endTrial(trialSourceRecord.getOwner());
            sourceOk = denied && allowed && trialPaused;
        } finally {
            org.zifeng.skilltree.Config.SOURCE_QUEST_REWARDS.set(originalQuestSource);
            org.zifeng.skilltree.Config.SOURCE_TRIAL_REWARD.set(originalTrialSource);
            org.zifeng.skilltree.Config.SPEC.save();
        }
        lines.add("来源开关 gate（questRewards）: " + (sourceOk ? "PASS" : "FAIL"));
        failed += sourceOk ? 0 : 1;

        // combat damage classification (target 2.1)
        boolean classifyOk;
        String classifyDetail;
        try {
            ServerLevel testLevel = source.getLevel();
            var damageSources = testLevel.damageSources();
            var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(testLevel,
                    net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
            boolean physicalOk = zombie instanceof net.minecraft.world.entity.LivingEntity living
                    && org.zifeng.skilltree.combat.CombatTypes.classify(damageSources.mobAttack(living))
                    == org.zifeng.skilltree.combat.CombatKind.PHYSICAL;
            boolean magicOk = org.zifeng.skilltree.combat.CombatTypes.classify(damageSources.magic())
                    == org.zifeng.skilltree.combat.CombatKind.MAGIC;
            boolean trueOk = org.zifeng.skilltree.combat.CombatTypes.classify(damageSources.genericKill())
                    == org.zifeng.skilltree.combat.CombatKind.TRUE;
            boolean envOk = org.zifeng.skilltree.combat.CombatTypes.classify(damageSources.fall())
                    == org.zifeng.skilltree.combat.CombatKind.OTHER
                    && org.zifeng.skilltree.combat.CombatTypes.classify(damageSources.inFire())
                    == org.zifeng.skilltree.combat.CombatKind.OTHER;
            classifyOk = physicalOk && magicOk && trueOk && envOk;
            classifyDetail = "物理=" + physicalOk + " 法术=" + magicOk + " 真伤=" + trueOk + " 环境=" + envOk;
        } catch (RuntimeException e) {
            classifyOk = false;
            classifyDetail = e.getClass().getSimpleName();
        }
        lines.add("战斗类型分类器（" + classifyDetail + "）: " + (classifyOk ? "PASS" : "FAIL"));
        failed += classifyOk ? 0 : 1;

        // 终局八支线注册、100 级上限与数值公式（目标 2.2）
        List<String> pathIds = List.of(
                Skills.PATH_PHYSICAL, Skills.PATH_MAGIC, Skills.PATH_TRUE, Skills.PATH_CRIT,
                Skills.PATH_GUARD_PHYSICAL, Skills.PATH_GUARD_MAGIC, Skills.PATH_GUARD_TRUE,
                Skills.PATH_GUARD_OTHER);
        boolean pathRegistryOk = true;
        boolean pathDisabled = false;
        for (String id : pathIds) {
            if (!Skills.ALL_SKILLS.contains(id) || Skills.getMaxPoints(id) != Skills.GLOBAL_MAX_SKILL_LEVEL) {
                pathRegistryOk = false;
            }
            if (org.zifeng.skilltree.skill.SkillGate.isDisabledByAuthor(id)
                    || org.zifeng.skilltree.compat.ModDependencies.isMissing(id)) {
                pathDisabled = true;
            }
        }
        lines.add("八条终局支线注册且上限=100: " + (pathRegistryOk ? "PASS" : "FAIL"));
        failed += pathRegistryOk ? 0 : 1;

        if (pathDisabled) {
            lines.add("终局支线数值公式: SKIP（当前有支线被禁用/缺模组）");
        } else {
            PlayerSkillRecord pathRec = new PlayerSkillRecord(UUID.randomUUID());
            for (String id : pathIds) {
                pathRec.setLearnedPoints(id, 100);
            }
            boolean pathFormulaOk =
                    near(org.zifeng.skilltree.combat.CombatPaths.attackDamageMultiplier(
                                    pathRec, org.zifeng.skilltree.combat.CombatKind.PHYSICAL),
                            1.0 + 100 * org.zifeng.skilltree.Config.PATH_PHYSICAL_DAMAGE_PER_LEVEL.get())
                    && near(org.zifeng.skilltree.combat.CombatPaths.attackDamageMultiplier(
                                    pathRec, org.zifeng.skilltree.combat.CombatKind.MAGIC),
                            1.0 + 100 * org.zifeng.skilltree.Config.PATH_MAGIC_DAMAGE_PER_LEVEL.get())
                    && near(org.zifeng.skilltree.combat.CombatPaths.attackDamageMultiplier(
                                    pathRec, org.zifeng.skilltree.combat.CombatKind.TRUE),
                            1.0 + 100 * org.zifeng.skilltree.Config.PATH_TRUE_DAMAGE_PER_LEVEL.get())
                    && near(org.zifeng.skilltree.combat.CombatPaths.critDamageMultiplier(pathRec),
                            1.0 + 100 * org.zifeng.skilltree.Config.PATH_CRIT_DAMAGE_PER_LEVEL.get())
                    && near(org.zifeng.skilltree.combat.CombatPaths.guardDamageMultiplier(
                                    pathRec, org.zifeng.skilltree.combat.CombatKind.PHYSICAL),
                            1.0 - Math.min(org.zifeng.skilltree.Config.PATH_GUARD_MAX_REDUCTION.get(),
                                    100 * org.zifeng.skilltree.Config.PATH_GUARD_PHYSICAL_REDUCTION_PER_LEVEL.get()))
                    && near(org.zifeng.skilltree.combat.CombatPaths.guardDamageMultiplier(
                                    pathRec, org.zifeng.skilltree.combat.CombatKind.MAGIC),
                            1.0 - Math.min(org.zifeng.skilltree.Config.PATH_GUARD_MAX_REDUCTION.get(),
                                    100 * org.zifeng.skilltree.Config.PATH_GUARD_MAGIC_REDUCTION_PER_LEVEL.get()))
                    && near(org.zifeng.skilltree.combat.CombatPaths.guardDamageMultiplier(
                                    pathRec, org.zifeng.skilltree.combat.CombatKind.TRUE),
                            1.0 - Math.min(org.zifeng.skilltree.Config.PATH_GUARD_MAX_REDUCTION.get(),
                                    100 * org.zifeng.skilltree.Config.PATH_GUARD_TRUE_REDUCTION_PER_LEVEL.get()))
                    && near(org.zifeng.skilltree.combat.CombatPaths.guardDamageMultiplier(
                                    pathRec, org.zifeng.skilltree.combat.CombatKind.OTHER),
                            1.0 - Math.min(org.zifeng.skilltree.Config.PATH_GUARD_MAX_REDUCTION.get(),
                                    100 * org.zifeng.skilltree.Config.PATH_GUARD_OTHER_REDUCTION_PER_LEVEL.get()));
            lines.add("终局支线数值公式（四攻/暴击/四防，100级）: " + (pathFormulaOk ? "PASS" : "FAIL"));
            failed += pathFormulaOk ? 0 : 1;
        }

        // 最终双终点（目标 2）：100 级、四支线前置、旧极端技能退役
        boolean finalRegistryOk =
                Skills.getMaxPoints(Skills.ULT_MASTER) == Skills.GLOBAL_MAX_SKILL_LEVEL
                && Skills.getMaxPoints(Skills.AURA_VOID) == Skills.GLOBAL_MAX_SKILL_LEVEL
                && near(Skills.getCostAtLevel(Skills.ULT_MASTER, 99),
                        10.0 + 3.0 * org.zifeng.skilltree.Config.ULT_MASTER_COST.get())
                && near(Skills.getCostAtLevel(Skills.AURA_VOID, 99),
                        4.0 * Math.round(org.zifeng.skilltree.Config.VOID_AURA_COST.get()))
                && Skills.isRemovedSkill(Skills.ULT_REAPER)
                && Skills.isRemovedSkill(Skills.ULT_VOID_BODY)
                && !Skills.ULTIMATE_SKILLS.contains(Skills.ULT_REAPER)
                && !Skills.ULTIMATE_SKILLS.contains(Skills.ULT_VOID_BODY);
        long masterReqs = Skills.getPrerequisites(Skills.ULT_MASTER).stream()
                .filter(e -> e.getValue() == 100
                        && org.zifeng.skilltree.combat.FinalCombat.GUARD_PATHS.contains(e.getKey()))
                .count();
        long voidReqs = Skills.getPrerequisites(Skills.AURA_VOID).stream()
                .filter(e -> e.getValue() == 100
                        && org.zifeng.skilltree.combat.FinalCombat.ATTACK_PATHS.contains(e.getKey()))
                .count();
        boolean finalPrereqOk = masterReqs == 4 && voidReqs == 4;
        lines.add("最终双终点注册/上限100/四支线前置: "
                + (finalRegistryOk && finalPrereqOk ? "PASS" : "FAIL"));
        failed += (finalRegistryOk && finalPrereqOk) ? 0 : 1;

        boolean finalGateDisabled = pathDisabled
                || org.zifeng.skilltree.skill.SkillGate.isDisabledByAuthor(Skills.ULT_MASTER)
                || org.zifeng.skilltree.skill.SkillGate.isDisabledByAuthor(Skills.AURA_VOID);
        if (finalGateDisabled) {
            lines.add("最终双终点资格判定: SKIP（当前有最终/支线技能被禁用）");
        } else {
            PlayerSkillRecord defRec = new PlayerSkillRecord(UUID.randomUUID());
            defRec.setLearnedPoints(Skills.ULT_MASTER, 100);
            for (String path : org.zifeng.skilltree.combat.FinalCombat.GUARD_PATHS) {
                defRec.setLearnedPoints(path, 100);
            }
            boolean defReady = org.zifeng.skilltree.combat.FinalCombat.isFinalDefense(defRec);

            PlayerSkillRecord defMissing = new PlayerSkillRecord(UUID.randomUUID());
            defMissing.setLearnedPoints(Skills.ULT_MASTER, 100);
            for (int i = 0; i < 3; i++) {
                defMissing.setLearnedPoints(
                        org.zifeng.skilltree.combat.FinalCombat.GUARD_PATHS.get(i), 100);
            }
            boolean defMissingBlocked = !org.zifeng.skilltree.combat.FinalCombat.isFinalDefense(defMissing);

            PlayerSkillRecord defNotMax = new PlayerSkillRecord(UUID.randomUUID());
            defNotMax.setLearnedPoints(Skills.ULT_MASTER, 99);
            for (String path : org.zifeng.skilltree.combat.FinalCombat.GUARD_PATHS) {
                defNotMax.setLearnedPoints(path, 100);
            }
            boolean defNotMaxBlocked = !org.zifeng.skilltree.combat.FinalCombat.isFinalDefense(defNotMax);

            PlayerSkillRecord atkRec = new PlayerSkillRecord(UUID.randomUUID());
            atkRec.setLearnedPoints(Skills.AURA_VOID, 100);
            for (String path : org.zifeng.skilltree.combat.FinalCombat.ATTACK_PATHS) {
                atkRec.setLearnedPoints(path, 100);
            }
            boolean atkReady = org.zifeng.skilltree.combat.FinalCombat.isFinalAttack(atkRec);

            PlayerSkillRecord atkMissing = new PlayerSkillRecord(UUID.randomUUID());
            atkMissing.setLearnedPoints(Skills.AURA_VOID, 100);
            for (int i = 0; i < 3; i++) {
                atkMissing.setLearnedPoints(
                        org.zifeng.skilltree.combat.FinalCombat.ATTACK_PATHS.get(i), 100);
            }
            boolean atkMissingBlocked = !org.zifeng.skilltree.combat.FinalCombat.isFinalAttack(atkMissing);

            PlayerSkillRecord atkNotMax = new PlayerSkillRecord(UUID.randomUUID());
            atkNotMax.setLearnedPoints(Skills.AURA_VOID, 99);
            for (String path : org.zifeng.skilltree.combat.FinalCombat.ATTACK_PATHS) {
                atkNotMax.setLearnedPoints(path, 100);
            }
            boolean atkNotMaxBlocked = !org.zifeng.skilltree.combat.FinalCombat.isFinalAttack(atkNotMax);

            boolean finalGateOk = defReady && defMissingBlocked && defNotMaxBlocked
                    && atkReady && atkMissingBlocked && atkNotMaxBlocked;
            lines.add("最终双终点资格判定（满级+四支线才解锁）: "
                    + (finalGateOk ? "PASS" : "FAIL"));
            failed += finalGateOk ? 0 : 1;
        }

        PlayerSkillRecord oldReaper = loadSingleSkill(Skills.ULT_REAPER, 1, false);
        PlayerSkillRecord oldVoid = loadSingleSkill(Skills.ULT_VOID_BODY, 1, false);
        boolean retireOk = oldReaper.getRawLearnedPoints(Skills.ULT_REAPER) == 0
                && near(oldReaper.getSkillPoints(), org.zifeng.skilltree.Config.ULT_REAPER_COST.get())
                && oldVoid.getRawLearnedPoints(Skills.ULT_VOID_BODY) == 0
                && near(oldVoid.getSkillPoints(),
                        Math.round(org.zifeng.skilltree.Config.VOID_BODY_COST.get()));
        lines.add("退役 extreme 技能退款（ult_reaper / ult_void_body）: "
                + (retireOk ? "PASS" : "FAIL"));
        failed += retireOk ? 0 : 1;

        // 星能信标（目标 4）：注册、白名单、能力等级、权限、能量与主人计数
        boolean beaconOk;
        try {
            net.minecraft.resources.Identifier beaconRl = net.minecraft.resources.Identifier
                    .fromNamespaceAndPath(org.zifeng.skilltree.SkillTreeMod.MOD_ID, "star_beacon");
            boolean registered = net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(beaconRl)
                    && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(beaconRl);
            var abilities = org.zifeng.skilltree.beacon.StarBeaconAbility.values();
            boolean whitelist = abilities.length == 3
                    && org.zifeng.skilltree.beacon.StarBeaconAbility.fromId("heal")
                            == org.zifeng.skilltree.beacon.StarBeaconAbility.HEAL
                    && org.zifeng.skilltree.beacon.StarBeaconAbility.fromId("purify")
                            == org.zifeng.skilltree.beacon.StarBeaconAbility.PURIFY
                    && org.zifeng.skilltree.beacon.StarBeaconAbility.fromId("xp")
                            == org.zifeng.skilltree.beacon.StarBeaconAbility.XP
                    && org.zifeng.skilltree.beacon.StarBeaconAbility.fromId("aura_void") == null;

            PlayerSkillRecord beaconRec = new PlayerSkillRecord(UUID.randomUUID());
            beaconRec.setLearnedPoints(Skills.AURA_HEAL, 7);
            beaconRec.setLearnedPoints(Skills.PURIFY_FIELD, 3);
            beaconRec.setLearnedPoints(Skills.AURA_XP, 5);
            boolean levels = org.zifeng.skilltree.beacon.StarBeaconAbility.HEAL
                            .ownerLevel(beaconRec)
                            == (org.zifeng.skilltree.skill.SkillGate.isDisabledByAuthor(Skills.AURA_HEAL) ? 0 : 7)
                    && org.zifeng.skilltree.beacon.StarBeaconAbility.PURIFY
                            .ownerLevel(beaconRec)
                            == (org.zifeng.skilltree.skill.SkillGate.isDisabledByAuthor(Skills.PURIFY_FIELD) ? 0 : 3)
                    && org.zifeng.skilltree.beacon.StarBeaconAbility.XP
                            .ownerLevel(beaconRec)
                            == (org.zifeng.skilltree.skill.SkillGate.isDisabledByAuthor(Skills.AURA_XP) ? 0 : 5);

            var beacon = new org.zifeng.skilltree.blockentity.StarBeaconBlockEntity(net.minecraft.core.BlockPos.ZERO,
                    org.zifeng.skilltree.init.ModBlocks.STAR_BEACON.get().defaultBlockState());
            UUID owner = UUID.randomUUID();
            UUID authorized = UUID.randomUUID();
            beacon.setOwnerUUID(owner);
            beacon.authorize(authorized);
            beacon.setAbility(org.zifeng.skilltree.beacon.StarBeaconAbility.PURIFY);
            beacon.setRadiusTier(9);
            int request = Math.min(1234, Math.min(
                    org.zifeng.skilltree.Config.BEACON_ENERGY_CAPACITY.get(),
                    org.zifeng.skilltree.Config.BEACON_MAX_RECEIVE.get()));
            int accepted;
            try (net.neoforged.neoforge.transfer.transaction.Transaction tx =
                         net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
                accepted = beacon.getEnergyStorage().insert(request, tx);
                tx.commit();
            }
            boolean beState = beacon.isOwner(owner) && beacon.isAuthorized(authorized)
                    && !beacon.isAuthorized(UUID.randomUUID())
                    && beacon.getAbility() == org.zifeng.skilltree.beacon.StarBeaconAbility.PURIFY
                    && beacon.getRadiusTier() == 2 && accepted == request && beacon.getEnergy() == request;

            PlayerSkillSavedData map = new PlayerSkillSavedData();
            map.bindMachine("beacon|test|one", owner);
            map.bindMachine("beacon|test|two", owner);
            map.bindMachine("beacon|test|other", UUID.randomUUID());
            map.unbindMachine("beacon|test|one");
            boolean count = map.countMachinesForOwner(owner, "beacon|") == 1;
            beaconOk = registered && whitelist && levels && beState && count;
        } catch (RuntimeException e) {
            beaconOk = false;
        }
        lines.add("星能信标注册/白名单/等级/权限/能量/计数: " + (beaconOk ? "PASS" : "FAIL"));
        failed += beaconOk ? 0 : 1;

        // 天劫试炼（目标 5）：方块/维度/四档难度/预设白名单/最终技能硬禁/竞技场
        boolean trialOk;
        try {
            Identifier trialRl = Identifier.fromNamespaceAndPath(
                    org.zifeng.skilltree.SkillTreeMod.MOD_ID, "trial_gate");
            boolean gateRegistered = BuiltInRegistries.BLOCK.containsKey(trialRl)
                    && BuiltInRegistries.ITEM.containsKey(trialRl);
            ServerLevel trialLevel = source.getServer().getLevel(
                    org.zifeng.skilltree.trial.TrialManager.TRIAL_DIMENSION);
            boolean dimensionLoaded = trialLevel != null;
            boolean difficultyOk = org.zifeng.skilltree.trial.TrialDifficulty.values().length == 4;
            boolean presetOk = true;
            for (var difficulty : org.zifeng.skilltree.trial.TrialDifficulty.values()) {
                if (difficulty.preset().isEmpty()
                        || difficulty.skillPointReward() < 0
                        || difficulty.trialCoinReward() < 0) {
                    presetOk = false;
                }
                for (var entry : difficulty.preset().entrySet()) {
                    String id = entry.getKey();
                    int level = entry.getValue();
                    if (!Skills.ALL_SKILLS.contains(id)
                            || id.equals(Skills.ULT_MASTER) || id.equals(Skills.AURA_VOID)
                            || level <= 0 || level > Skills.GLOBAL_MAX_SKILL_LEVEL) {
                        presetOk = false;
                    }
                }
            }
            boolean bannedFinal = org.zifeng.skilltree.trial.TrialDifficulty.permanentlyBanned()
                    .containsAll(List.of(Skills.ULT_MASTER, Skills.AURA_VOID));
            PlayerSkillRecord trialRec = new PlayerSkillRecord(UUID.randomUUID());
            trialRec.setLearnedPoints(Skills.ULT_MASTER, 100);
            trialRec.setLearnedPoints(Skills.BODY_HP, 73);
            org.zifeng.skilltree.skill.SkillGate.beginTrial(trialRec.getOwner(),
                    org.zifeng.skilltree.trial.TrialDifficulty.TIER_4.preset(),
                    org.zifeng.skilltree.trial.TrialDifficulty.permanentlyBanned());
            boolean finalBlocked = trialRec.getLearnedPoints(Skills.ULT_MASTER) == 0
                    && !trialRec.isEnabled(Skills.ULT_MASTER)
                    && trialRec.getLearnedPoints(Skills.AURA_VOID) == 0
                    && trialRec.getLearnedPoints(Skills.BODY_HP) == 50;
            org.zifeng.skilltree.skill.SkillGate.endTrial(trialRec.getOwner());
            boolean restored = trialRec.getLearnedPoints(Skills.ULT_MASTER) == 100
                    && trialRec.getLearnedPoints(Skills.BODY_HP) == 73;
            boolean arenaOk = false;
            if (dimensionLoaded) {
                org.zifeng.skilltree.trial.TrialManager.prepareArena(trialLevel);
                arenaOk = trialLevel.getBlockState(new net.minecraft.core.BlockPos(0, 64, 0))
                                .is(net.minecraft.world.level.block.Blocks.SEA_LANTERN)
                        && trialLevel.getBlockState(new net.minecraft.core.BlockPos(16, 66, 16))
                                .is(net.minecraft.world.level.block.Blocks.BARRIER)
                        && trialLevel.getBlockState(new net.minecraft.core.BlockPos(0, 81, 0))
                                .is(net.minecraft.world.level.block.Blocks.BARRIER);
            }
            trialOk = gateRegistered && dimensionLoaded && difficultyOk && presetOk && bannedFinal
                    && finalBlocked && restored && arenaOk;
        } catch (RuntimeException e) {
            trialOk = false;
        }
        lines.add("天劫试炼注册/维度/四档难度/预设/终局硬禁/竞技场: " + (trialOk ? "PASS" : "FAIL"));
        failed += trialOk ? 0 : 1;

        // 子枫 Boss（目标 6）：实体注册、四状态映射与体型/数值梯度
        boolean bossOk;
        try {
            Identifier bossRl = Identifier.fromNamespaceAndPath(
                    org.zifeng.skilltree.SkillTreeMod.MOD_ID, "zifeng_boss");
            boolean bossRegistered = BuiltInRegistries.ENTITY_TYPE.containsKey(bossRl);
            var states = org.zifeng.skilltree.trial.TrialBossState.values();
            boolean stateMapping = states.length == 4
                    && org.zifeng.skilltree.trial.TrialBossState.forDifficulty(
                            org.zifeng.skilltree.trial.TrialDifficulty.TIER_1)
                            == org.zifeng.skilltree.trial.TrialBossState.CALM
                    && org.zifeng.skilltree.trial.TrialBossState.forDifficulty(
                            org.zifeng.skilltree.trial.TrialDifficulty.TIER_2)
                            == org.zifeng.skilltree.trial.TrialBossState.ANGRY
                    && org.zifeng.skilltree.trial.TrialBossState.forDifficulty(
                            org.zifeng.skilltree.trial.TrialDifficulty.TIER_3)
                            == org.zifeng.skilltree.trial.TrialBossState.SORROW
                    && org.zifeng.skilltree.trial.TrialBossState.forDifficulty(
                            org.zifeng.skilltree.trial.TrialDifficulty.TIER_4)
                            == org.zifeng.skilltree.trial.TrialBossState.MADNESS;
            boolean gradients = states[0].scale() == 1.0F && states[1].scale() == 2.0F
                    && states[2].scale() == 3.0F && states[3].scale() == 4.0F
                    && states[0].maxHealth() < states[1].maxHealth()
                    && states[1].maxHealth() < states[2].maxHealth()
                    && states[2].maxHealth() < states[3].maxHealth()
                    && states[0].attackDamage() < states[3].attackDamage();
            boolean rulesOk = org.zifeng.skilltree.trial.BossSkillRules.uncovered().isEmpty()
                    && org.zifeng.skilltree.trial.BossSkillRules.isForbidden(Skills.ULT_MASTER)
                    && org.zifeng.skilltree.trial.BossSkillRules.isForbidden(Skills.AURA_VOID)
                    && org.zifeng.skilltree.trial.BossSkillRules.ruleOf(Skills.ULT_MASTER)
                            == org.zifeng.skilltree.trial.BossSkillRules.Rule.FORBIDDEN
                    && org.zifeng.skilltree.trial.BossSkillRules.ruleOf(Skills.AURA_VOID)
                            == org.zifeng.skilltree.trial.BossSkillRules.Rule.FORBIDDEN
                    && org.zifeng.skilltree.trial.BossSkillRules.ruleOf(Skills.BODY_HP)
                            == org.zifeng.skilltree.trial.BossSkillRules.Rule.BOSS_STAT
                    && org.zifeng.skilltree.trial.BossSkillRules.ruleOf(Skills.BLINK)
                            == org.zifeng.skilltree.trial.BossSkillRules.Rule.BOSS_COMBAT
                    && org.zifeng.skilltree.trial.BossSkillRules.ruleOf(Skills.IRON_FIRE)
                            == org.zifeng.skilltree.trial.BossSkillRules.Rule.BOSS_ARCANE
                    && org.zifeng.skilltree.trial.BossSkillRules.ruleOf(Skills.AURA_TIME)
                            == org.zifeng.skilltree.trial.BossSkillRules.Rule.EXCLUDED_WORLD
                    && org.zifeng.skilltree.trial.BossSkillRules.ruleOf(Skills.LOOT_BOMB)
                            == org.zifeng.skilltree.trial.BossSkillRules.Rule.EXCLUDED_PLAYER_ONLY
                    && org.zifeng.skilltree.trial.BossSkillRules.arcanePulseMultiplier() > 1.0
                    && org.zifeng.skilltree.trial.BossSkillRules.count(org.zifeng.skilltree.trial.BossSkillRules.Rule.BOSS_STAT) > 0
                    && org.zifeng.skilltree.trial.BossSkillRules.count(org.zifeng.skilltree.trial.BossSkillRules.Rule.BOSS_COMBAT) > 0;
            bossOk = bossRegistered && stateMapping && gradients && rulesOk;
        } catch (RuntimeException e) {
            bossOk = false;
        }
        lines.add("子枫 Boss 注册/四状态/难度映射/技能规则覆盖: " + (bossOk ? "PASS" : "FAIL"));
        failed += bossOk ? 0 : 1;

        // 第四轮：Boss 特效投射物（飞剑/锤子/三叉戟）必须存在；第二轮反馈提高其 Boss 级伤害，
        // 并保留锤击的破甲真伤与最大生命百分比。
        boolean projectileStylesOk;
        try {
            var styles = org.zifeng.skilltree.trial.BossProjectileStyle.values();
            boolean threeForms = styles.length == 3
                    && org.zifeng.skilltree.trial.BossProjectileStyle.SWORD.id() == 0
                    && org.zifeng.skilltree.trial.BossProjectileStyle.HAMMER.id() == 1
                    && org.zifeng.skilltree.trial.BossProjectileStyle.TRIDENT.id() == 2;
            boolean damageConstants = true;
            for (var style : styles) {
                if (style.baseDamage() < 30.0F || style.baseDamage() > 80.0F
                        || style.radius() <= 0.0F || style.flightTicks() <= 0 || style.impactTicks() <= 0) {
                    damageConstants = false;
                }
            }
            boolean pierceConstants = org.zifeng.skilltree.trial.BossProjectileStyle.HAMMER.piercing()
                    && org.zifeng.skilltree.trial.BossProjectileStyle.HAMMER.maxHealthPercent() > 0.0F
                    && !org.zifeng.skilltree.trial.BossProjectileStyle.SWORD.piercing()
                    && !org.zifeng.skilltree.trial.BossProjectileStyle.TRIDENT.piercing();
            projectileStylesOk = threeForms && damageConstants && pierceConstants;
        } catch (RuntimeException e) {
            projectileStylesOk = false;
        }
        lines.add("Boss 特效投射物三形态/伤害与破甲常量: " + (projectileStylesOk ? "PASS" : "FAIL"));
        failed += projectileStylesOk ? 0 : 1;

        // 追加反馈：Boss 必须低空悬浮、更频繁空中瞬移，并使用高频多量飞剑弹幕。
        boolean bossRhythmOk;
        try {
            boolean hoverOk = true;
            boolean teleportOk = true;
            boolean barrageOk = true;
            for (var state : org.zifeng.skilltree.trial.TrialBossState.values()) {
                if (state.hoverHeight() < 1.0D || state.hoverHeight() > 2.0D) {
                    hoverOk = false;
                }
                if (state.teleportIntervalTicks() < 30 || state.teleportIntervalTicks() > 60) {
                    teleportOk = false;
                }
                if (state.swordBarrageProjectilesPerTick() < 2
                        || state.heavyVolleyIntervalTicks() < 40
                        || state.heavyVolleyIntervalTicks() > 100
                        || state.meleeAttackIntervalTicks() < 4
                        || state.meleeAttackIntervalTicks() > 10) {
                    barrageOk = false;
                }
            }
            boolean constantsOk = org.zifeng.skilltree.entity.ZifengBossEntity.SWORD_BARRAGE_PERIOD_TICKS == 15
                    && org.zifeng.skilltree.entity.ZifengBossEntity.SWORD_BARRAGE_WINDOW_TICKS == 4;
            bossRhythmOk = hoverOk && teleportOk && barrageOk && constantsOk;
        } catch (RuntimeException e) {
            bossRhythmOk = false;
        }
        lines.add("Boss 低空悬浮/空中瞬移/飞剑弹幕节奏: " + (bossRhythmOk ? "PASS" : "FAIL"));
        failed += bossRhythmOk ? 0 : 1;

        // 星门/星能信标/转换机配方必须由数据包正常加载，避免“只有配方文件、游戏内配方管理器没有”。
        boolean recipeLoadOk;
        try {
            var recipeManager = source.getServer().getRecipeManager();
            String modId = org.zifeng.skilltree.SkillTreeMod.MOD_ID;
            recipeLoadOk = recipeManager.byKey(net.minecraft.resources.ResourceKey.create(
                            net.minecraft.core.registries.Registries.RECIPE,
                            Identifier.fromNamespaceAndPath(modId, "trial_gate"))).isPresent()
                    && recipeManager.byKey(net.minecraft.resources.ResourceKey.create(
                            net.minecraft.core.registries.Registries.RECIPE,
                            Identifier.fromNamespaceAndPath(modId, "star_beacon"))).isPresent()
                    && recipeManager.byKey(net.minecraft.resources.ResourceKey.create(
                            net.minecraft.core.registries.Registries.RECIPE,
                            Identifier.fromNamespaceAndPath(modId, "star_energy_converter"))).isPresent();
        } catch (RuntimeException e) {
            recipeLoadOk = false;
        }
        lines.add("星门/星能信标/转换机配方加载: " + (recipeLoadOk ? "PASS" : "FAIL"));
        failed += recipeLoadOk ? 0 : 1;

        // 目标 7/8：试炼金币与限购记录存档、商店目录解析
        boolean coinShopOk;
        try {
            PlayerSkillRecord coinRecord = new PlayerSkillRecord(UUID.randomUUID());
            coinRecord.addTrialCoins(80);
            coinRecord.addShopPurchaseCount("starlight_ring", 1);
            PlayerSkillRecord coinLoaded = PlayerSkillRecord.load(coinRecord.save());
            boolean coinPersist = coinLoaded != null
                    && coinLoaded.getTrialCoins() == 80
                    && coinLoaded.getShopPurchaseCount("starlight_ring") == 1;
            boolean clampOk = coinLoaded != null
                    && coinLoaded.addTrialCoins(-1000) == -80
                    && coinLoaded.getTrialCoins() == 0;
            String catalogJson;
            try (java.io.InputStream in = SkillTreeAdminCommands.class
                    .getResourceAsStream("/shop/default_catalog.json")) {
                catalogJson = in == null ? "" : new String(in.readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
            }
            List<org.zifeng.skilltree.shop.ShopProduct> products =
                    org.zifeng.skilltree.shop.ShopCatalogCodec.parse(catalogJson);
            boolean catalogOk = products.size() >= 4;
            for (org.zifeng.skilltree.shop.ShopProduct product : products) {
                Identifier location = Identifier.tryParse(product.itemId());
                var catalogItem = location == null ? null : BuiltInRegistries.ITEM.getValue(location);
                if (catalogItem == null || catalogItem == net.minecraft.world.item.Items.AIR) {
                    catalogOk = false;
                }
            }
            catalogOk &= products.stream().anyMatch(product -> "starlight_ring".equals(product.productId())
                    && product.enabled() && product.price() > 0 && product.perPlayerLimit() == 1);
            org.zifeng.skilltree.shop.ShopProduct componentProduct = new org.zifeng.skilltree.shop.ShopProduct(
                    "selftest_components", "zifeng_s_custom_skill_tree:stardust_flask", 1, 1,
                    "", "", "test", true, 0, "{\"minecraft:max_stack_size\":16}");
            ItemStack componentStack = org.zifeng.skilltree.shop.ShopItemStacks.prototype(
                    componentProduct, source.getLevel().registryAccess());
            boolean componentsOk = org.zifeng.skilltree.shop.ShopItemStacks.isValid(
                    componentProduct, source.getLevel().registryAccess())
                    && !componentStack.isEmpty() && componentStack.getMaxStackSize() == 16;
            List<org.zifeng.skilltree.shop.ShopProduct> parsedComponents =
                    org.zifeng.skilltree.shop.ShopCatalogCodec.parse(
                            "{\"items\":[{\"productId\":\"selftest_components\","
                                    + "\"item\":\"zifeng_s_custom_skill_tree:stardust_flask\","
                                    + "\"components\":{\"minecraft:max_stack_size\":16}}]}");
            componentsOk &= parsedComponents.size() == 1
                    && !parsedComponents.get(0).componentsJson().isBlank()
                    && org.zifeng.skilltree.shop.ShopItemStacks.isValid(
                            parsedComponents.get(0), source.getLevel().registryAccess());
            coinShopOk = coinPersist && clampOk && catalogOk && componentsOk;
        } catch (Exception e) {
            coinShopOk = false;
        }
        lines.add("试炼金币存档/限购记录/商店目录与组件解析: " + (coinShopOk ? "PASS" : "FAIL"));
        failed += coinShopOk ? 0 : 1;

        lines.add("结果: " + (failed == 0 ? "全部通过" : failed + " 项失败"));
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal("[SelfTest] " + line), false);
        }
        return failed == 0 ? 1 : 0;
    }

    /** 构造只含单个已学技能的最小旧存档标签并走真实的 PlayerSkillRecord.load 迁移。 */
    private static PlayerSkillRecord loadSingleSkill(String skillId, int points, boolean lvCompressed) {
        CompoundTag root = new CompoundTag();
        root.putIntArray("Owner", net.minecraft.core.UUIDUtil.uuidToIntArray(UUID.randomUUID()));
        root.putDouble("SkillPoints", 0.0);
        ListTag learnedList = new ListTag();
        CompoundTag entry = new CompoundTag();
        entry.putString("Id", skillId);
        entry.putInt("Points", points);
        learnedList.add(entry);
        root.put("LearnedSkills", learnedList);
        if (lvCompressed) {
            root.putBoolean("LvCompressed", true);
        }
        return PlayerSkillRecord.load(root);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-9;
    }

    // ══════════ 战利品大爆发·掉落黑名单指令（★ 2026-09-30）══════════
    //   用于「战利品大爆发」模式 3（自定义黑名单）：命中黑名单的掉落不参与爆发。
    //   条目两种形式：① 物品 id（ns:path）② 标签（#ns:path，含 forge: 等通用标签）。
    //   数据存在 PlayerSkillRecord（每玩家），与 /hmd 同一套思路。

    /**
     * {@code add} 的候选框：当前【手持物品】的注册名 + 它的【全部标签】（★ 用户重点要求）。
     *
     * <p>一个物品会带很多标签（含 {@code forge:} 等通用标签），全部列出并去重，
     * 玩家可直接用 id 或任一标签添加。非玩家执行（命令方块/控制台）时不给候选。
     */
    private static CompletableFuture<Suggestions> suggestHeldItemAndTags(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        // ⚠️ 2026-09-30：参数是 greedyString——word() 的字符集不允许【:】与【#】，
        //    所以 /... lootblacklist add #forge:tools 会直接报错（红字），必须换掉。
        //    这里按已输入前缀过滤（标签很多，不过滤会刷屏）。
        final String typed = builder.getRemainingLowerCase();
        try {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            ItemStack held = player.getMainHandItem();
            if (!held.isEmpty()) {
                // ① 物品注册名
                String id = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
                if (id.toLowerCase(java.util.Locale.ROOT).startsWith(typed)) {
                    builder.suggest(id);
                }
                // ② 全部标签（带 # 前缀；同一标签不会重复出现，ItemStack.getTags() 本身去重）
                java.util.Iterator<net.minecraft.tags.TagKey<Item>> it = held.typeHolder().tags().iterator();
                while (it.hasNext()) {
                    String tag = "#" + it.next().location();
                    if (tag.toLowerCase(java.util.Locale.ROOT).startsWith(typed)) {
                        builder.suggest(tag);
                    }
                }
            }
        } catch (Throwable ignored) {
            // 取不到玩家（控制台/命令方块）→ 不给候选，手输也能用
        }
        return builder.buildFuture();
    }

    /** {@code remove} 的候选框：当前黑名单里的现有条目 */
    private static CompletableFuture<Suggestions> suggestLootBlacklist(
            CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        final String typed = builder.getRemainingLowerCase();
        PlayerSkillRecord record = lootBlacklistRecord(ctx);
        if (record != null) {
            for (String e : record.getLootBlacklist()) {
                if (e.toLowerCase(java.util.Locale.ROOT).startsWith(typed)) {
                    builder.suggest(e);
                }
            }
        }
        return builder.buildFuture();
    }

    /** 取执行玩家的技能记录（非玩家/无 serverLevel 返回 null） */
    private static PlayerSkillRecord lootBlacklistRecord(CommandContext<CommandSourceStack> ctx) {
        try {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            return PlayerSkillSavedData.get(player.level()).getOrCreatePlayer(player.getUUID());
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 把玩家输入规范化成黑名单条目。
     *
     * <ul>
     *   <li>{@code #ns:path} → 标签，只校验格式（标签是否真实存在无法廉价校验，匹配时自然失效）；</li>
     *   <li>{@code ns:path} → 物品 id，要求注册表里真的存在（顺手支持方块 id → asItem，与 /hmd 一致），
     *       并存成【规范化后的物品注册名】以保证匹配命中。</li>
     * </ul>
     *
     * @return 规范化条目；非法返回 null
     */
    private static String normalizeLootEntry(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim();
        if (s.startsWith("#")) {
            Identifier tag = Identifier.tryParse(s.substring(1));
            return tag == null ? null : "#" + tag;
        }
        Identifier loc = Identifier.tryParse(s);
        if (loc == null) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.getValue(loc);
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            // 方块 id 兼容（如 minecraft:stone）——与 /hmd 的 resolveItem 一致
            var block = BuiltInRegistries.BLOCK.getValue(loc);
            item = (block == null) ? null : block.asItem();
        }
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            return null;
        }
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** 新增/移除一条掉落黑名单（add=true 新增） */
    private static int modifyLootBlacklist(CommandContext<CommandSourceStack> ctx, boolean add) {
        CommandSourceStack source = ctx.getSource();
        String raw = StringArgumentType.getString(ctx, ENTRY_ARGUMENT_NAME);
        String entry = normalizeLootEntry(raw);
        if (entry == null) {
            source.sendFailure(Component.translatable(LANG + "lootbl_bad_entry", raw));
            return 0;
        }
        PlayerSkillRecord record = lootBlacklistRecord(ctx);
        if (record == null) {
            return 0;
        }
        final String shown = entry;
        if (add) {
            boolean added = record.addLootBlacklist(entry);
            source.sendSuccess(() -> Component.translatable(
                    LANG + (added ? "lootbl_added" : "lootbl_exists"), shown), false);
        } else {
            boolean removed = record.removeLootBlacklist(entry);
            source.sendSuccess(() -> Component.translatable(
                    LANG + (removed ? "lootbl_removed" : "lootbl_not_in"), shown), false);
        }
        return 1;
    }

    /** 无参数时列出当前黑名单 */
    private static int executeLootBlacklistList(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        PlayerSkillRecord record = lootBlacklistRecord(ctx);
        if (record == null) {
            return 0;
        }
        var entries = record.getLootBlacklist();
        if (entries.isEmpty()) {
            source.sendSuccess(() -> Component.translatable(LANG + "lootbl_empty"), false);
        } else {
            source.sendSuccess(() -> Component.translatable(LANG + "lootbl_list",
                    entries.size(), String.join(", ", entries)), false);
        }
        return 1;
    }

    /** /zifengskilltree reset：硬清空目标玩家技能数据（全部技能 + 技能点归零，不返还） */
    private static int executeReset(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        UUID uuid = profile.id();
        ServerLevel overworld = source.getServer().overworld();
        PlayerSkillSavedData data = PlayerSkillSavedData.get(overworld);
        PlayerSkillRecord record = data.getOrCreatePlayer(uuid);
        record.hardReset();
        data.setDirty();

        ServerPlayer online = source.getServer().getPlayerList().getPlayer(uuid);
        if (online != null) {
            // 顺序参照 SkillEvents.onPlayerLogout + ResetSkillC2SPacket（空 record 重挂 = 全移除）
            SkillEffects.applyAll(online, record); // 1) 移除全部技能属性修饰符
            UltimateEvents.resetFlyingSpeed(online); // 2) 还原原版飞行速度（防残留持久化）
            UltimateEvents.clearPlayerFlight(online); // 3) 回收技能飞行权限（非创造才关闭，不误关他模组飞行）
            UltimateEvents.clearPlayer(online); // 4) 清理终极被动 static 状态（连击/金身冷却等）
            AuraEvents.onPlayerLogout(online); // 5) 解除时之环/晴空环全局锁定计数并恢复 gamerule
            GiftEvents.onPlayerLogout(online); // 6) 清理子枫的馈赠在线计时
            org.zifeng.skilltree.network.ModNetwork.sendToPlayer(online, SkillTreeDataS2CPacket.from(record)); // 7) 全量同步客户端
            source.sendSuccess(() -> Component.translatable(LANG + "admin_reset_done_online", displayName(profile)), false);
        } else {
            source.sendSuccess(() -> Component.translatable(LANG + "admin_reset_done_offline", displayName(profile)), false);
        }
        return 1;
    }

    /** /zifengskilltree points set：设置目标玩家技能点 */
    private static int executeSetPoints(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        int amount = IntegerArgumentType.getInteger(ctx, AMOUNT_ARGUMENT_NAME);
        UUID uuid = profile.id();
        PlayerSkillSavedData data = PlayerSkillSavedData.get(source.getServer().overworld());
        PlayerSkillRecord record = data.getOrCreatePlayer(uuid);
        record.setSkillPoints(amount);
        org.zifeng.skilltree.SkillTreeMod.LOGGER.debug(
                "[技能点来源] source=admin action=set target={} amount={}", uuid, amount);
        data.setDirty();
        syncIfOnline(source, uuid, record);
        source.sendSuccess(() -> Component.translatable(LANG + "admin_points_set", displayName(profile), fmt(record.getSkillPoints())), false);
        return 1;
    }

    /** /zifengskilltree points add：增加/扣除目标玩家技能点（负数 = 扣除） */
    private static int executeAddPoints(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        int amount = IntegerArgumentType.getInteger(ctx, AMOUNT_ARGUMENT_NAME);
        UUID uuid = profile.id();
        PlayerSkillSavedData data = PlayerSkillSavedData.get(source.getServer().overworld());
        PlayerSkillRecord record = data.getOrCreatePlayer(uuid);
        if (amount >= 0) {
            SkillPointSource.ADMIN.grant(record, amount);
        } else {
            record.setSkillPoints(record.getSkillPoints() + amount);
            org.zifeng.skilltree.SkillTreeMod.LOGGER.debug(
                    "[技能点来源] source=admin action=add target={} amount={}", uuid, amount);
        }
        data.setDirty();
        syncIfOnline(source, uuid, record);
        String signed = amount >= 0 ? "+" + amount : String.valueOf(amount);
        source.sendSuccess(() -> Component.translatable(LANG + "admin_points_add", displayName(profile), signed, fmt(record.getSkillPoints())), false);
        return 1;
    }

    /** /zifengskilltree coins set：设置试炼金币余额（OP 测试入口；正常来源只有试炼）。 */
    private static int executeSetCoins(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        int amount = IntegerArgumentType.getInteger(ctx, AMOUNT_ARGUMENT_NAME);
        UUID uuid = profile.id();
        PlayerSkillSavedData data = PlayerSkillSavedData.get(source.getServer().overworld());
        PlayerSkillRecord record = data.getOrCreatePlayer(uuid);
        int before = record.getTrialCoins();
        record.setTrialCoins(amount);
        data.setDirty();
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(uuid);
        if (online != null) {
            org.zifeng.skilltree.network.TrialCoinS2CPacket.send(online, record.getTrialCoins(),
                    record.getTrialCoins() - before);
        }
        source.sendSuccess(() -> Component.translatable(LANG + "admin_coins_set",
                displayName(profile), record.getTrialCoins()), false);
        return 1;
    }

    /** /zifengskilltree coins add：增加/扣除试炼金币（负数 = 扣除，余额不低于 0）。 */
    private static int executeAddCoins(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        int amount = IntegerArgumentType.getInteger(ctx, AMOUNT_ARGUMENT_NAME);
        UUID uuid = profile.id();
        PlayerSkillSavedData data = PlayerSkillSavedData.get(source.getServer().overworld());
        PlayerSkillRecord record = data.getOrCreatePlayer(uuid);
        int delta = record.addTrialCoins(amount);
        data.setDirty();
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(uuid);
        if (online != null) {
            org.zifeng.skilltree.network.TrialCoinS2CPacket.send(online, record.getTrialCoins(), delta);
        }
        String signed = amount >= 0 ? "+" + amount : String.valueOf(amount);
        source.sendSuccess(() -> Component.translatable(LANG + "admin_coins_add",
                displayName(profile), signed, record.getTrialCoins()), false);
        return 1;
    }

    /**
     * /zifengskilltree skill set <player> <skill> <level>（仅用于测试与恢复）。
     * 直接写入 raw 技能等级并把生效等级设为同级，不扣技能点；正式玩法不应依赖此入口。
     */
    private static int executeSetSkill(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        String skillId = StringArgumentType.getString(ctx, SKILL_ARGUMENT_NAME);
        if (!Skills.ALL_SKILLS.contains(skillId)) {
            source.sendFailure(Component.translatable(LANG + "admin_skill_unknown", skillId));
            return 0;
        }
        int level = IntegerArgumentType.getInteger(ctx, LEVEL_ARGUMENT_NAME);
        int max = Skills.getMaxPoints(skillId);
        if (level > max) {
            source.sendFailure(Component.translatable(LANG + "admin_skill_over_max", skillId, max));
            return 0;
        }
        UUID uuid = profile.id();
        PlayerSkillSavedData data = PlayerSkillSavedData.get(source.getServer().overworld());
        PlayerSkillRecord record = data.getOrCreatePlayer(uuid);
        record.setLearnedPoints(skillId, level);
        record.setActiveLevel(skillId, level);
        data.setDirty();
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(uuid);
        if (online != null) {
            SkillEffects.applyAll(online, record);
            UltEventsClearIfNeeded(online);
            syncIfOnline(source, uuid, record);
        }
        source.sendSuccess(() -> Component.translatable(LANG + "admin_skill_set",
                displayName(profile), skillId, level), false);
        return 1;
    }

    private static void UltEventsClearIfNeeded(ServerPlayer online) {
        // 若测试命令把提供飞行的技能降到 0，立即回收本模组授予的飞行权限；不影响创造模式。
        UltimateEvents.clearPlayerFlight(online);
    }

    /** /zifengskilltree trial start：OP 测试入口，跳过门槛直接按难度开始试炼。 */
    private static int executeAdminTrialStart(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(profile.id());
        if (online == null) {
            source.sendFailure(Component.translatable(LANG + "admin_trial_online_only"));
            return 0;
        }
        int tier = IntegerArgumentType.getInteger(ctx, "tier");
        var difficulty = org.zifeng.skilltree.trial.TrialDifficulty.byIndex(tier - 1);
        boolean started = org.zifeng.skilltree.trial.TrialManager.adminStart(online, difficulty);
        if (!started) {
            source.sendFailure(Component.translatable(LANG + "admin_trial_start_failed"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(LANG + "admin_trial_started",
                displayName(profile), tier), false);
        return 1;
    }

    /** /zifengskilltree trial menu <player>：打开难度界面（测试/验收；仍受忙碌与试炼中检查）。 */
    private static int executeAdminTrialMenu(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(profile.id());
        if (online == null) {
            source.sendFailure(Component.translatable(LANG + "admin_trial_online_only"));
            return 0;
        }
        if (!org.zifeng.skilltree.trial.TrialManager.openGateMenu(online)) {
            source.sendFailure(Component.translatable(LANG + "admin_trial_menu_failed", displayName(profile)));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(LANG + "admin_trial_menu_opened",
                displayName(profile)), false);
        return 1;
    }

    /** /zifengskilltree shop reload：重新读取 config 中的商店目录并同步所有在线玩家。 */
    private static int executeShopReload(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        int count = org.zifeng.skilltree.shop.TrialShopCatalog.reload(source.getServer().registryAccess());
        org.zifeng.skilltree.shop.TrialShopCatalog.broadcast(source.getServer());
        source.sendSuccess(() -> Component.translatable(LANG + "shop_reload_success", count), false);
        return 1;
    }

    /**
     * /zifengskilltree points quest：按“任务奖励”来源给目标玩家加技能点。
     * 供 FTB Quests 的命令奖励调用；与一般 OP 的 points add/set 分开，受 questRewards 开关控制。
     */
    private static int executeQuestPoints(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!SkillPointSource.QUEST_REWARDS.isEnabled()) {
            source.sendFailure(Component.translatable(LANG + "admin_quest_source_disabled"));
            return 0;
        }
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        int amount = IntegerArgumentType.getInteger(ctx, AMOUNT_ARGUMENT_NAME);
        UUID uuid = profile.id();
        PlayerSkillSavedData data = PlayerSkillSavedData.get(source.getServer().overworld());
        PlayerSkillRecord record = data.getOrCreatePlayer(uuid);
        if (!SkillPointSource.QUEST_REWARDS.grant(record, amount)) {
            source.sendFailure(Component.translatable(LANG + "admin_quest_source_disabled"));
            return 0;
        }
        data.setDirty();
        syncIfOnline(source, uuid, record);
        source.sendSuccess(() -> Component.translatable(LANG + "admin_quest_points",
                displayName(profile), amount, fmt(record.getSkillPoints())), false);
        return 1;
    }

    /**
     * /zifengskilltree points questteam：按任务奖励来源给目标玩家所在 FTB Teams 队伍全体成员发点。
     * 每位成员各得 amount 点；离线成员也写入其技能数据。未安装 FTB Teams 或没有队伍时安全失败。
     */
    private static int executeQuestTeamPoints(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (!SkillPointSource.QUEST_REWARDS.isEnabled()) {
            source.sendFailure(Component.translatable(LANG + "admin_quest_source_disabled"));
            return 0;
        }
        NameAndId profile = resolveProfile(ctx);
        if (profile == null || profile.id() == null) {
            source.sendFailure(Component.translatable(LANG + "admin_player_not_found"));
            return 0;
        }
        java.util.Set<UUID> members = org.zifeng.skilltree.compat.FtbTeamsCompat.getTeamMembers(profile.id());
        if (members.isEmpty()) {
            source.sendFailure(Component.translatable(LANG + "admin_quest_team_unavailable"));
            return 0;
        }
        int amount = IntegerArgumentType.getInteger(ctx, AMOUNT_ARGUMENT_NAME);
        PlayerSkillSavedData data = PlayerSkillSavedData.get(source.getServer().overworld());
        int grantedMembers = 0;
        for (UUID uuid : members) {
            PlayerSkillRecord record = data.getOrCreatePlayer(uuid);
            if (SkillPointSource.QUEST_REWARDS.grant(record, amount)) {
                grantedMembers++;
                syncIfOnline(source, uuid, record);
            }
        }
        data.setDirty();
        int count = grantedMembers;
        source.sendSuccess(() -> Component.translatable(LANG + "admin_quest_team_points",
                count, amount), false);
        return 1;
    }

    /** 目标玩家在线时全量同步技能数据（纯数值改动无需 applyAll，技能树缓存/UI 需要刷新） */
    private static void syncIfOnline(CommandSourceStack source, UUID uuid, PlayerSkillRecord record) {
        ServerPlayer online = source.getServer().getPlayerList().getPlayer(uuid);
        if (online != null) {
            org.zifeng.skilltree.network.ModNetwork.sendToPlayer(online, SkillTreeDataS2CPacket.from(record));
        }
    }

    /** 解析玩家参数：GameProfileArgument 支持 @选择器（在线）/玩家名（usercache）/UUID，失败返回 null */
    private static NameAndId resolveProfile(CommandContext<CommandSourceStack> ctx) {
        try {
            Collection<NameAndId> profiles = GameProfileArgument.getGameProfiles(ctx, PLAYER_ARGUMENT_NAME);
            if (profiles.isEmpty()) {
                return null;
            }
            return profiles.iterator().next();
        } catch (CommandSyntaxException e) {
            return null;
        }
    }

    /** 显示名：优先玩家名，纯 UUID 参数时回退 UUID */
    private static String displayName(NameAndId profile) {
        String name = profile.name();
        return name != null && !name.isBlank() ? name : profile.id().toString();
    }

    /** 点数格式化：整数不带小数位（1 → "1"，1.5 → "1.5"） */
    private static String fmt(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }
}
