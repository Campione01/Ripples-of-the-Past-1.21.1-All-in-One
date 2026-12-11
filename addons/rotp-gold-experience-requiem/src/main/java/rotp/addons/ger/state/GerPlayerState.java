package rotp.addons.ger.state;

import javax.annotation.Nullable;

import rotp.addons.ger.evolution.GerEvolutionTimeline;
import rotp.addons.ger.evolution.GerEvolutionTimeline.Outcome;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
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
                    return state;
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer, GerPlayerState state) {
                    buffer.writeVarInt(state.evolutionRemaining);
                    buffer.writeVarInt(state.evolutionElapsed);
                    buffer.writeVarInt(state.evolutionSequence);
                    buffer.writeByte(state.evolutionOutcome.id());
                }
            };

    private int evolutionRemaining;
    private int evolutionElapsed;
    private int evolutionSequence;
    private long evolutionStartGameTime;
    private Outcome evolutionOutcome = Outcome.NONE;
    @Nullable private transient InteractionHand evolutionHand;
    private ItemStack evolutionArrow = ItemStack.EMPTY;
    private boolean flightGranted;
    private boolean returnToZeroMarkAvailable;
    private boolean returnToZeroPresentationActive;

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
            evolutionElapsed++;
        }
    }

    public void endEvolution(Outcome outcome) {
        evolutionRemaining = 0;
        evolutionElapsed = 0;
        evolutionOutcome = outcome;
    }

    public void clearEvolution() {
        endEvolution(Outcome.NONE);
        evolutionArrow = ItemStack.EMPTY;
        evolutionHand = null;
    }

    /** The arrow the evolution took, given back if the core's uniqueness rule refuses GER at its end. */
    public void keepEvolutionArrow(ItemStack arrow) {
        evolutionArrow = arrow.copy();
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

    public boolean returnToZeroMarkAvailable() {
        return returnToZeroMarkAvailable;
    }

    public void setReturnToZeroMarkAvailable(boolean available) {
        returnToZeroMarkAvailable = available;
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
        evolutionHand = null;
        evolutionArrow = other.evolutionArrow.copy();
        flightGranted = other.flightGranted;
        returnToZeroMarkAvailable = false;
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
        }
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
        evolutionHand = null;
        evolutionArrow = ItemStack.parseOptional(
                provider, tag.getCompound("EvolutionArrow"));
        flightGranted = tag.getBoolean("FlightGranted");
        returnToZeroMarkAvailable = false;
        returnToZeroPresentationActive = false;
    }
}
