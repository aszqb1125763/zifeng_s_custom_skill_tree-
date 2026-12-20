package org.zifeng.skilltree.entity;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.zifeng.skilltree.SkillTreeMod;
import org.zifeng.skilltree.combat.CombatKind;
import org.zifeng.skilltree.combat.CombatTypes;
import org.zifeng.skilltree.init.ModDamageTypes;
import org.zifeng.skilltree.init.ModEntities;
import org.zifeng.skilltree.init.ModItems;
import org.zifeng.skilltree.init.ModParticles;
import org.zifeng.skilltree.network.BossProjectileLaunchS2CPacket;
import org.zifeng.skilltree.network.BossTeleportFxS2CPacket;
import org.zifeng.skilltree.network.ModNetwork;
import org.zifeng.skilltree.trial.BossProjectileStyle;
import org.zifeng.skilltree.trial.BossSkillRules;
import org.zifeng.skilltree.trial.TrialBossState;
import org.zifeng.skilltree.trial.TrialManager;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * 试炼 Boss：子枫投影（目标 6，2026-12-20）。
 *
 * <p>使用原版玩家模型与子枫皮肤，Body 体型由 Attributes.SCALE 驱动（1×–4×）。
 * 四档情绪状态与试炼难度一一对应；始终以试炼参与者为唯一攻击目标，
 * 不会被其他玩家吸引，也不会离开试炼维度。
 *
 * <p>第七轮试炼节奏改造：Boss 不在地面行走，始终低空悬浮（1.15～1.75 格）；
 * 每 50/45/40/35 tick 在空中瞬移一次并交替进入“近身持剑突袭 / 远距飞剑弹幕”相位。
 * 远距相位每 15 tick 用 4 tick 窗口高频发射飞剑弹幕，并轮换锤击/三叉戟；
 * 近身相位飞剑先飞回手中，随后才允许挥剑近战。所有移动/攻击都不依赖地面 AI。
 *
 * <p>技能由 {@link BossSkillRules} 的全量规则表驱动：属性/数值类合并进状态表，
 * 纯玩家技能排除，其他模组法术统一折算为奥术脉冲；战斗被动在命中/受击/周期逻辑中执行。
 * 真·无敌/真·秒杀（{@code ult_master}/{@code aura_void}）永久不提供给 Boss。
 */
public class ZifengBossEntity extends Monster {
    private static final EntityDataAccessor<Integer> DATA_STATE =
            SynchedEntityData.defineId(ZifengBossEntity.class, EntityDataSerializers.INT);

    private UUID trialOwner;
    private int skillCooldown;
    private int teleportCooldown;
    private int meleeAttackCooldown;
    private int weaponSummonTicks;
    /** true=远距飞剑弹幕阶段，false=近身挥剑攻击阶段。 */
    private boolean rangedPhase = true;
    private int cleanseCooldown = 60;
    private int purgeCooldown;
    private boolean reviveUsed;
    private static final int MAX_PENDING_PROJECTILE_STRIKES = 128;
    /** 飞剑弹幕：每 15 tick 一次的 4 tick 窗口（参考植物魔法盖亚 II 的 0.75 秒节奏）。 */
    public static final int SWORD_BARRAGE_PERIOD_TICKS = 15;
    public static final int SWORD_BARRAGE_WINDOW_TICKS = 4;
    private static final int TELEPORT_FX_DURATION_TICKS = 10;
    /** 近身阶段飞剑飞回手中所需 tick；抵达后才真正装备并可挥剑。 */
    private static final int WEAPON_CATCH_TICKS = 8;
    private static final BossProjectileStyle[] HEAVY_PROJECTILE_STYLES = {
            BossProjectileStyle.HAMMER, BossProjectileStyle.TRIDENT
    };
    private int projectileCooldown;
    private int projectileStyleIndex;
    private final List<PendingProjectileStrike> pendingProjectileStrikes = new ArrayList<>();

    private final ServerBossEvent bossEvent = new ServerBossEvent(
            this.getUUID(),
            Component.translatable("entity.zifeng_s_custom_skill_tree.zifeng_boss"),
            BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);

    public ZifengBossEntity(EntityType<? extends ZifengBossEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        this.setPersistenceRequired();
        this.setNoGravity(true);
        // 手持武器只做外观与挥剑动画（攻击力完全由 TrialBossState 决定），绝不在死亡时掉落。
        this.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
        this.bossEvent.setProgress(1.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, TrialBossState.CALM.maxHealth())
                .add(Attributes.ATTACK_DAMAGE, TrialBossState.CALM.attackDamage())
                .add(Attributes.ARMOR, TrialBossState.CALM.armor())
                .add(Attributes.MOVEMENT_SPEED, TrialBossState.CALM.moveSpeed())
                .add(Attributes.ATTACK_SPEED, TrialBossState.CALM.attackSpeed())
                .add(Attributes.FOLLOW_RANGE, 64.0)
                .add(Attributes.ATTACK_KNOCKBACK, 1.2)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.SCALE, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_STATE, 0);
    }

    @Override
    protected void registerGoals() {
        // 移除了旧版 MeleeAttackGoal：Boss 不再地面行走/近战追击，移动完全由空中瞬移控制。
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 32.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    public TrialBossState getState() {
        return TrialBossState.byIndex(this.entityData.get(DATA_STATE));
    }

    /** 服务端设置状态并同步体型、属性、血条与纹理；首次设置为满血。 */
    public void setBossState(TrialBossState state, boolean fillHealth) {
        if (state == null) {
            return;
        }
        this.entityData.set(DATA_STATE, state.ordinal());
        if (this.getAttribute(Attributes.MAX_HEALTH) != null) {
            this.getAttribute(Attributes.MAX_HEALTH).setBaseValue(state.maxHealth());
        }
        if (this.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            this.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(state.attackDamage());
        }
        if (this.getAttribute(Attributes.ARMOR) != null) {
            this.getAttribute(Attributes.ARMOR).setBaseValue(state.armor());
        }
        if (this.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            this.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(state.moveSpeed());
        }
        if (this.getAttribute(Attributes.ATTACK_SPEED) != null) {
            this.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(state.attackSpeed());
        }
        if (this.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null) {
            this.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
        }
        if (this.getAttribute(Attributes.SCALE) != null) {
            this.getAttribute(Attributes.SCALE).setBaseValue(state.scale());
        }
        this.refreshDimensions();
        if (fillHealth) {
            this.setHealth(this.getMaxHealth());
            this.setAbsorptionAmount((float) (this.getMaxHealth() * state.absorptionPercent()));
            this.reviveUsed = false;
        }
        this.skillCooldown = Math.max(20, state.pulseInterval() / 2);
        this.projectileCooldown = Math.max(20, state.heavyVolleyIntervalTicks() / 2);
        this.projectileStyleIndex = 0;
        this.pendingProjectileStrikes.clear();
        this.teleportCooldown = Math.max(10, state.teleportIntervalTicks());
        this.meleeAttackCooldown = 0;
        this.weaponSummonTicks = 0;
        this.clearMeleeWeapon();
        this.rangedPhase = true;
        this.setNoGravity(true);
        this.setDeltaMovement(0.0, 0.0, 0.0);
        this.cleanseCooldown = 60;
        this.purgeCooldown = 0;
        this.bossEvent.setColor(state.barColor());
        this.bossEvent.setName(Component.translatable(
                "entity.zifeng_s_custom_skill_tree.zifeng_boss.bossbar",
                Component.translatable("ui.zifeng_s_custom_skill_tree." + state.nameKey())));
        this.bossEvent.setProgress(this.getHealth() / Math.max(1.0F, this.getMaxHealth()));
    }

    public UUID getTrialOwner() {
        return trialOwner;
    }

    public void setTrialOwner(UUID playerId) {
        this.trialOwner = playerId;
        this.refreshTarget();
    }

    private ServerPlayer resolveOwner() {
        if (trialOwner == null || !(this.level() instanceof ServerLevel serverLevel)) {
            return null;
        }
        return serverLevel.getServer().getPlayerList().getPlayer(trialOwner);
    }

    private void refreshTarget() {
        ServerPlayer owner = this.resolveOwner();
        if (owner == null || owner.isDeadOrDying() || owner.level() != this.level()
                || !TrialManager.isActive(owner.getUUID())) {
            if (this.getTarget() != null) {
                this.setTarget(null);
            }
            return;
        }
        if (this.getTarget() != owner) {
            this.setTarget(owner);
        }
    }

    @Override
    public boolean fireImmune() {
        // fire_protect（Boss 化）：Boss 始终免疫火焰/岩浆类伤害。
        return true;
    }

    @Override
    protected int decreaseAirSupply(int currentAirSupply) {
        // water_breath（Boss 化）：Boss 不会溺水。
        return currentAirSupply;
    }

    @Override
    protected AABB getAttackBoundingBox(double horizontalExpansion) {
        // reach / ult_sweep：Boss 化近战距离，叠加在状态体型/默认距离之上。
        double bonus = this.getState().attackReachBonus();
        return super.getAttackBoundingBox(horizontalExpansion + bonus);
    }

    @Override
    public boolean isPushable() {
        // 空中 Boss 不被玩家挤走，移动完全由瞬移控制。
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            return;
        }
        if (this.tickCount % 5 == 0) {
            this.refreshTarget();
        }
        if (this.tickCount % 10 == 0) {
            this.bossEvent.setProgress(this.getHealth() / Math.max(1.0F, this.getMaxHealth()));
        }
        if (this.skillCooldown > 0) {
            this.skillCooldown--;
        }
        if (this.skillCooldown <= 0 && this.tickCount % 5 == 0) {
            this.tryAreaSkill();
        }
        TrialBossState state = this.getState();
        this.maintainHover(state);
        this.tickWeaponCatch();
        ServerPlayer owner = this.resolveOwner();
        boolean activeOwner = owner != null && !owner.isDeadOrDying()
                && owner.level() == this.level() && TrialManager.isActive(owner.getUUID());
        if (activeOwner) {
            if (!this.isNoAi()) {
                this.tickTeleportAndMelee(owner, state);
            }
            // NoAI 只禁用瞬移/近战；飞剑与重型投射物仍按节奏发射（与 1.21.1 行为一致）。
            this.tickSwordBarrage(owner, state);
            this.tickHeavyProjectileVolley(owner, state);
        }
        this.tickPendingProjectileStrikes();
        // regen / amp_regen：按最大生命比例恢复。
        if (this.tickCount % 20 == 0 && this.getHealth() < this.getMaxHealth()) {
            this.heal((float) (this.getMaxHealth() * state.regenPercentPerSecond()));
        }
        // purify_field：周期清除一个有害效果。
        if (this.cleanseCooldown > 0) {
            this.cleanseCooldown--;
        }
        if (this.cleanseCooldown <= 0) {
            this.cleanseOneHarmfulEffect();
            this.cleanseCooldown = 60;
        }
        if (this.purgeCooldown > 0) {
            this.purgeCooldown--;
        }
    }

    /**
     * 星蚀脉冲（aura_damage）与低血自愈（aura_heal）。
     * 只伤害当前试炼参与者，不扫描/攻击试炼维度的其他实体。
     */
    private void tryAreaSkill() {
        ServerPlayer owner = this.resolveOwner();
        TrialBossState state = this.getState();
        if (owner == null || owner.isDeadOrDying() || owner.level() != this.level()) {
            return;
        }
        double distance = this.distanceTo(owner);
        if (distance <= state.pulseRadius()) {
            this.skillCooldown = state.pulseInterval();
            double arcaneMultiplier = BossSkillRules.arcanePulseMultiplier();
            float pulseDamage = (float) (state.pulseDamage() * arcaneMultiplier);
            boolean hit = owner.hurtOrSimulate(this.damageSources().indirectMagic(this, this), pulseDamage);
            if (hit) {
                this.hurtOwnerWithTrueDamage(owner, (float) (pulseDamage * state.trueDamagePercent()));
            }
            if (this.level() instanceof ServerLevel serverLevel) {
                double radius = state.pulseRadius() * 0.55;
                serverLevel.sendParticles(ModParticles.STAR_SPARK.get(),
                        this.getX(), this.getY() + this.getBbHeight() * 0.5, this.getZ(),
                        18, radius, 0.45, radius, 0.02);
            }
            if (state.healPercent() > 0.0 && this.getHealth() < this.getMaxHealth() * 0.65F) {
                this.heal((float) (this.getMaxHealth() * state.healPercent()));
            }
        }
    }

    /** 悬停目标 Y：地面顶面 = ARENA_FLOOR_Y + 1，脚底再抬高 1.15～1.75 格。 */
    private double hoverY(TrialBossState state) {
        return TrialManager.ARENA_FLOOR_Y + 1.0 + state.hoverHeight();
    }

    /** 低空悬浮；即使 NoAI 调试也保持这个高度，不落地行走。 */
    private void maintainHover(TrialBossState state) {
        this.setNoGravity(true);
        double targetY = this.hoverY(state);
        if (Math.abs(this.getY() - targetY) > 0.02D) {
            this.setPos(this.getX(), targetY, this.getZ());
        }
        Vec3 velocity = this.getDeltaMovement();
        if (velocity.y != 0.0D) {
            this.setDeltaMovement(velocity.x, 0.0D, velocity.z);
        }
    }

    /**
     * 空中瞬移移动与近身攻击。每 50/45/40/35 tick 切换一次“近身挥剑/远距弹幕”阶段，
     * 目标位置始终在竞技场内且保持低空高度；没有地面行走 AI。
     */
    private void tickTeleportAndMelee(ServerPlayer owner, TrialBossState state) {
        if (this.teleportCooldown > 0) {
            this.teleportCooldown--;
        }
        if (this.teleportCooldown <= 0) {
            this.performCombatTeleport(owner, state);
            this.teleportCooldown = state.teleportIntervalTicks();
        }
        this.tickMeleeAttack(owner, state);
    }

    /** 飞剑飞回手中的 8 tick 过程结束后，才把试炼战刃放到主手（此后才允许近战命中）。 */
    private void tickWeaponCatch() {
        if (this.weaponSummonTicks <= 0) {
            return;
        }
        this.weaponSummonTicks--;
        if (this.weaponSummonTicks == 0 && !this.rangedPhase) {
            this.setItemSlot(EquipmentSlot.MAINHAND, bossWeaponStack());
            SkillTreeMod.LOGGER.info("[试炼Boss] 飞剑入手 phase=melee");
        }
    }

    private static ItemStack bossWeaponStack() {
        ItemStack stack = new ItemStack(ModItems.TRIAL_BLADE.get());
        // Boss 的攻击力由 TrialBossState 决定；手持武器只负责外观和挥剑动画，
        // 清除物品自带的攻击属性修饰符，避免在 Boss 基础攻击力上再叠加一次。
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        return stack;
    }

    private void clearMeleeWeapon() {
        if (!this.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) {
            this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
    }

    private void tickMeleeAttack(ServerPlayer owner, TrialBossState state) {
        if (this.meleeAttackCooldown > 0) {
            this.meleeAttackCooldown--;
        }
        if (this.meleeAttackCooldown > 0 || !this.isInMeleeReach(owner, state)) {
            return;
        }
        this.getLookControl().setLookAt(owner, 30.0F, 30.0F);
        this.swing(InteractionHand.MAIN_HAND, true);
        boolean hit = this.doHurtTarget(owner.level(), owner);
        if (hit) {
            SkillTreeMod.LOGGER.info("[试炼Boss] 近身命中 damage={} health={}",
                    this.getAttributeValue(Attributes.ATTACK_DAMAGE), owner.getHealth());
        }
        this.meleeAttackCooldown = state.meleeAttackIntervalTicks();
    }

    private boolean isInMeleeReach(ServerPlayer owner, TrialBossState state) {
        double dx = owner.getX() - this.getX();
        double dz = owner.getZ() - this.getZ();
        double horizontalReach = 2.0D + this.getBbWidth() * 0.5D
                + owner.getBbWidth() * 0.5D + state.attackReachBonus();
        if (dx * dx + dz * dz > horizontalReach * horizontalReach) {
            return false;
        }
        double bossCenterY = this.getY() + this.getBbHeight() * 0.5D;
        double ownerCenterY = owner.getY() + owner.getBbHeight() * 0.5D;
        double verticalReach = this.getBbHeight() * 0.5D + owner.getBbHeight() * 0.5D + 1.0D;
        return Math.abs(bossCenterY - ownerCenterY) <= verticalReach;
    }

    private void performCombatTeleport(ServerPlayer owner, TrialBossState state) {
        Vec3 oldCenter = this.position().add(0.0D, this.getBbHeight() * 0.5D, 0.0D);
        this.rangedPhase = !this.rangedPhase;
        double desiredDistance = this.rangedPhase
                ? 8.0D + this.random.nextDouble() * 4.0D
                : 2.0D + 0.25D * state.ordinal();
        Vec3 destination = this.pickTeleportTarget(owner, desiredDistance, this.rangedPhase, state);
        this.teleportTo(destination.x, destination.y, destination.z);
        this.setDeltaMovement(new Vec3(0.0D, 0.0D, 0.0D));
        this.resetFallDistance();
        this.getLookControl().setLookAt(owner, 30.0F, 30.0F);
        Vec3 newCenter = this.position().add(0.0D, this.getBbHeight() * 0.5D, 0.0D);
        ModNetwork.sendToPlayer(owner, new BossTeleportFxS2CPacket(
                oldCenter, newCenter, TELEPORT_FX_DURATION_TICKS, state.ordinal()));
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ModParticles.STAR_SPARK.get(),
                    oldCenter.x, oldCenter.y, oldCenter.z, 16, 0.55D, 0.55D, 0.55D, 0.02D);
            serverLevel.sendParticles(ModParticles.STAR_SPARK.get(),
                    newCenter.x, newCenter.y, newCenter.z, 20, 0.60D, 0.60D, 0.60D, 0.02D);
        }
        if (!this.rangedPhase) {
            // 近身阶段：飞剑先沿瞬移路径飞回手中，抵达后才允许挥剑攻击。
            this.clearMeleeWeapon();
            this.weaponSummonTicks = WEAPON_CATCH_TICKS;
            this.meleeAttackCooldown = Math.max(this.meleeAttackCooldown, WEAPON_CATCH_TICKS + 1);
            ModNetwork.sendToPlayer(owner, new BossProjectileLaunchS2CPacket(
                    BossProjectileStyle.SWORD.id(),
                    oldCenter.add(0.0D, 0.35D, 0.0D),
                    newCenter.add(0.0D, 0.25D, 0.0D),
                    WEAPON_CATCH_TICKS, 0.45F));
        } else {
            this.weaponSummonTicks = 0;
            this.clearMeleeWeapon();
        }
        this.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.0F,
                1.0F + this.random.nextFloat() * 0.2F);
        SkillTreeMod.LOGGER.info("[试炼Boss] 空中瞬移 phase={} distance={} owner={}",
                this.rangedPhase ? "ranged" : "melee",
                Math.sqrt(owner.distanceToSqr(this)), owner.getScoreboardName());
    }

    /**
     * 从玩家周围的随机角度挑选落点；远距尽量拉远，近距尽量贴近 2.0＋0.25×状态 的期望距离。
     * 落点限制在竞技场内，避免 4× Boss 的碰撞箱侵入屏障边缘。
     */
    private Vec3 pickTeleportTarget(ServerPlayer owner, double desiredDistance,
                                    boolean preferFar, TrialBossState state) {
        double margin = 3.0D;
        double minX = TrialManager.ARENA_MIN + margin;
        double maxX = TrialManager.ARENA_MAX - margin;
        double minZ = TrialManager.ARENA_MIN + margin;
        double maxZ = TrialManager.ARENA_MAX - margin;
        double bestScore = Double.NEGATIVE_INFINITY;
        double bestX = owner.getX();
        double bestZ = owner.getZ();
        for (int i = 0; i < 12; i++) {
            double angle = this.random.nextDouble() * Math.PI * 2.0D;
            double x = Math.max(minX, Math.min(maxX,
                    owner.getX() + Math.cos(angle) * desiredDistance));
            double z = Math.max(minZ, Math.min(maxZ,
                    owner.getZ() + Math.sin(angle) * desiredDistance));
            double actual = Math.sqrt((x - owner.getX()) * (x - owner.getX())
                    + (z - owner.getZ()) * (z - owner.getZ()));
            double score = preferFar ? actual : -Math.abs(actual - desiredDistance);
            if (score > bestScore) {
                bestScore = score;
                bestX = x;
                bestZ = z;
            }
        }
        return new Vec3(bestX, this.hoverY(state), bestZ);
    }

    /**
     * 飞剑弹幕：远距阶段每 15 tick 的 4 tick 窗口内持续发射，每 tick 2/3/4/5 把。
     * 每把飞剑仍只做一次延迟落点判定，不产生服务端实体；玩家可用移动/闪避规避落点。
     */
    private void tickSwordBarrage(ServerPlayer owner, TrialBossState state) {
        if (!this.rangedPhase || this.tickCount < 20) {
            return;
        }
        if (this.tickCount % SWORD_BARRAGE_PERIOD_TICKS >= SWORD_BARRAGE_WINDOW_TICKS) {
            return;
        }
        int perTick = state.swordBarrageProjectilesPerTick();
        if (this.pendingProjectileStrikes.size() + perTick > MAX_PENDING_PROJECTILE_STRIKES) {
            return;
        }
        this.fireSwordBarrage(owner, perTick);
    }

    private void fireSwordBarrage(ServerPlayer owner, int perTick) {
        BossProjectileStyle style = BossProjectileStyle.SWORD;
        Vec3 targetCenter = owner.position().add(0.0D, owner.getBbHeight() * 0.5D, 0.0D);
        Vec3 toOwner = owner.position().subtract(this.position());
        Vec3 horizontal = new Vec3(toOwner.x, 0.0D, toOwner.z);
        Vec3 dir = horizontal.lengthSqr() < 1.0E-4
                ? new Vec3(0.0D, 0.0D, 1.0D) : horizontal.normalize();
        Vec3 side = new Vec3(-dir.z, 0.0D, dir.x);
        Vec3 bossCenter = this.position().add(0.0D, this.getBbHeight() * 0.65D, 0.0D);
        int burstTick = this.tickCount % SWORD_BARRAGE_PERIOD_TICKS;
        double sweep = (burstTick - (SWORD_BARRAGE_WINDOW_TICKS - 1) / 2.0D) * 0.50D;
        for (int i = 0; i < perTick; i++) {
            double offset = (i - (perTick - 1) / 2.0D) * 0.95D + sweep;
            double vertical = ((i % 2) == 0 ? 0.15D : -0.15D) + ((i % 3) - 1) * 0.12D;
            Vec3 target = targetCenter.add(side.scale(offset)).add(0.0D, vertical, 0.0D);
            Vec3 start = bossCenter.add(side.scale(offset * 0.25D))
                    .add(0.0D, (i % 3) * 0.22D, 0.0D);
            this.fireProjectile(owner, style, start, target, style.flightTicks() + (i % 3));
        }
    }

    /** 重型锤击/三叉戟只在远距阶段轮换，作为飞剑弹幕中的重击。 */
    private void tickHeavyProjectileVolley(ServerPlayer owner, TrialBossState state) {
        if (this.projectileCooldown > 0) {
            this.projectileCooldown--;
        }
        if (!this.rangedPhase || this.projectileCooldown > 0) {
            return;
        }
        if (this.tryLaunchHeavyProjectile(owner)) {
            this.projectileCooldown = state.heavyVolleyIntervalTicks();
        } else {
            this.projectileCooldown = 10;
        }
    }

    /**
     * 启动一轮重型技能。只针对当前试炼参与者，不使用玩家光环伤害倍率。
     * 只有服务端发送一次发射包和登记一次延迟命中，客户端不参与伤害结算。
     */
    private boolean tryLaunchHeavyProjectile(ServerPlayer owner) {
        if (owner == null || owner.isDeadOrDying() || owner.level() != this.level()
                || !TrialManager.isActive(owner.getUUID())) {
            return false;
        }
        if (this.pendingProjectileStrikes.size() + 3 > MAX_PENDING_PROJECTILE_STRIKES) {
            return false;
        }
        BossProjectileStyle style = HEAVY_PROJECTILE_STYLES[
                this.projectileStyleIndex % HEAVY_PROJECTILE_STYLES.length];
        Vec3 targetCenter = owner.position().add(0.0D, owner.getBbHeight() * 0.5D, 0.0D);
        Vec3 toOwner = owner.position().subtract(this.position());
        Vec3 horizontal = new Vec3(toOwner.x, 0.0D, toOwner.z);
        Vec3 dir = horizontal.lengthSqr() < 1.0E-4
                ? new Vec3(0.0D, 0.0D, 1.0D) : horizontal.normalize();
        Vec3 side = new Vec3(-dir.z, 0.0D, dir.x);
        Vec3 bossCenter = this.position().add(0.0D, this.getBbHeight() * 0.65D, 0.0D);
        int count;
        switch (style) {
            case TRIDENT -> {
                count = 3;
                for (int i = 0; i < 3; i++) {
                    double offset = (i - 1) * 1.05D;
                    Vec3 target = targetCenter.add(side.scale(offset))
                            .add(0.0D, (i - 1) * 0.15D, 0.0D);
                    Vec3 start = bossCenter.add(side.scale(offset * 0.35D))
                            .add(0.0D, i == 1 ? 0.25D : 0.05D, 0.0D);
                    this.fireProjectile(owner, style, start, target, style.flightTicks() + i);
                }
            }
            case HAMMER -> {
                count = 1;
                Vec3 start = this.position().add(0.0D, this.getBbHeight() + 1.2D, 0.0D);
                this.fireProjectile(owner, style, start, targetCenter, style.flightTicks());
            }
            default -> count = 0;
        }
        if (count > 0) {
            this.projectileStyleIndex = (this.projectileStyleIndex + 1)
                    % HEAVY_PROJECTILE_STYLES.length;
            SkillTreeMod.LOGGER.info("[试炼Boss] 重型投射物 style={} projectiles={} owner={}",
                    style, count, owner.getScoreboardName());
            return true;
        }
        return false;
    }

    private void fireProjectile(ServerPlayer owner, BossProjectileStyle style,
                                Vec3 start, Vec3 target, int durationTicks) {
        Vec3 safeTarget = clampArenaTarget(target);
        ModNetwork.sendToPlayer(owner, new BossProjectileLaunchS2CPacket(
                style.id(), start, safeTarget, durationTicks, style.radius()));
        float damage = (float) (style.baseDamage() * this.getState().projectileDamageMultiplier());
        this.pendingProjectileStrikes.add(new PendingProjectileStrike(
                this.tickCount + durationTicks, safeTarget, style.radius(),
                damage, style));
    }

    private static Vec3 clampArenaTarget(Vec3 target) {
        double x = Math.max(TrialManager.ARENA_MIN + 0.6, Math.min(TrialManager.ARENA_MAX - 0.6, target.x));
        double z = Math.max(TrialManager.ARENA_MIN + 0.6, Math.min(TrialManager.ARENA_MAX - 0.6, target.z));
        return new Vec3(x, target.y, z);
    }

    /**
     * 延迟结算投射物命中。只伤害当前试炼参与者；丢失参与者时清空所有待结算项。
     * 不调用玩家杀戮光环的伤害模块，也不提供秒杀或无敌。飞剑/三叉戟用魔法伤害；
     * 锤击使用 Boss 破甲真伤并额外附加目标最大生命 8% 的百分比伤害。
     */
    private void tickPendingProjectileStrikes() {
        if (this.pendingProjectileStrikes.isEmpty()) {
            return;
        }
        ServerPlayer owner = this.resolveOwner();
        boolean validOwner = owner != null && !owner.isDeadOrDying()
                && owner.level() == this.level() && TrialManager.isActive(owner.getUUID());
        if (!validOwner) {
            this.pendingProjectileStrikes.clear();
            return;
        }
        Vec3 center = owner.position().add(0.0, owner.getBbHeight() * 0.5, 0.0);
        Iterator<PendingProjectileStrike> it = this.pendingProjectileStrikes.iterator();
        while (it.hasNext()) {
            PendingProjectileStrike strike = it.next();
            if (strike.dueTick() > this.tickCount) {
                continue;
            }
            it.remove();
            if (center.distanceToSqr(strike.target()) <= (double) strike.radius() * strike.radius()) {
                float damage = strike.damage();
                DamageSource source = this.damageSources().indirectMagic(this, this);
                if (strike.style().piercing()) {
                    damage += (float) (owner.getMaxHealth() * strike.style().maxHealthPercent());
                    DamageSource piercing = this.trialBossPierceSource(owner.level());
                    if (piercing != null) {
                        source = piercing;
                    }
                }
                boolean hit = owner.hurtOrSimulate(source, damage);
                if (hit) {
                    SkillTreeMod.LOGGER.info("[试炼Boss] 投射物命中 style={} damage={} health={}",
                            strike.style(), damage, owner.getHealth());
                }
            }
        }
    }

    /** 试炼 Boss 破甲真伤来源：无视护甲、抗性与常规减伤，但仍受试炼的最终禁则约束。 */
    private DamageSource trialBossPierceSource(ServerLevel serverLevel) {
        var holder = serverLevel.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE)
                .get(ModDamageTypes.trialBossPierceKey()).orElse(null);
        return holder == null ? null : new DamageSource(holder, this);
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit && target == this.resolveOwner()) {
            // lifesteal / amp_lifesteal：Boss 化后按最大生命值比例回复。
            this.heal(this.getMaxHealth() * (float) this.getState().lifestealPercent());
            // path_true：每次有效近战附带少量真伤（chaos_damage 标签），不提供秒杀。
            this.hurtOwnerWithTrueDamage((ServerPlayer) target,
                    (float) (this.getAttributeValue(Attributes.ATTACK_DAMAGE)
                            * this.getState().trueDamagePercent()));
        }
        return hit;
    }

    @Override
    public boolean hurtServer(ServerLevel serverLevel, DamageSource source, float amount) {
        if (source == null || amount <= 0.0F) {
            return super.hurtServer(serverLevel, source, amount);
        }
        TrialBossState state = this.getState();
        CombatKind kind = CombatTypes.classify(source);
        float incoming = amount;
        float reduced = incoming * (float) (1.0 - this.reductionFor(kind, state));
        boolean result = super.hurtServer(serverLevel, source, Math.max(0.0F, reduced));
        if (!this.level().isClientSide() && result) {
            ServerPlayer owner = this.resolveOwner();
            LivingEntity directAttacker = source.getDirectEntity() instanceof LivingEntity living ? living : null;
            boolean ownerAttack = directAttacker != null && directAttacker == owner;
            boolean thornsDamage = source.is(DamageTypes.THORNS);
            if (kind == CombatKind.MAGIC && !thornsDamage) {
                if (this.purgeCooldown <= 0 && this.cleanseOneHarmfulEffect()) {
                    this.purgeCooldown = 100;
                }
                this.heal(incoming * (float) state.magicSiphonPercent());
                if (ownerAttack && this.random.nextDouble() < state.reflectChance()) {
                    float reflect = Math.min(incoming * 0.30F,
                            Math.max(0.0F, directAttacker.getHealth() - 1.0F));
                    if (reflect > 0.0F) {
                        directAttacker.hurt(this.damageSources().thorns(this), reflect);
                    }
                }
            }
            if (ownerAttack && !thornsDamage) {
                float thorns = incoming * (float) state.thornsPercent();
                if (thorns > 0.0F) {
                    directAttacker.hurt(this.damageSources().thorns(this), thorns);
                }
            }
            SkillTreeMod.LOGGER.debug("[Boss受伤] state={} source={} amount={} health={}",
                    this.getState(), source.getMsgId(), amount, this.getHealth());
        }
        return result;
    }

    private double reductionFor(CombatKind kind, TrialBossState state) {
        return switch (kind) {
            case PHYSICAL -> state.physicalReduction();
            case MAGIC -> state.magicReduction();
            case TRUE -> state.trueReduction();
            case OTHER -> state.otherReduction();
        };
    }

    private boolean cleanseOneHarmfulEffect() {
        List<MobEffectInstance> effects = new ArrayList<>(this.getActiveEffects());
        for (MobEffectInstance effect : effects) {
            if (!effect.getEffect().value().isBeneficial()) {
                this.removeEffect(effect.getEffect());
                return true;
            }
        }
        return false;
    }

    private void hurtOwnerWithTrueDamage(ServerPlayer owner, float amount) {
        if (amount <= 0.0F || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        var holder = serverLevel.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE)
                .get(ModDamageTypes.chaosDamageKey()).orElse(null);
        if (holder != null) {
            owner.hurt(new DamageSource(holder, this), amount);
        }
    }

    /**
     * ult_revive：Boss 化的“浴火重生”。只能触发一次；由 TrialEvents 在死亡事件中调用并取消死亡。
     */
    public boolean tryRevive() {
        if (this.level().isClientSide() || this.reviveUsed) {
            return false;
        }
        this.reviveUsed = true;
        this.setHealth(this.getMaxHealth() * 0.5F);
        this.clearFire();
        while (this.cleanseOneHarmfulEffect()) {
            // 复生时清除负面效果。
        }
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ModParticles.STAR_SPARK.get(),
                    this.getX(), this.getY() + this.getBbHeight() * 0.5, this.getZ(),
                    36, 1.2, 1.2, 1.2, 0.03);
        }
        this.playSound(SoundEvents.TOTEM_USE, 1.0F, 1.0F);
        SkillTreeMod.LOGGER.info("[试炼Boss] 复生触发 state={} health={}/{}",
                this.getState(), this.getHealth(), this.getMaxHealth());
        return true;
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        this.bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        this.bossEvent.removePlayer(player);
        super.stopSeenByPlayer(player);
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource damageSource) {
        return SoundEvents.PLAYER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PLAYER_DEATH;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("BossState", this.getState().ordinal());
        output.putBoolean("BossReviveUsed", this.reviveUsed);
        if (this.trialOwner != null) {
            output.putIntArray("TrialOwner", UUIDUtil.uuidToIntArray(this.trialOwner));
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        if (input.getInt("BossState").isPresent()) {
            this.setBossState(TrialBossState.byIndex(input.getIntOr("BossState", 0)), false);
        }
        int[] ownerArr = input.getIntArray("TrialOwner").orElse(null);
        if (ownerArr != null && ownerArr.length == 4) {
            this.trialOwner = UUIDUtil.uuidFromIntArray(ownerArr);
        }
        this.reviveUsed = input.getBooleanOr("BossReviveUsed", false);
        // 读档后同样定位到悬停高度并清掉可能残留的手持武器。
        this.setNoGravity(true);
        this.snapTo(this.getX(), this.hoverY(this.getState()), this.getZ());
        this.weaponSummonTicks = 0;
        this.clearMeleeWeapon();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!this.level().isClientSide()) {
            this.bossEvent.removeAllPlayers();
            this.pendingProjectileStrikes.clear();
        }
        super.remove(reason);
    }

    private record PendingProjectileStrike(int dueTick, Vec3 target, float radius,
                                           float damage, BossProjectileStyle style) {
    }

    public static ZifengBossEntity createForTrial(ServerLevel level, TrialBossState state, ServerPlayer owner) {
        ZifengBossEntity boss = ModEntities.ZIFENG_BOSS.get().create(level,
                net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
        if (boss == null) {
            return null;
        }
        boss.setBossState(state, true);
        boss.setTrialOwner(owner.getUUID());
        boss.snapTo(0.5, TrialManager.ARENA_FLOOR_Y + 1.0 + state.hoverHeight(), -8.5, 0.0F, 0.0F);
        boss.setPersistenceRequired();
        return boss;
    }
}
