package rotp.addons.achtungbaby.state;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.INBTSerializable;

public final class AchtungBabyState
        implements INBTSerializable<CompoundTag> {
    private static final String PERFECT = "PerfectInvisible";
    private static final String GHOST = "GhostMode";
    private static final String ORIGINAL_GAME_MODE = "OriginalGameMode";
    private static final String GHOST_START = "GhostStartTick";
    private static final String GHOST_PENALTY_UNTIL = "GhostPenaltyUntil";

    private boolean perfectInvisible;
    private boolean standInvisible;
    private boolean standInvisibilityRanOut;
    private boolean ghostMode;
    private int originalGameMode = -1;
    private long ghostStartTick;
    private long ghostPenaltyUntil;
    private long bloodiedUntil;
    @Nullable
    private ResourceKey<Level> ghostRoomLevel;
    @Nullable
    private Vec3 ghostRoom;

    public boolean perfectInvisible() {
        return perfectInvisible;
    }

    /** Whether Perfect Invisibility hides the user now: not while Blood Splash's blood is on them. */
    public boolean perfectlyHidden() {
        return perfectInvisible && bloodiedUntil == 0L;
    }

    /** Server. Game time at which another user's blood is off this player again, 0 without any; not saved. */
    public long bloodiedUntil() {
        return bloodiedUntil;
    }

    public void setBloodiedUntil(long gameTime) {
        bloodiedUntil = gameTime;
    }

    public boolean standInvisible() {
        return standInvisible;
    }

    public void setStandInvisible(boolean value) {
        standInvisible = value;
    }

    /** Server. Whether that invisibility had run out by the end of the tick before. */
    public boolean standInvisibilityRanOut() {
        return standInvisibilityRanOut;
    }

    public void setStandInvisibilityRanOut(boolean value) {
        standInvisibilityRanOut = value;
    }

    public boolean ghostMode() {
        return ghostMode;
    }

    public int originalGameMode() {
        return originalGameMode;
    }

    /** Game time at which the current ghost mode began, for the upkeep tick and the duration cap. */
    public long ghostStartTick() {
        return ghostStartTick;
    }

    /** Game time before which ghost mode refuses to start again, after stamina ran out under it. */
    public long ghostPenaltyUntil() {
        return ghostPenaltyUntil;
    }

    public void setGhostPenaltyUntil(long gameTime) {
        ghostPenaltyUntil = gameTime;
    }

    /** Server. Where the ghost last had room for its body in this level, or null; not saved. */
    @Nullable
    public Vec3 ghostRoom(ResourceKey<Level> level) {
        return level == ghostRoomLevel ? ghostRoom : null;
    }

    public void setGhostRoom(ResourceKey<Level> level, Vec3 position) {
        ghostRoomLevel = level;
        ghostRoom = position;
    }

    public void setPerfectInvisible(boolean value) {
        perfectInvisible = value;
    }

    public void beginGhostMode(int gameMode, long gameTime) {
        ghostMode = true;
        ghostStartTick = gameTime;
        if (originalGameMode < 0) {
            originalGameMode = gameMode;
        }
    }

    public void endGhostMode() {
        ghostMode = false;
        ghostStartTick = 0L;
        originalGameMode = -1;
        ghostRoomLevel = null;
        ghostRoom = null;
    }

    public boolean clear() {
        boolean changed = perfectInvisible || standInvisible || ghostMode
                || originalGameMode >= 0;
        perfectInvisible = false;
        standInvisible = false;
        ghostMode = false;
        ghostStartTick = 0L;
        originalGameMode = -1;
        bloodiedUntil = 0L;
        ghostRoomLevel = null;
        ghostRoom = null;
        return changed;
    }

    public void applyClientSnapshot(
            boolean perfect, boolean ghost, boolean stand) {
        perfectInvisible = perfect;
        standInvisible = stand;
        ghostMode = ghost;
        originalGameMode = -1;
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(PERFECT, perfectInvisible);
        tag.putBoolean(GHOST, ghostMode);
        tag.putInt(ORIGINAL_GAME_MODE, originalGameMode);
        tag.putLong(GHOST_START, ghostStartTick);
        tag.putLong(GHOST_PENALTY_UNTIL, ghostPenaltyUntil);
        return tag;
    }

    @Override
    public void deserializeNBT(
            HolderLookup.Provider provider, CompoundTag tag) {
        perfectInvisible = tag.getBoolean(PERFECT);
        ghostMode = tag.getBoolean(GHOST);
        originalGameMode = tag.contains(ORIGINAL_GAME_MODE)
                ? tag.getInt(ORIGINAL_GAME_MODE)
                : -1;
        ghostStartTick = tag.getLong(GHOST_START);
        ghostPenaltyUntil = tag.getLong(GHOST_PENALTY_UNTIL);
    }
}
