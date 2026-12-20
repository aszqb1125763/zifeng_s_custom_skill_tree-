package org.zifeng.skilltree.event;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.data.PlayerSkillSavedData;
import org.zifeng.skilltree.entity.ZifengBossEntity;
import org.zifeng.skilltree.network.TrialCoinS2CPacket;
import org.zifeng.skilltree.shop.TrialShopCatalog;
import org.zifeng.skilltree.trial.TrialManager;

/**
 * 天劫试炼的服务器事件入口（目标 5，2026-12-20；1.20.1 Forge 适配）。
 *
 * <p>1.21.1 的 {@code ServerTickEvent.Post} → 1.20.1 {@code TickEvent.ServerTickEvent} +
 * {@code Phase.END}；{@code LivingIncomingDamageEvent} → {@code LivingHurtEvent}；
 * {@code LivingDamageEvent.Pre} → {@code LivingDamageEvent}。
 */
public final class TrialEvents {
    private TrialEvents() {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        TrialShopCatalog.reload();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            TrialManager.tick(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TrialManager.onPlayerLogin(player);
            PlayerSkillRecord record = PlayerSkillSavedData.get(player.serverLevel())
                    .getPlayer(player.getUUID());
            TrialCoinS2CPacket.send(player, record == null ? 0 : record.getTrialCoins(), 0);
            TrialShopCatalog.sendCatalog(player);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TrialManager.onPlayerLogout(player);
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getAmount() > 0.0F) {
            TrialManager.onIncomingDamage(player, event.getAmount());
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && TrialManager.interceptDeath(player)) {
            event.setCanceled(true);
        } else if (event.getEntity() instanceof ZifengBossEntity boss) {
            if (boss.tryRevive()) {
                event.setCanceled(true);
            } else {
                TrialManager.onBossDefeated(boss);
            }
        }
    }

    /** Boss 的暴击与破甲：与玩家相同的最终伤害层，但数值由 Boss 状态档位决定。 */
    @SubscribeEvent
    public static void onBossOutgoingDamage(LivingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof ZifengBossEntity boss)) {
            return;
        }
        if (event.getSource().is(net.minecraft.world.damagesource.DamageTypes.THORNS)) {
            return;
        }
        var state = boss.getState();
        float damage = event.getAmount();
        if (boss.getRandom().nextDouble() < state.critChance()) {
            damage *= (float) state.critMultiplier();
        }
        damage *= (float) (1.0 + state.armorPenPercent());
        event.setAmount(damage);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        TrialManager.onServerStopping(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        TrialManager.onServerStopped(event.getServer());
    }
}
