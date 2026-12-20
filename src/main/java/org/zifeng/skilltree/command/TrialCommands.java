package org.zifeng.skilltree.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.zifeng.skilltree.trial.TrialManager;

/**
 * 天劫试炼玩家指令（目标 5）/trial leave：
 * - 倒计时中：取消倒计时；
 * - 试炼中：安全退出，恢复原位置并清空试炼预设；
 * - 不在试炼中：提示。
 */
public final class TrialCommands {
    private TrialCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("trial")
                .requires(Commands.hasPermission(Commands.LEVEL_ALL))
                .executes(TrialCommands::help)
                .then(Commands.literal("leave").executes(TrialCommands::leave))
                .then(Commands.literal("cancel").executes(TrialCommands::leave)));
    }

    private static int help(CommandContext<CommandSourceStack> ctx) {
        ctx.getSource().sendSuccess(() -> Component.translatable(
                "chat.zifeng_s_custom_skill_tree.trial_help"), false);
        return 1;
    }

    private static int leave(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        TrialManager.leaveTrial(player);
        return 1;
    }
}
