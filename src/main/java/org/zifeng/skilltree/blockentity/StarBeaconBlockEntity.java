package org.zifeng.skilltree.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;
import org.zifeng.skilltree.Config;
import org.zifeng.skilltree.beacon.StarBeaconAbility;
import org.zifeng.skilltree.beacon.StarBeaconStats;
import org.zifeng.skilltree.block.StarBeaconBlock;
import org.zifeng.skilltree.data.PlayerSkillRecord;
import org.zifeng.skilltree.data.PlayerSkillSavedData;
import org.zifeng.skilltree.event.AuraEvents;
import org.zifeng.skilltree.event.ArcaneEvents;
import org.zifeng.skilltree.init.ModBlockEntities;
import org.zifeng.skilltree.init.ModParticles;
import org.zifeng.skilltree.menu.StarBeaconMenu;
import org.zifeng.skilltree.skill.Skills;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 星能信标（目标 4，2026-12-20）：
 * <ul>
 *   <li>放置时绑定主人；主人/授权者可打开管理界面。</li>
 *   <li>FE 供能；只有同时满足“开启 + 选中主人已学可用能力 + FE 足够”时才运行。</li>
 *   <li>只投射治疗、净化、汲灵这三个周期/被动白名单能力，复用玩家技能结算逻辑。</li>
 *   <li>不强制加载区块；效果只在区块已加载时由方块实体 tick 执行。</li>
 * </ul>
 */
public class StarBeaconBlockEntity extends BlockEntity implements MenuProvider {

    private static final int DATA_SIZE = 17;
    private static final int HEAL_INTERVAL = 200;
    private static final int XP_INTERVAL = 20;

    private UUID ownerUUID;
    private final Set<UUID> authorized = new LinkedHashSet<>();
    private String abilityId = StarBeaconAbility.HEAL.id();
    private int radiusTier = 0;
    private boolean enabled = true;
    private int energy = 0;
    private boolean energyDirty = false;
    private long playerCacheUntil = -1;
    private double playerCacheRadius = -1;
    private List<ServerPlayer> cachedPlayers = List.of();

    private final IEnergyStorage energyStorage = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int maxReceive, boolean simulate) {
            if (maxReceive <= 0) {
                return 0;
            }
            int capacity = Config.BEACON_ENERGY_CAPACITY.get();
            int allowed = Math.min(Math.min(maxReceive, Config.BEACON_MAX_RECEIVE.get()),
                    Math.max(0, capacity - energy));
            if (allowed <= 0) {
                return 0;
            }
            if (!simulate) {
                energy += allowed;
                energyDirty = true;
                setChanged();
            }
            return allowed;
        }

        @Override
        public int extractEnergy(int maxExtract, boolean simulate) {
            return 0; // 外部只能输入；内部消耗走 consumeInternal
        }

        @Override
        public int getEnergyStored() {
            return energy;
        }

        @Override
        public int getMaxEnergyStored() {
            return Config.BEACON_ENERGY_CAPACITY.get();
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    };

    public StarBeaconBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.STAR_BEACON.get(), pos, state);
    }

    /** 用于 PlayerSkillSavedData 的主人计数/持久化绑定键（与转换机键分隔）。 */
    public static String machineKey(ServerLevel level, BlockPos pos) {
        return "beacon|" + level.dimension().location() + "|"
                + pos.getX() + "|" + pos.getY() + "|" + pos.getZ();
    }

    public IEnergyStorage getEnergyStorage() {
        return energyStorage;
    }

    /** 1.20.1 Forge capability：暴露 FE 能量存储（IEnergyStorage） */
    @Override
    public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(
            net.minecraftforge.common.capabilities.Capability<T> cap, net.minecraft.core.Direction side) {
        if (cap == net.minecraftforge.common.capabilities.ForgeCapabilities.ENERGY) {
            return net.minecraftforge.common.util.LazyOptional.of(() -> energyStorage).cast();
        }
        return super.getCapability(cap, side);
    }

    public UUID getOwnerUUID() {
        return ownerUUID;
    }

    public void setOwnerUUID(UUID ownerUUID) {
        this.ownerUUID = ownerUUID;
        setChanged();
    }

    public boolean isOwner(UUID playerId) {
        return playerId != null && playerId.equals(ownerUUID);
    }

    public boolean isAuthorized(UUID playerId) {
        return playerId != null && (playerId.equals(ownerUUID) || authorized.contains(playerId));
    }

    public boolean canManage(Player player) {
        return player != null && isAuthorized(player.getUUID());
    }

    public void authorize(UUID playerId) {
        if (playerId != null && authorized.add(playerId)) {
            setChanged();
        }
    }

    public void revoke(UUID playerId) {
        if (playerId != null && authorized.remove(playerId)) {
            setChanged();
        }
    }

    public void clearAuthorized() {
        if (!authorized.isEmpty()) {
            authorized.clear();
            setChanged();
        }
    }

    public Set<UUID> getAuthorized() {
        return Set.copyOf(authorized);
    }

    public StarBeaconAbility getAbility() {
        return StarBeaconAbility.fromId(abilityId);
    }

    public String getAbilityId() {
        return abilityId;
    }

    public void setAbility(StarBeaconAbility ability) {
        if (ability == null) {
            return;
        }
        if (!ability.id().equals(abilityId)) {
            abilityId = ability.id();
            setChanged();
            updateLitNow();
        }
    }

    public int getRadiusTier() {
        return radiusTier;
    }

    public void setRadiusTier(int tier) {
        int next = Math.max(0, Math.min(2, tier));
        if (next != radiusTier) {
            radiusTier = next;
            setChanged();
            updateLitNow();
        }
    }

    public double getRadius() {
        return switch (radiusTier) {
            case 1 -> Config.BEACON_RADIUS_TIER_2.get();
            case 2 -> Config.BEACON_RADIUS_TIER_3.get();
            default -> Config.BEACON_RADIUS_TIER_1.get();
        };
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        if (this.enabled != enabled) {
            this.enabled = enabled;
            setChanged();
            updateLitNow();
        }
    }

    public int getEnergy() {
        return energy;
    }

    public int getCapacity() {
        return Config.BEACON_ENERGY_CAPACITY.get();
    }

    public int getEnergyCostPerTick() {
        return Math.max(0, Config.BEACON_ENERGY_PER_TICK.get()) * (radiusTier + 1);
    }

    @Nullable
    private PlayerSkillRecord getOwnerRecord(ServerLevel level) {
        if (ownerUUID == null) {
            return null;
        }
        return PlayerSkillSavedData.get(level).getPlayer(ownerUUID);
    }

    public int ownerSkillLevel(StarBeaconAbility ability) {
        if (!(level instanceof ServerLevel serverLevel) || ability == null) {
            return 0;
        }
        return ability.ownerLevel(getOwnerRecord(serverLevel));
    }

    /**
     * 状态码：0=无主人/未配置，1=已关闭，2=主人未学/关闭了技能，3=能量不足，4=运行中。
     */
    public int getStatus() {
        if (ownerUUID == null || getAbility() == null) {
            return 0;
        }
        if (!enabled) {
            return 1;
        }
        StarBeaconAbility ability = getAbility();
        if (ownerSkillLevel(ability) <= 0) {
            return 2;
        }
        if (energy < getEnergyCostPerTick()) {
            return 3;
        }
        return 4;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, StarBeaconBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        long gameTime = serverLevel.getGameTime();
        boolean working = false;
        StarBeaconAbility ability = be.getAbility();
        PlayerSkillRecord owner = be.getOwnerRecord(serverLevel);
        int skillLevel = ability != null ? ability.ownerLevel(owner) : 0;
        if (be.enabled && ability != null && skillLevel > 0) {
            int cost = be.getEnergyCostPerTick();
            if (be.energy >= cost) {
                if (cost > 0) {
                    be.energy -= cost;
                    be.energyDirty = true;
                }
                working = true;
                int interval = switch (ability) {
                    case HEAL -> HEAL_INTERVAL;
                    case PURIFY -> ArcaneEvents.purifyInterval(owner);
                    case XP -> XP_INTERVAL;
                };
                if (interval > 0 && (gameTime + pos.hashCode()) % interval == 0) {
                    be.applyProjection(serverLevel, ability, owner, skillLevel, gameTime);
                }
            }
        }
        if (be.energyDirty && gameTime % 20 == 0) {
            be.energyDirty = false;
            be.setChanged();
        }
        if (gameTime % 20 == 0 && state.hasProperty(StarBeaconBlock.LIT)
                && state.getValue(StarBeaconBlock.LIT) != working) {
            serverLevel.setBlock(pos, state.setValue(StarBeaconBlock.LIT, working), 3);
        }
        if (working) {
            emitConstellationSparkles(serverLevel, pos, gameTime);
        }
        StarBeaconStats.logIfDue(gameTime);
    }

    /**
     * 光柱周围的星尘/星座特效（目标 4 视觉升级）：只对工作、区块已加载、
     * 48 格内存在玩家的信标发射，每 20 tick 最多 1 粒，避免 50/100 信标时刷屏。
     */
    private static void emitConstellationSparkles(ServerLevel level, BlockPos pos, long gameTime) {
        if (Math.floorMod(gameTime + pos.hashCode(), 20L) != 0) {
            return;
        }
        double centerX = pos.getX() + 0.5;
        double centerZ = pos.getZ() + 0.5;
        if (level.getNearestPlayer(centerX, pos.getY() + 8.0, centerZ, 48.0, false) == null) {
            return;
        }
        net.minecraft.util.RandomSource random = level.random;
        double angle = random.nextDouble() * Math.PI * 2.0;
        double radius = 0.35 + random.nextDouble() * 0.95;
        double height = 4.0 + random.nextDouble() * 22.0;
        level.sendParticles(ModParticles.STAR_SPARK.get(),
                centerX + Math.cos(angle) * radius, pos.getY() + height,
                centerZ + Math.sin(angle) * radius,
                1, 0.02, 0.02, 0.02, 0.0);
    }

    private void applyProjection(ServerLevel level, StarBeaconAbility ability,
                                 PlayerSkillRecord owner, int skillLevel, long gameTime) {
        double radius = getRadius();
        AABB box = new AABB(worldPosition).inflate(radius, radius, radius);
        switch (ability) {
            case HEAL -> {
                if (!StarBeaconStats.tryAcquireScan(gameTime)) {
                    return;
                }
                int mode = owner.getAuraTargetMode(Skills.AURA_HEAL);
                List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, box,
                        target -> {
                            if (!target.isAlive() || target.getHealth() >= target.getMaxHealth()) {
                                return false;
                            }
                            boolean hostile = target instanceof Enemy;
                            return switch (mode) {
                                case 2 -> true;
                                default -> !hostile;
                            };
                        });
                if (!targets.isEmpty()) {
                    AuraEvents.applyHealEffect(targets, skillLevel);
                }
            }
            case PURIFY -> {
                List<ServerPlayer> targets = nearbyPlayers(level, radius, gameTime);
                for (ServerPlayer target : targets) {
                    ArcaneEvents.clearOneHarmful(target);
                }
            }
            case XP -> {
                List<ServerPlayer> targets = nearbyPlayers(level, radius, gameTime);
                for (ServerPlayer target : targets) {
                    AuraEvents.applyXpEffect(target, skillLevel);
                }
            }
        }
    }

    /**
     * 目标玩家列表缓存（20 tick 有效）：XP/净化高频触发时不重复扫描；
     * 范围变化立即清空；预算耗尽时复用旧缓存（或范围变化后的空列表），不阻塞服务端。
     */
    private List<ServerPlayer> nearbyPlayers(ServerLevel level, double radius, long gameTime) {
        if (Double.compare(playerCacheRadius, radius) != 0) {
            cachedPlayers = List.of();
            playerCacheRadius = radius;
            playerCacheUntil = -1;
        }
        if (gameTime >= playerCacheUntil) {
            if (StarBeaconStats.tryAcquireScan(gameTime)) {
                AABB box = new AABB(worldPosition).inflate(radius, radius, radius);
                cachedPlayers = level.getEntitiesOfClass(ServerPlayer.class, box, ServerPlayer::isAlive);
                playerCacheUntil = gameTime + 20;
            }
        }
        return cachedPlayers;
    }

    private void updateLitNow() {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        BlockState state = getBlockState();
        if (!state.hasProperty(StarBeaconBlock.LIT)) {
            return;
        }
        boolean lit = getStatus() == 4;
        if (state.getValue(StarBeaconBlock.LIT) != lit) {
            serverLevel.setBlock(worldPosition, state.setValue(StarBeaconBlock.LIT, lit), 3);
        }
    }

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            StarBeaconAbility ability = getAbility();
            return switch (index) {
                case 0 -> ability == null ? -1 : ability.ordinal();
                case 1 -> radiusTier;
                case 2 -> enabled ? 1 : 0;
                case 3 -> energy;
                case 4 -> getCapacity();
                case 5 -> getStatus();
                case 6 -> ownerSkillLevel(StarBeaconAbility.HEAL);
                case 7 -> ownerSkillLevel(StarBeaconAbility.PURIFY);
                case 8 -> ownerSkillLevel(StarBeaconAbility.XP);
                case 9 -> worldPosition.getX();
                case 10 -> worldPosition.getY();
                case 11 -> worldPosition.getZ();
                // 1.20.1 ContainerData 经原版网络同步时每格按 16 位 short 传输；
                // 能量/上限/坐标必须补发高 16 位，客户端在 Menu 中还原完整 int。
                case 12 -> energy >>> 16;
                case 13 -> getCapacity() >>> 16;
                case 14 -> worldPosition.getX() >> 16;
                case 15 -> worldPosition.getY() >> 16;
                case 16 -> worldPosition.getZ() >> 16;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return DATA_SIZE;
        }
    };

    public ContainerData getContainerData() {
        return data;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.zifeng_s_custom_skill_tree.star_beacon");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new StarBeaconMenu(containerId, inventory, this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (ownerUUID != null) {
            tag.putUUID("Owner", ownerUUID);
        }
        ListTag auth = new ListTag();
        for (UUID id : authorized) {
            auth.add(StringTag.valueOf(id.toString()));
        }
        tag.put("Authorized", auth);
        tag.putString("Ability", abilityId);
        tag.putInt("RadiusTier", radiusTier);
        tag.putBoolean("Enabled", enabled);
        tag.putInt("Energy", energy);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        ownerUUID = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        authorized.clear();
        ListTag auth = tag.getList("Authorized", Tag.TAG_STRING);
        for (int i = 0; i < auth.size(); i++) {
            try {
                authorized.add(UUID.fromString(auth.getString(i)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        abilityId = StarBeaconAbility.fromId(tag.getString("Ability")) != null
                ? tag.getString("Ability") : StarBeaconAbility.HEAL.id();
        radiusTier = Math.max(0, Math.min(2, tag.getInt("RadiusTier")));
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        energy = Math.max(0, Math.min(Config.BEACON_ENERGY_CAPACITY.get(), tag.getInt("Energy")));
    }

    /** 1.20.1 Forge：光柱渲染包围盒（信标光柱高 256 格）。 */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).expandTowards(1.0, 257.0, 1.0);
    }

    /** 区块卸载时不改 machineOwnerMap；方块被移除时由方块 onRemove 解除绑定。 */
    @Override
    public void setRemoved() {
        super.setRemoved();
    }
}
