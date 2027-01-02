package rotp.addons.ger.state;

import java.util.Objects;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.evolution.GerEvolutionEntrance;
import rotp.addons.ger.evolution.GerEvolutionRise.Rise;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;
import rotp.core.powersystem.standpower.StandInstance;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.INBTSerializable;

public final class GerPlayerState
        implements INBTSerializable<CompoundTag> {
    /** The presentation state shared with the player and every tracker. */
    public static final StreamCodec<RegistryFriendlyByteBuf, GerPlayerState>
            STREAM_CODEC = new StreamCodec<>() {
                @Override
                public GerPlayerState decode(RegistryFriendlyByteBuf buffer) {
                    GerPlayerState state = new GerPlayerState();
                    state.evolutionRemaining = buffer.readVarInt();
                    state.evolutionElapsed = buffer.readVarInt();
                    state.evolutionSequence = buffer.readVarInt();
                    state.evolutionOutcome = Outcome.byId(buffer.readUnsignedByte());
                    state.hasEvolved = buffer.readBoolean();
                    state.rise = buffer.readBoolean() ? Rise.STREAM_CODEC.decode(buffer) : null;
                    state.syncedRequiemLook = buffer.readBoolean() ? buffer.readResourceLocation() : null;
                    return state;
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer, GerPlayerState state) {
                    buffer.writeVarInt(state.evolutionRemaining);
                    buffer.writeVarInt(state.evolutionElapsed);
                    buffer.writeVarInt(state.evolutionSequence);
                    buffer.writeByte(state.evolutionOutcome.id());
                    buffer.writeBoolean(state.hasEvolved);
                    buffer.writeBoolean(state.rise != null);
                    if (state.rise != null) {
                        Rise.STREAM_CODEC.encode(buffer, state.rise);
                    }
                    ResourceLocation look = state.isEvolving() ? state.keptLook(GoldExperienceRequiemAddon.GER_STAND.getId()) : null;
                    buffer.writeBoolean(look != null);
                    if (look != null) {
                        buffer.writeResourceLocation(look);
                    }
                }
            };

    private int evolutionRemaining;
    private int evolutionElapsed;
    private int evolutionSequence;
    private long evolutionStartGameTime;
    private Outcome evolutionOutcome = Outcome.NONE;
    /** Never saved: whoever comes back stands on their own feet. */
    @Nullable private Rise rise;
    @Nullable private transient InteractionHand evolutionHand;
    /** Known to the server alone, from the moment Gold Experience is gone until a repeated evolution ends. */
    @Nullable private transient GerEvolutionEntrance repeatEntrance;
    private ItemStack evolutionArrow = ItemStack.EMPTY;
    /** The user's hand that the arrow above came out of. */
    private InteractionHand evolutionArrowHand = InteractionHand.MAIN_HAND;
    private ItemStack embeddedArrow = ItemStack.EMPTY;
    private boolean hasEvolved;
    /** Arrows put into or taken out of the Stand: Return to Zero gives back the inventory, not the Stand. */
    private int embeddedArrowMoves;
    /** Read from data of R774, which spent the arrow and kept no word of it. Never saved. */
    private boolean fromR774;
    /** The look chosen for a Stand, by the Stand's id: the core keeps it in the Stand that the arrow replaces. */
    private CompoundTag chosenLooks = new CompoundTag();
    /** On a client alone: what its picture of the evolution needs of the looks above. */
    @Nullable private ResourceLocation syncedRequiemLook;
    private boolean flightGranted;
    /** Told to their own client alone, and never saved: the open session is the truth. */
    private long returnToZeroSetAt;
    @Nullable private ChunkPos returnToZeroCenter;
    @Nullable private ResourceKey<Level> returnToZeroLevel;
    private boolean returnToZeroPresentationActive;
    public static final long NOT_HELD = -1L;
    /** On the user's own client alone, for the sign in the slot. */
    private long markHeldSince = NOT_HELD;

    public boolean isEvolving() {
        return evolutionRemaining > 0;
    }

    public int evolutionRemaining() {
        return evolutionRemaining;
    }

    public int evolutionElapsed() {
        return evolutionElapsed;
    }

    public int evolutionSequence() {
        return evolutionSequence;
    }

    public long evolutionStartGameTime() {
        return evolutionStartGameTime;
    }

    public Outcome evolutionOutcome() {
        return evolutionOutcome;
    }

    /** On both sides; null while the evolution does not hold its user in the air. */
    @Nullable
    public Rise rise() {
        return rise;
    }

    public void setRise(@Nullable Rise rise) {
        this.rise = rise;
    }

    /** Server: where Requiem comes in at the end of the repeated evolution that runs; null when that is not known. */
    @Nullable
    public GerEvolutionEntrance repeatEntrance() {
        return repeatEntrance;
    }

    public void setRepeatEntrance(GerEvolutionEntrance entrance) {
        repeatEntrance = entrance;
    }

    public void beginEvolution(int ticks, long gameTime) {
        evolutionRemaining = Math.max(0, ticks);
        evolutionElapsed = 0;
        evolutionSequence++;
        evolutionStartGameTime = gameTime;
        evolutionOutcome = Outcome.NONE;
    }

    public void advanceEvolution() {
        if (evolutionRemaining > 0) {
            evolutionRemaining--;
            evolutionElapsed = hasEvolved
                    ? GerEvolutionTimeline.repeatFrame(GerEvolutionTimeline.REPEAT_TOTAL - evolutionRemaining)
                    : evolutionElapsed + 1;
        }
    }

    public void endEvolution(Outcome outcome) {
        evolutionRemaining = 0;
        evolutionElapsed = 0;
        evolutionOutcome = outcome;
        rise = null;
        repeatEntrance = null;
    }

    public void clearEvolution() {
        endEvolution(Outcome.NONE);
        evolutionArrow = ItemStack.EMPTY;
        evolutionHand = null;
    }

    public boolean hasEvolved() {
        return hasEvolved;
    }

    public void embedArrow(ItemStack arrow) {
        embeddedArrowMoves++;
        embeddedArrow = arrow;
        hasEvolved = true;
    }

    public boolean hasEmbeddedArrow() {
        return !embeddedArrow.isEmpty();
    }

    public int embeddedArrowMoves() {
        return embeddedArrowMoves;
    }

    public ItemStack takeEmbeddedArrow() {
        if (hasEmbeddedArrow()) {
            embeddedArrowMoves++;
        }
        ItemStack arrow = embeddedArrow;
        embeddedArrow = ItemStack.EMPTY;
        return arrow;
    }

    /** Whether these data came from R774 and nobody has asked yet: true once at most. */
    public boolean takeFromR774() {
        boolean old = fromR774;
        fromR774 = false;
        return old;
    }

    /** Notes the look of the Stand that goes, and gives the one that comes the look noted when it last went. */
    public void handOverLooks(StandInstance going, StandInstance coming) {
        String left = going.getStandId().toString();
        chosenLooks.remove(left);
        going.getSelectedSkin().ifPresent(look -> chosenLooks.putString(left, look.toString()));
        if (chosenLooks.contains(coming.getStandId().toString())) {
            coming.setCustomSkin(Optional.ofNullable(keptLook(coming.getStandId())));
        }
    }

    @Nullable
    private ResourceLocation keptLook(ResourceLocation standId) {
        String key = standId.toString();
        return chosenLooks.contains(key) ? ResourceLocation.tryParse(chosenLooks.getString(key)) : null;
    }

    /** Client, while the evolution runs: the look its end will summon Requiem in, empty for her usual one. */
    public Optional<ResourceLocation> requiemLook() {
        return Optional.ofNullable(syncedRequiemLook);
    }

    public void keepEvolutionArrow(ItemStack arrow, InteractionHand from) {
        evolutionArrow = arrow.copy();
        evolutionArrowHand = from;
    }

    public InteractionHand evolutionArrowHand() {
        return evolutionArrowHand;
    }

    public ItemStack takeEvolutionArrow() {
        ItemStack arrow = evolutionArrow;
        evolutionArrow = ItemStack.EMPTY;
        return arrow;
    }

    public ItemStack peekEvolutionArrow() {
        return evolutionArrow;
    }

    @Nullable
    public InteractionHand evolutionHand() {
        return evolutionHand;
    }

    public void setEvolutionHand(@Nullable InteractionHand hand) {
        evolutionHand = hand;
    }

    public void skipEvolutionTo(int elapsed) {
        evolutionElapsed = elapsed;
        evolutionRemaining = GerEvolutionTimeline.TOTAL - elapsed;
    }

    public boolean flightGranted() {
        return flightGranted;
    }

    public void setFlightGranted(boolean flightGranted) {
        this.flightGranted = flightGranted;
    }

    /** The game time at which the player's mark was set; 0 while none stands. */
    public long returnToZeroSetAt() {
        return returnToZeroSetAt;
    }

    /** The chunk it was set in; null while none stands. */
    @Nullable
    public ChunkPos returnToZeroCenter() {
        return returnToZeroCenter;
    }

    /** Null while none stands. */
    @Nullable
    public ResourceKey<Level> returnToZeroLevel() {
        return returnToZeroLevel;
    }

    /**
     * @param setAt 0 with both nulls for none
     * @return whether that is news
     */
    public boolean setReturnToZero(
            long setAt,
            @Nullable ChunkPos center,
            @Nullable ResourceKey<Level> level) {
        if (returnToZeroSetAt == setAt
                && Objects.equals(returnToZeroCenter, center)
                && Objects.equals(returnToZeroLevel, level)) {
            return false;
        }
        returnToZeroSetAt = setAt;
        returnToZeroCenter = center;
        returnToZeroLevel = level;
        return true;
    }

    /** The game time since which the user holds the key that wipes their mark, else {@link #NOT_HELD}. Client only. */
    public long markHeldSince() {
        return markHeldSince;
    }

    public void setMarkHeldSince(long gameTime) {
        markHeldSince = gameTime;
    }

    public boolean returnToZeroPresentationActive() {
        return returnToZeroPresentationActive;
    }

    public void setReturnToZeroPresentationActive(
            boolean active) {
        returnToZeroPresentationActive = active;
    }

    public void copyFrom(GerPlayerState other) {
        evolutionRemaining = other.evolutionRemaining;
        evolutionElapsed = other.evolutionElapsed;
        evolutionSequence = other.evolutionSequence;
        evolutionStartGameTime = other.evolutionStartGameTime;
        evolutionOutcome = Outcome.NONE;
        rise = null;
        repeatEntrance = null;
        evolutionHand = null;
        evolutionArrow = other.evolutionArrow.copy();
        evolutionArrowHand = other.evolutionArrowHand;
        embeddedArrow = other.embeddedArrow.copy();
        hasEvolved = other.hasEvolved;
        embeddedArrowMoves = other.embeddedArrowMoves;
        chosenLooks = other.chosenLooks.copy();
        flightGranted = other.flightGranted;
        setReturnToZero(0L, null, null);
        returnToZeroPresentationActive = false;
    }

    @Override
    public CompoundTag serializeNBT(
            HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("EvolutionRemaining", evolutionRemaining);
        tag.putInt("EvolutionElapsed", evolutionElapsed);
        tag.putInt("EvolutionSequence", evolutionSequence);
        tag.putLong("EvolutionStart", evolutionStartGameTime);
        if (!evolutionArrow.isEmpty()) {
            tag.put("EvolutionArrow", evolutionArrow.save(provider));
            tag.putBoolean("EvolutionArrowOffHand", evolutionArrowHand == InteractionHand.OFF_HAND);
        }
        if (hasEmbeddedArrow()) {
            tag.put("EmbeddedArrow", embeddedArrow.save(provider));
        }
        tag.putBoolean("HasEvolved", hasEvolved);
        tag.putInt("EmbeddedArrowMoves", embeddedArrowMoves);
        tag.put("ChosenLooks", chosenLooks.copy());
        tag.putBoolean("FlightGranted", flightGranted);
        return tag;
    }

    @Override
    public void deserializeNBT(
            HolderLookup.Provider provider, CompoundTag tag) {
        evolutionRemaining = Math.max(
                0, tag.getInt("EvolutionRemaining"));
        evolutionElapsed = Math.max(
                0, tag.getInt("EvolutionElapsed"));
        evolutionSequence = tag.getInt("EvolutionSequence");
        evolutionStartGameTime = tag.getLong("EvolutionStart");
        evolutionOutcome = Outcome.NONE;
        rise = null;
        repeatEntrance = null;
        evolutionHand = null;
        evolutionArrow = ItemStack.parseOptional(
                provider, tag.getCompound("EvolutionArrow"));
        evolutionArrowHand = tag.getBoolean("EvolutionArrowOffHand")
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        embeddedArrow = ItemStack.parseOptional(provider, tag.getCompound("EmbeddedArrow"));
        hasEvolved = tag.getBoolean("HasEvolved");
        fromR774 = !tag.contains("HasEvolved");
        embeddedArrowMoves = tag.getInt("EmbeddedArrowMoves");
        chosenLooks = tag.getCompound("ChosenLooks").copy();
        flightGranted = tag.getBoolean("FlightGranted");
        setReturnToZero(0L, null, null);
        returnToZeroPresentationActive = false;
    }
}
