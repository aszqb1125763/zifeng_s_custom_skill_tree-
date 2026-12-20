package org.zifeng.skilltree.event;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.zifeng.skilltree.combat.CombatKind;
import org.zifeng.skilltree.combat.CombatPaths;
import org.zifeng.skilltree.combat.CombatTypes;
import org.zifeng.skilltree.combat.FinalCombat;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.data.PlayerSkillSavedData;

/**
 * 八条终局支线的伤害结算接入（目标 2，2026-12-20；1.20.1 Forge 适配）。
 *
 * <p>1.21.1 的 {@code LivingDamageEvent.Pre} → 1.20.1 {@code LivingDamageEvent}（护甲结算后）；
 * {@code LivingIncomingDamageEvent} → 1.20.1 {@code LivingHurtEvent}（护甲结算前）。攻击支线按类型
 * 乘算玩家造成的伤害（物理/法术/真伤）；暴击支线在 {@code SkillEffects.getCritMultiplier} 中结算。
 * 防护支线对 ServerPlayer 受到的对应类型伤害乘减伤倍率；最终真无敌在 LOWEST 优先级兜底清零，
 * 未解锁真·秒杀前用 PREFINAL_DAMAGE_CAP 封顶单次输出。
 */
public final class CombatPathEvents {
    private CombatPathEvents() {
    }

    @SubscribeEvent
    public static void onOutgoingDamage(LivingDamageEvent event) {
        Entity causing = event.getSource().getEntity();
        if (!(causing instanceof ServerPlayer player)) {
            return;
        }
        PlayerSkillRecord record = getRecord(player);
        CombatKind kind = CombatTypes.classify(event.getSource());
        double multiplier = CombatPaths.attackDamageMultiplier(record, kind);
        if (multiplier != 1.0) {
            event.setAmount((float) (event.getAmount() * multiplier));
        }
    }

    /**
     * 未解锁真·秒杀前限制玩家单次最终伤害；放在 LOWEST 优先级的结尾，
     * 尽量等暴击、破甲、支线加成和其他模组的常规伤害修改完成后再封顶。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onOutgoingDamageFinalCap(LivingDamageEvent event) {
        Entity causing = event.getSource().getEntity();
        if (!(causing instanceof ServerPlayer player)) {
            return;
        }
        PlayerSkillRecord record = getRecord(player);
        if (FinalCombat.isFinalAttack(record)) {
            return;
        }
        float cap = org.zifeng.skilltree.Config.PREFINAL_DAMAGE_CAP.get().floatValue();
        if (event.getAmount() > cap) {
            event.setAmount(cap);
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PlayerSkillRecord record = getRecord(player);
        // 真·无敌：最终技能 100 + 四护支线 100 时，所有进入该事件的伤害归零。
        if (FinalCombat.isFinalDefense(record)) {
            event.setAmount(0.0F);
            return;
        }
        CombatKind kind = CombatTypes.classify(event.getSource());
        double multiplier = CombatPaths.guardDamageMultiplier(record, kind);
        if (multiplier != 1.0) {
            event.setAmount((float) (event.getAmount() * multiplier));
        }
    }

    /** 最终无敌在减伤链最后必须仍为 0（防止后续监听器重新抬高数值）。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamageFinalImmunity(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (FinalCombat.isFinalDefense(getRecord(player))) {
            event.setAmount(0.0F);
        }
    }

    private static PlayerSkillRecord getRecord(ServerPlayer player) {
        if (player == null || player.serverLevel() == null) {
            return new PlayerSkillRecord(player != null ? player.getUUID() : java.util.UUID.randomUUID());
        }
        return PlayerSkillSavedData.get(player.serverLevel()).getOrCreatePlayer(player.getUUID());
    }
}
