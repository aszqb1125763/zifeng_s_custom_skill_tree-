package org.zifeng.skilltree.trial;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.zifeng.skilltree.init.ModItems;

import java.util.List;
import java.util.function.Supplier;

/**
 * 试炼通关随机物品池（目标 7）。
 * 每个难度档位使用不同的权重池；池中物品都是独立注册的试炼奖励物品，
 * 不经过玩家战利品倍率/黑名单或技能树掉落系统。
 */
public final class TrialRewardPool {
    private TrialRewardPool() {
    }

    private record Roll(int weight, Supplier<Item> item) {
    }

    private static final List<List<Roll>> POOLS = List.of(
            List.of(roll(7, ModItems.STARDUST_FLASK), roll(1, ModItems.TRIAL_BLADE)),
            List.of(roll(5, ModItems.STARDUST_FLASK), roll(2, ModItems.TRIAL_BLADE)),
            List.of(roll(3, ModItems.STARDUST_FLASK), roll(2, ModItems.TRIAL_BLADE),
                    roll(1, ModItems.STARLIGHT_RING)),
            List.of(roll(2, ModItems.STARDUST_FLASK), roll(2, ModItems.TRIAL_BLADE),
                    roll(1, ModItems.STARLIGHT_RING), roll(1, ModItems.ECHO_AMULET))
    );

    private static Roll roll(int weight, net.neoforged.neoforge.registries.DeferredItem<? extends Item> item) {
        return new Roll(weight, item::get);
    }

    public static ItemStack roll(ServerPlayer player, TrialDifficulty difficulty) {
        if (player == null || difficulty == null) {
            return ItemStack.EMPTY;
        }
        List<Roll> pool = POOLS.get(Math.max(0, Math.min(POOLS.size() - 1, difficulty.ordinal())));
        int totalWeight = 0;
        for (Roll roll : pool) {
            totalWeight += roll.weight();
        }
        if (totalWeight <= 0) {
            return ItemStack.EMPTY;
        }
        int pick = player.getRandom().nextInt(totalWeight);
        for (Roll roll : pool) {
            pick -= roll.weight();
            if (pick < 0) {
                return new ItemStack(roll.item().get());
            }
        }
        return ItemStack.EMPTY;
    }
}
