package org.zifeng.skilltree.trial;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.zifeng.skilltree.SkillTreeMod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 试炼进入点的持久化恢复记录（目标 5）。
 * 进入试炼时写入；正常离开时删除；掉线/崩溃/重启后登录时据此把玩家送回原地。
 * 存档在主世界数据存储中，通过维度 key + 坐标定位原位置。
 */
public class TrialSavedData extends SavedData {
    public static final String DATA_NAME = SkillTreeMod.MOD_ID + "_trial_restore";

    public record RestorePoint(ResourceKey<Level> dimension, double x, double y, double z,
                               float yaw, float pitch, TrialDifficulty difficulty) {
    }

    private final Map<UUID, RestorePoint> restorePoints = new HashMap<>();

    public static TrialSavedData get(ServerLevel level) {
        if (level == null || level.getServer() == null) {
            return new TrialSavedData();
        }
        ServerLevel overworld = level.getServer().overworld();
        if (overworld == null) {
            return new TrialSavedData();
        }
        return overworld.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(TrialSavedData::new, TrialSavedData::load), DATA_NAME);
    }

    public void put(UUID player, RestorePoint point) {
        if (player != null && point != null) {
            restorePoints.put(player, point);
            setDirty();
        }
    }

    public RestorePoint get(UUID player) {
        return player == null ? null : restorePoints.get(player);
    }

    public RestorePoint remove(UUID player) {
        if (player == null) {
            return null;
        }
        RestorePoint removed = restorePoints.remove(player);
        if (removed != null) {
            setDirty();
        }
        return removed;
    }

    public static TrialSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        TrialSavedData data = new TrialSavedData();
        ListTag list = tag.getList("RestorePoints", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            if (!entry.hasUUID("Player")) {
                continue;
            }
            ResourceLocation dimId = ResourceLocation.tryParse(entry.getString("Dimension"));
            if (dimId == null) {
                continue;
            }
            UUID player = entry.getUUID("Player");
            ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, dimId);
            TrialDifficulty difficulty = TrialDifficulty.byIndex(entry.getInt("Difficulty"));
            data.restorePoints.put(player, new RestorePoint(dimension,
                    entry.getDouble("X"), entry.getDouble("Y"), entry.getDouble("Z"),
                    entry.getFloat("Yaw"), entry.getFloat("Pitch"), difficulty));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, RestorePoint> e : restorePoints.entrySet()) {
            RestorePoint p = e.getValue();
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Player", e.getKey());
            entry.putString("Dimension", p.dimension().location().toString());
            entry.putDouble("X", p.x());
            entry.putDouble("Y", p.y());
            entry.putDouble("Z", p.z());
            entry.putFloat("Yaw", p.yaw());
            entry.putFloat("Pitch", p.pitch());
            entry.putInt("Difficulty", p.difficulty().ordinal());
            list.add(entry);
        }
        tag.put("RestorePoints", list);
        return tag;
    }
}
