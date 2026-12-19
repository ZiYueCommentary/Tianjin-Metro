package ziyue.tjmetro.mod;

import org.mtr.mapping.mapper.BlockEntityExtension;
import org.mtr.mod.block.BlockPSDAPGDoorBase;
import org.mtr.mod.block.IBlock;
import ziyue.tjmetro.mod.block.*;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Client-side fixed-rate animation state for Tianjin Metro platform doors.
 *
 * <p>The doors are kept in a dense array so that the per-tick update is a
 * linear, allocation-free array scan instead of three hash map traversals.
 * {@link #VALUES} is still used to look up the state of a single door while
 * rendering.</p>
 *
 * <p>{@link #tick()} must never iterate a structure that
 * {@link BlockPSDAPGDoorBase.BlockEntityBase#getDoorValue()} can mutate.
 * Resolving the door value lazily instantiates the neighbouring chunk's block
 * entities, which calls {@link #register(BlockEntityExtension)} re-entrantly.
 * Iterating the dense array by index makes such registration safe: new doors
 * are appended past the current scan bound and are picked up by the next
 * tick.</p>
 *
 * @author Codex
 * @since 1.1.2.261117
 */
public final class DoorAnimationState
{
    /**
     * Two units give a two-second complete opening at 20 TPS.
     */
    private static final float ANIMATION_TICK_DELTA = 2;
    private static final Map<BlockPSDAPGDoorBase.BlockEntityBase, AnimationValue> VALUES = new IdentityHashMap<>();
    private static AnimationValue[] ACTIVE = new AnimationValue[64];
    private static int ACTIVE_COUNT;

    private DoorAnimationState() {
    }

    public static void register(BlockEntityExtension blockEntity) {
        if (blockEntity instanceof BlockPSDAPGDoorBase.BlockEntityBase door && isTianjinDoor(door)) {
            if (VALUES.containsKey(door)) return;
            // Resolve the initial value before touching our own structures:
            // getDoorValue() may lazily instantiate (and register) other doors.
            final AnimationValue value = new AnimationValue(door, door.getDoorValue());
            if (ACTIVE_COUNT == ACTIVE.length) {
                ACTIVE = Arrays.copyOf(ACTIVE, ACTIVE_COUNT + (ACTIVE_COUNT >> 1) + 1);
            }
            VALUES.put(door, value);
            value.index = ACTIVE_COUNT;
            ACTIVE[ACTIVE_COUNT++] = value;
        }
    }

    public static void unregister(BlockEntityExtension blockEntity) {
        if (blockEntity instanceof BlockPSDAPGDoorBase.BlockEntityBase door) {
            final AnimationValue value = VALUES.remove(door);
            if (value != null) removeActive(value);
        }
    }

    public static double getInterpolatedDoorValue(BlockPSDAPGDoorBase.BlockEntityBase door, float tickDelta) {
        final AnimationValue value = VALUES.get(door);
        if (value == null) return door.getDoorValue();
        final float progress = Math.max(0, Math.min(1, tickDelta));
        return value.previous + (value.current - value.previous) * progress;
    }

    public static void tick() {
        // Snapshot the bound: registration may append during the third pass.
        final AnimationValue[] values = ACTIVE;
        final int size = ACTIVE_COUNT;
        for (int i = 0; i < size; i++) {
            final AnimationValue value = values[i];
            value.previous = value.current;
        }
        for (int i = 0; i < size; i++) {
            final BlockPSDAPGDoorBase.BlockEntityBase door = values[i].door;
            if (isAnimationController(door)) door.tick(ANIMATION_TICK_DELTA);
        }
        for (int i = 0; i < size; i++) {
            final AnimationValue value = values[i];
            value.current = value.door.getDoorValue();
        }
    }

    private static void removeActive(AnimationValue value) {
        final int last = --ACTIVE_COUNT;
        final AnimationValue moved = ACTIVE[last];
        ACTIVE[last] = null;
        if (moved != value) {
            ACTIVE[value.index] = moved;
            moved.index = value.index;
        }
    }

    private static boolean isTianjinDoor(BlockPSDAPGDoorBase.BlockEntityBase door) {
        return door instanceof BlockPSDDoorTianjin.BlockEntity
                || door instanceof BlockPSDDoorTianjinBMT.BlockEntity
                || door instanceof BlockPSDDoorTianjinJinjing.BlockEntity
                || door instanceof BlockAPGDoorTianjin.BlockEntity
                || door instanceof BlockAPGDoorTianjinBMT.BlockEntity
                || door instanceof BlockAPGDoorTianjinTRT.BlockEntity
                || door instanceof BlockAPGDoorTianjinJinjing.BlockEntity
                || door instanceof BlockAPGDoorSingle.BlockEntity
                || door instanceof BlockPSDDoorSingle.BlockEntity;
    }

    private static boolean isAnimationController(BlockPSDAPGDoorBase.BlockEntityBase door) {
        if (IBlock.getStatePropertySafe(door.getCachedState2(), IBlock.HALF) == IBlock.DoubleBlockHalf.UPPER) return false;
        if (door instanceof BlockAPGDoorSingle.BlockEntity || door instanceof BlockPSDDoorSingle.BlockEntity) return true;
        return IBlock.getStatePropertySafe(door.getCachedState2(), IBlock.SIDE) != IBlock.EnumSide.RIGHT;
    }

    private static final class AnimationValue
    {
        private final BlockPSDAPGDoorBase.BlockEntityBase door;
        private int index;
        private double previous;
        private double current;

        private AnimationValue(BlockPSDAPGDoorBase.BlockEntityBase door, double value) {
            this.door = door;
            previous = value;
            current = value;
        }
    }
}
