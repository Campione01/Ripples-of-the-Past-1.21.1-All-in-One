package rotp.addons.d4c.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;

/** 1.16 minion AI modes (ag.bh/bk), stored per owner. */
public final class D4CMinionAiMode {
    public static final int RANGED = 0;
    public static final int MELEE = 1;
    public static final int WAIT = 2;
    public static final int FOLLOW = 3;
    // 1.16 "stand attack": bare-handed melee
    public static final int UNARMED = 4;
    public static final int SMART = 5;
    public static final int COUNT = 6;
    // 1.16 ag.aa(UUID): getOrDefault(uuid, 5)
    public static final int DEFAULT = SMART;
    public static final String OWNER_KEY = "rotp_d4c.minion_ai_mode";

    public static final int TACTIC_RANGED = 0;
    public static final int TACTIC_MELEE = 1;
    /** The blow back of a minion that was hurt, with empty hands. */
    public static final int TACTIC_BARE = 2;

    // 1.16 ag.ad (:1049, :1090, :1143): how long a hurt is remembered, how near the target must be, and the waits after it
    public static final int HURT_MEMORY_TICKS = 60;
    public static final double STRIKE_BACK_RANGE = 3.0D;
    public static final int STRIKE_BACK_WAIT_TICKS = 40;
    public static final int STRIKE_BACK_ATTACK_WAIT_TICKS = 20;

    public enum Weapon { KEEP, COLT, SWORD, EMPTY }

    private D4CMinionAiMode() {}

    public static int sanitize(int mode) {
        return mode >= 0 && mode < COUNT ? mode : DEFAULT;
    }

    public static int next(int mode) {
        return (sanitize(mode) + 1) % COUNT;
    }

    /** @param ownerData the player's whole persistent data; the mode is in the part of it that outlives a death */
    public static int stored(CompoundTag ownerData) {
        CompoundTag kept = ownerData.getCompound(Player.PERSISTED_NBT_TAG);
        // Saves from before have it beside that part.
        CompoundTag holder = kept.contains(OWNER_KEY, Tag.TAG_INT) ? kept : ownerData;
        return holder.contains(OWNER_KEY, Tag.TAG_INT) ? sanitize(holder.getInt(OWNER_KEY)) : DEFAULT;
    }

    /** @param ownerData as in {@link #stored} */
    public static void store(CompoundTag ownerData, int mode) {
        CompoundTag kept = ownerData.getCompound(Player.PERSISTED_NBT_TAG);
        kept.putInt(OWNER_KEY, sanitize(mode));
        ownerData.put(Player.PERSISTED_NBT_TAG, kept);
        ownerData.remove(OWNER_KEY);
    }

    // wait and follow never pick a target
    public static boolean fights(int mode) {
        int m = sanitize(mode);
        return m != WAIT && m != FOLLOW;
    }

    public static boolean followsOwner(int mode) {
        return sanitize(mode) != WAIT;
    }

    // 1.16 ag.bk
    public static Weapon weapon(int mode) {
        return switch (sanitize(mode)) {
            case RANGED, SMART -> Weapon.COLT;
            case MELEE -> Weapon.SWORD;
            case UNARMED -> Weapon.EMPTY;
            default -> Weapon.KEEP;
        };
    }

    /**
     * 1.16 ag.ad.aa(double): Colt from 8 blocks, sword within 2.5, empty hands within 3 for a minion that strikes back.
     * 1.16 emptied the hands of a hurt minion up to 8 blocks away as well, where it then struck nobody.
     */
    public static int smartTactic(int current, double distance, boolean strikesBack) {
        if (strikesBack && distance <= STRIKE_BACK_RANGE) {
            return TACTIC_BARE;
        }
        if (distance <= 2.5D) {
            return TACTIC_MELEE;
        }
        if (distance >= 8.0D) {
            return TACTIC_RANGED;
        }
        if (current != TACTIC_RANGED) {
            return distance > 3.5D ? TACTIC_RANGED : TACTIC_MELEE;
        }
        return distance < 7.0D ? TACTIC_MELEE : TACTIC_RANGED;
    }
}
