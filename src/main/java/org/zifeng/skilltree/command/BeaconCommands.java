package org.zifeng.skilltree.command;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.zifeng.skilltree.blockentity.StarBeaconBlockEntity;
import org.zifeng.skilltree.data.PlayerSkillSavedData;

import java.util.Collection;
import java.util.UUID;

/**
 * 星能信标的玩家权限管理指令（目标 4，2026-12-20）。
 * 目标信标由执行者准星指向（16 格内）；只有所有者能授权/撤销/转让。
 */
public final class BeaconCommands {
    private static final String LANG = "chat.zifeng_s_custom_skill_tree.";
    private static final String PLAYER_ARG = "player";

    private BeaconCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("starbeacon")
                .requires(source -> source.hasPermission(0))
                .executes(ctx -> help(ctx))
                .then(Commands.literal("help").executes(ctx -> help(ctx)))
                .then(Commands.literal("authorize")
                        .then(Commands.argument(PLAYER_ARG, GameProfileArgument.gameProfile())
                                .executes(BeaconCommands::authorize)))
                .then(Commands.literal("revoke")
                        .then(Commands.argument(PLAYER_ARG, GameProfileArgument.gameProfile())
                                .executes(BeaconCommands::revoke)))
                .then(Commands.literal("transfer")
                        .then(Commands.argument(PLAYER_ARG, GameProfileArgument.gameProfile())
                                .executes(BeaconCommands::transfer))));
    }

    private static int help(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.translatable(LANG + "beacon_help_1"), false);
        ctx.getSource().sendSuccess(() -> Component.translatable(LANG + "beacon_help_2"), false);
        ctx.getSource().sendSuccess(() -> Component.translatable(LANG + "beacon_help_3"), false);
        return 1;
    }

    private static int authorize(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = player(ctx);
        if (player == null) {
            return 0;
        }
        StarBeaconBlockEntity beacon = ownedTargetBeacon(player);
        if (beacon == null) {
            return 0;
        }
        GameProfile target = profile(ctx);
        if (target == null || target.getId() == null) {
            return fail(ctx, "beacon_player_not_found");
        }
        if (target.getId().equals(player.getUUID())) {
            return fail(ctx, "beacon_target_is_owner");
        }
        if (beacon.isAuthorized(target.getId())) {
            return fail(ctx, "beacon_already_authorized", displayName(target));
        }
        beacon.authorize(target.getId());
        ctx.getSource().sendSuccess(() -> Component.translatable(
                LANG + "beacon_authorized", displayName(target)), false);
        return 1;
    }

    private static int revoke(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = player(ctx);
        if (player == null) {
            return 0;
        }
        StarBeaconBlockEntity beacon = ownedTargetBeacon(player);
        if (beacon == null) {
            return 0;
        }
        GameProfile target = profile(ctx);
        if (target == null || target.getId() == null) {
            return fail(ctx, "beacon_player_not_found");
        }
        if (beacon.isOwner(target.getId())) {
            return fail(ctx, "beacon_cannot_revoke_owner");
        }
        if (!beacon.getAuthorized().contains(target.getId())) {
            return fail(ctx, "beacon_not_authorized", displayName(target));
        }
        beacon.revoke(target.getId());
        ctx.getSource().sendSuccess(() -> Component.translatable(
                LANG + "beacon_revoked", displayName(target)), false);
        return 1;
    }

    private static int transfer(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = player(ctx);
        if (player == null) {
            return 0;
        }
        StarBeaconBlockEntity beacon = ownedTargetBeacon(player);
        if (beacon == null) {
            return 0;
        }
        GameProfile target = profile(ctx);
        if (target == null || target.getId() == null) {
            return fail(ctx, "beacon_player_not_found");
        }
        if (target.getId().equals(player.getUUID())) {
            return fail(ctx, "beacon_target_is_owner");
        }
        ServerLevel level = player.serverLevel();
        PlayerSkillSavedData data = PlayerSkillSavedData.get(level);
        int targetCount = data.countMachinesForOwner(target.getId(), "beacon|");
        if (targetCount >= org.zifeng.skilltree.Config.BEACON_MAX_PER_PLAYER.get()) {
            return fail(ctx, "beacon_target_limit");
        }
        beacon.clearAuthorized();
        beacon.setOwnerUUID(target.getId());
        data.bindMachine(StarBeaconBlockEntity.machineKey(level, beacon.getBlockPos()), target.getId());
        ctx.getSource().sendSuccess(() -> Component.translatable(
                LANG + "beacon_transferred", displayName(target)), false);
        return 1;
    }

    private static ServerPlayer player(CommandContext<CommandSourceStack> ctx) {
        if (ctx.getSource().getEntity() instanceof ServerPlayer player) {
            return player;
        }
        ctx.getSource().sendFailure(Component.translatable(LANG + "beacon_command_only_player"));
        return null;
    }

    private static GameProfile profile(CommandContext<CommandSourceStack> ctx) {
        try {
            Collection<GameProfile> profiles = GameProfileArgument.getGameProfiles(ctx, PLAYER_ARG);
            return profiles.isEmpty() ? null : profiles.iterator().next();
        } catch (CommandSyntaxException e) {
            return null;
        }
    }

    private static StarBeaconBlockEntity ownedTargetBeacon(ServerPlayer player) {
        HitResult hit = player.pick(16.0, 0.0F, false);
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK
                && player.level().getBlockEntity(blockHit.getBlockPos()) instanceof StarBeaconBlockEntity beacon) {
            if (beacon.isOwner(player.getUUID())) {
                return beacon;
            }
            player.sendSystemMessage(Component.translatable(LANG + "beacon_not_owner"));
            return null;
        }
        player.sendSystemMessage(Component.translatable(LANG + "beacon_look_at_beacon"));
        return null;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(Component.translatable(LANG + key, args));
        return 0;
    }

    private static String displayName(GameProfile profile) {
        return profile.getName() != null && !profile.getName().isBlank()
                ? profile.getName() : profile.getId().toString();
    }
}
