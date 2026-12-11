package rotp.addons.thefool.sand;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** The donor's saved keys: a player's PlayerPersisted.TheFoolSand, another entity's TheFoolSand in its persistent data. */
public final class SandData {
    private static final String PERSISTED = "PlayerPersisted";
    private static final String ROOT = "TheFoolSand";
    private static final String KEY_RESERVOIR = "Reservoir";
    private static final String KEY_GLIDE_TICKS = "GlideTicks";
    private static final String KEY_LAST_GLIDE = "LastGlideTime";
    private static final String KEY_ARMOR_TICKS = "ArmorTicks";
    private static final String KEY_ARMOR_IMPROVED = "ArmorImproved";
    private static final String KEY_GLIDE_IMPROVED = "GlideImproved";

    private SandData() {}

    public static CompoundTag root(LivingEntity entity) {
        CompoundTag holder = entity.getPersistentData();
        if (entity instanceof Player) {
            if (!holder.contains(PERSISTED, Tag.TAG_COMPOUND)) {
                holder.put(PERSISTED, new CompoundTag());
            }
            holder = holder.getCompound(PERSISTED);
        }
        if (!holder.contains(ROOT, Tag.TAG_COMPOUND)) {
            holder.put(ROOT, new CompoundTag());
        }
        return holder.getCompound(ROOT);
    }

    private static CompoundTag readRoot(LivingEntity entity) {
        CompoundTag holder = entity.getPersistentData();
        if (entity instanceof Player) {
            holder = holder.getCompound(PERSISTED);
        }
        return holder.getCompound(ROOT);
    }

    public static int getReservoir(LivingEntity entity) {
        return Math.max(root(entity).getInt(KEY_RESERVOIR), 0);
    }

    public static void setReservoir(LivingEntity entity, int units) {
        root(entity).putInt(KEY_RESERVOIR, Math.max(units, 0));
    }

    public static int getGlideTicks(LivingEntity entity) {
        return readRoot(entity).getInt(KEY_GLIDE_TICKS);
    }

    public static boolean isGliding(LivingEntity entity) {
        return getGlideTicks(entity) > 0;
    }

    public static void setGlideTicks(LivingEntity entity, int ticks) {
        root(entity).putInt(KEY_GLIDE_TICKS, Math.max(ticks, 0));
    }

    public static long getLastGlideTime(LivingEntity entity) {
        return root(entity).getLong(KEY_LAST_GLIDE);
    }

    public static void setLastGlideTime(LivingEntity entity, long gameTime) {
        root(entity).putLong(KEY_LAST_GLIDE, gameTime);
    }

    public static boolean isGlideImproved(LivingEntity entity) {
        return root(entity).getBoolean(KEY_GLIDE_IMPROVED);
    }

    public static void setGlideImproved(LivingEntity entity, boolean improved) {
        root(entity).putBoolean(KEY_GLIDE_IMPROVED, improved);
    }

    public static int getArmorTicks(LivingEntity entity) {
        return readRoot(entity).getInt(KEY_ARMOR_TICKS);
    }

    public static boolean isArmorActive(LivingEntity entity) {
        return getArmorTicks(entity) > 0;
    }

    public static void setArmorTicks(LivingEntity entity, int ticks) {
        root(entity).putInt(KEY_ARMOR_TICKS, Math.max(ticks, 0));
    }

    public static boolean isArmorImproved(LivingEntity entity) {
        return root(entity).getBoolean(KEY_ARMOR_IMPROVED);
    }

    public static void setArmorImproved(LivingEntity entity, boolean improved) {
        root(entity).putBoolean(KEY_ARMOR_IMPROVED, improved);
    }

    public static void clearActiveStates(LivingEntity entity) {
        setGlideTicks(entity, 0);
        setArmorTicks(entity, 0);
    }

    public static void copy(LivingEntity from, LivingEntity to, boolean wasDeath, boolean keepReservoirOnDeath) {
        CompoundTag old = root(from).copy();
        CompoundTag now = root(to);
        for (String key : old.getAllKeys()) {
            now.put(key, old.get(key));
        }
        if (wasDeath) {
            clearActiveStates(to);
            if (!keepReservoirOnDeath) {
                setReservoir(to, 0);
            }
        }
    }
}
