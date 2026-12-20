package org.zifeng.skilltree.trial;

import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.zifeng.skilltree.SkillTreeMod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 试炼进入点的持久化恢复记录（目标 5）。
 * 进入试炼时写入；正常离开时删除；掉线/崩溃/重启后登录时据此把玩家送回原地。
 * 存档在主世界数据存储中，通过维度 key + 坐标定位原位置。
 * <p>26.1.2：SavedData 改用 {@link SavedDataType} + {@link Codec}（与 PlayerSkillSavedData 相同写法）。
 */
public class TrialSavedData extends SavedData {
    public static final Identifier DATA_ID =
            Identifier.fromNamespaceAndPath(SkillTreeMod.MOD_ID, "trial_restore");

    public record RestorePoint(ResourceKey<Level> dimension, double x, double y, double z,
                               float yaw, float pitch, TrialDifficulty difficulty) {
    }

    private final Map<UUID, RestorePoint> restorePoints = new HashMap<>();

    /**
     * 26.1.2 存档编解码：用 {@link CompoundTag#CODEC} 把既有的裸 NBT 读写逻辑包成 Codec。
     * 静态域顺序敏感：必须声明在 {@link #TYPE} 之前。
     */
    private static final Codec<TrialSavedData> CODEC =
            CompoundTag.CODEC.xmap(TrialSavedData::load, TrialSavedData::save);

    public static final SavedDataType<TrialSavedData> TYPE =
            new SavedDataType<>(DATA_ID, TrialSavedData::new, CODEC);

    public static TrialSavedData get(ServerLevel level) {
        if (level == null || level.getServer() == null) {
            return new TrialSavedData();
        }
        ServerLevel overworld = level.getServer().overworld();
        if (overworld == null) {
            return new TrialSavedData();
        }
        return overworld.getDataStorage().computeIfAbsent(TYPE);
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

    public static TrialSavedData load(CompoundTag tag) {
        TrialSavedData data = new TrialSavedData();
        ListTag list = tag.getListOrEmpty("RestorePoints");
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompoundOrEmpty(i);
            // 26.1.2：hasUUID/getUUID 已移除 → 用 UUIDUtil 的 int[4] 表示，并自行校验长度。
            int[] playerArr = entry.getIntArray("Player").orElse(null);
            if (playerArr == null || playerArr.length != 4) {
                continue;
            }
            Identifier dimId = Identifier.tryParse(entry.getStringOr("Dimension", ""));
            if (dimId == null) {
                continue;
            }
            UUID player = UUIDUtil.uuidFromIntArray(playerArr);
            ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, dimId);
            TrialDifficulty difficulty = TrialDifficulty.byIndex(entry.getIntOr("Difficulty", 0));
            data.restorePoints.put(player, new RestorePoint(dimension,
                    entry.getDoubleOr("X", 0.0), entry.getDoubleOr("Y", 0.0), entry.getDoubleOr("Z", 0.0),
                    entry.getFloatOr("Yaw", 0.0F), entry.getFloatOr("Pitch", 0.0F), difficulty));
        }
        return data;
    }

    public static CompoundTag save(TrialSavedData data) {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Map.Entry<UUID, RestorePoint> e : data.restorePoints.entrySet()) {
            RestorePoint p = e.getValue();
            CompoundTag entry = new CompoundTag();
            entry.putIntArray("Player", UUIDUtil.uuidToIntArray(e.getKey()));
            entry.putString("Dimension", p.dimension().identifier().toString());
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
