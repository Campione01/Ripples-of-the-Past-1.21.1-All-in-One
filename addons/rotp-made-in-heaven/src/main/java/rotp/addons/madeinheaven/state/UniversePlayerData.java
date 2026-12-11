package rotp.addons.madeinheaven.state;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.INBTSerializable;

/**
 * A player's part of the universe reset (attachment rotp_mih:universe_player, saved, kept through death). Every client
 * that sees the player gets {@link #reborn()}, which marks a reborn dead player's dopamine tint.
 */
public final class UniversePlayerData implements INBTSerializable<CompoundTag> {
    public static final StreamCodec<RegistryFriendlyByteBuf, UniversePlayerData> SYNC = StreamCodec.of(
            (buffer, data) -> {
                buffer.writeBoolean(data.reborn);
                buffer.writeVarInt(data.rebornEpoch + 1);
            },
            buffer -> {
                UniversePlayerData data = new UniversePlayerData();
                data.reborn = buffer.readBoolean();
                data.rebornEpoch = buffer.readVarInt() - 1;
                return data;
            });

    private int epochSeen = -1;
    private boolean spectating;
    private int previousGameMode = -1;
    private boolean reborn;
    private int rebornEpoch = -1;
    private boolean standStripPending;

    public static UniversePlayerData of(Player player) {
        return player.getData(MadeInHeavenAddon.UNIVERSE_PLAYER);
    }

    /** The last universe this player was placed in; -1 before the first reset reached him. */
    public int epochSeen() {
        return epochSeen;
    }

    /** Made a spectator by the reset he died in. */
    public boolean spectating() {
        return spectating;
    }

    /** The game mode the reset's spectating replaced, null if none. */
    public GameType previousGameMode() {
        return previousGameMode < 0 ? null : GameType.byId(previousGameMode);
    }

    /** A dead player reborn as a new person in this universe: the dopamine tint. */
    public boolean reborn() {
        return reborn;
    }

    public int rebornEpoch() {
        return rebornEpoch;
    }

    public boolean standStripPending() {
        return standStripPending;
    }

    void seeEpoch(int epoch) {
        epochSeen = Math.max(epochSeen, epoch);
    }

    void startSpectating(GameType previous) {
        if (!spectating) {
            spectating = true;
            previousGameMode = previous.getId();
        }
    }

    void stopSpectating() {
        spectating = false;
        previousGameMode = -1;
    }

    void markReborn(int epoch) {
        reborn = true;
        rebornEpoch = epoch;
    }

    /** The tint lasts for the rest of the universe he was reborn in. */
    boolean clearRebornBefore(int epoch) {
        if (reborn && rebornEpoch < epoch) {
            reborn = false;
            rebornEpoch = -1;
            return true;
        }
        return false;
    }

    void setStandStripPending(boolean pending) {
        standStripPending = pending;
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("EpochSeen", epochSeen);
        tag.putBoolean("Spectating", spectating);
        tag.putInt("PreviousGameMode", previousGameMode);
        tag.putBoolean("Reborn", reborn);
        tag.putInt("RebornEpoch", rebornEpoch);
        tag.putBoolean("StandStripPending", standStripPending);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        epochSeen = tag.contains("EpochSeen") ? tag.getInt("EpochSeen") : -1;
        spectating = tag.getBoolean("Spectating");
        previousGameMode = tag.contains("PreviousGameMode") ? tag.getInt("PreviousGameMode") : -1;
        reborn = tag.getBoolean("Reborn");
        rebornEpoch = tag.contains("RebornEpoch") ? tag.getInt("RebornEpoch") : -1;
        standStripPending = tag.getBoolean("StandStripPending");
    }
}
