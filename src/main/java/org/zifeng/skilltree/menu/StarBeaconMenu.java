package org.zifeng.skilltree.menu;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.zifeng.skilltree.beacon.StarBeaconAbility;
import org.zifeng.skilltree.blockentity.StarBeaconBlockEntity;
import org.zifeng.skilltree.init.ModMenus;

/**
 * 星能信标管理界面（无物品槽，纯数据/按钮）：
 * 0 能力序号(-1=无) / 1 半径档位 / 2 开关 / 3 当前 FE 低 16 位 / 4 最大 FE 低 16 位 / 5 状态码
 * 6 治疗等级 / 7 净化等级 / 8 汲灵等级 / 9~11 方块坐标低 16 位
 * 12~13 当前 FE、最大 FE 高 16 位 / 14~16 方块坐标高 16 位。
 * <p>1.20.1 的 ContainerData 网络同步每格为 16 位 short，无法一次承载 2,000,000 FE、
 * 或方块坐标超出 ±32767 的世界；这些字段以高低位分格发送，Menu 端还原完整 int。
 */
public class StarBeaconMenu extends AbstractContainerMenu {
    private final ContainerData data;
    private final StarBeaconBlockEntity blockEntity;

    public StarBeaconMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, new SimpleContainerData(17), null);
    }

    public StarBeaconMenu(int containerId, Inventory inventory, StarBeaconBlockEntity blockEntity) {
        this(containerId, inventory, blockEntity.getContainerData(), blockEntity);
    }

    public StarBeaconMenu(int containerId, Inventory inventory, ContainerData data, StarBeaconBlockEntity blockEntity) {
        super(ModMenus.STAR_BEACON.get(), containerId);
        this.data = data;
        this.blockEntity = blockEntity;
        addDataSlots(data);
    }

    public StarBeaconBlockEntity getBlockEntity() {
        return blockEntity;
    }

    public BlockPos getBlockPos() {
        return new BlockPos(
                (data.get(14) << 16) | (data.get(9) & 0xFFFF),
                (data.get(15) << 16) | (data.get(10) & 0xFFFF),
                (data.get(16) << 16) | (data.get(11) & 0xFFFF));
    }

    public StarBeaconAbility getAbility() {
        int ordinal = data.get(0);
        StarBeaconAbility[] values = StarBeaconAbility.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : null;
    }

    public int getRadiusTier() {
        return Math.max(0, Math.min(2, data.get(1)));
    }

    public boolean isEnabled() {
        return data.get(2) == 1;
    }

    public int getEnergy() {
        return (data.get(12) << 16) | (data.get(3) & 0xFFFF);
    }

    public int getCapacity() {
        return (data.get(13) << 16) | (data.get(4) & 0xFFFF);
    }

    public int getStatus() {
        return data.get(5);
    }

    public int getAbilityLevel(StarBeaconAbility ability) {
        return switch (ability) {
            case HEAL -> data.get(6);
            case PURIFY -> data.get(7);
            case XP -> data.get(8);
        };
    }

    @Override
    public @NotNull ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        if (blockEntity == null) {
            return true;
        }
        if (!player.blockPosition().closerThan(blockEntity.getBlockPos(), 64.0)) {
            return false;
        }
        return blockEntity.getLevel() == null || blockEntity.canManage(player);
    }
}
