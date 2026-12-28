package rotp.addons.anubis.ledger;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordPart;

/**
 * The one entry a world has for the one spirit it can hold: what the spirit knows, which stack is its home (or which two, once its
 * antique sword has broken), how it came into this world, and for how long nobody has had any of it. Saved with the overworld, server
 * thread only. It asks what a stack is only when one is met: a sword in a chest needs no watching.
 */
public final class SpiritLedger extends SavedData {
    /** The file's name in the world's data folder; the rewinds leave it alone (AnubisAddon). */
    public static final String FILE = "rotp_anubis_spirit";
    /** So long the server must have run without anybody having it: nobody loses it overnight in a world that is closed. */
    public static final int LEAST_RUNNING_TICKS = 60 * 60 * 20;
    private static final int FORMAT = 1;
    private static final int SAVE_CLOCK_EVERY_TICKS = 60 * 20;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final SavedData.Factory<SpiritLedger> FACTORY =
            new SavedData.Factory<>(SpiritLedger::new, SpiritLedger::load, null);

    /** Where the spirit stands with this world. */
    public enum Presence implements StringRepresentable {
        /** Nothing has brought it yet, or it went back: a ruin or a creature may. */
        NOWHERE("nowhere"),
        /** A creature carries it that nobody has met. When that one is gone, it is nowhere again. */
        OUT_THERE("out_there"),
        /** Somebody has found it. Nothing else brings it as long as this is so. */
        FOUND("found");

        private static final Codec<Presence> CODEC = StringRepresentable.fromEnum(Presence::values);

        private final String name;

        Presence(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /** What a stack turns out to be that says the spirit lives in it. */
    public enum Verdict {
        /** The world has not seen it yet, and there is no other: the spirit comes with it. */
        NEW,
        HOME,
        /** Ledger and stack disagree after a crash or a restored save, and nobody has had the newer one: this is it once it is used. */
        ADOPTED,
        /** The spirit is elsewhere: this is the sword it was before. */
        STEEL
    }

    private record State(Optional<SpiritRecord> spirit, Presence presence, Optional<UUID> creature, Optional<Arrival> arrival,
            Map<SwordPart, Sighting> sightings, List<SwordPart> alone, Optional<Long> aloneSince, long aloneTicks) {
        static final Codec<State> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                SpiritRecord.CODEC.optionalFieldOf("spirit").forGetter(State::spirit),
                Presence.CODEC.optionalFieldOf("presence", Presence.NOWHERE).forGetter(State::presence),
                UUIDUtil.CODEC.optionalFieldOf("creature").forGetter(State::creature),
                Arrival.CODEC.optionalFieldOf("arrival").forGetter(State::arrival),
                Codec.unboundedMap(SwordPart.CODEC, Sighting.CODEC).optionalFieldOf("sightings", Map.of()).forGetter(State::sightings),
                SwordPart.CODEC.listOf().optionalFieldOf("alone", List.of()).forGetter(State::alone),
                Codec.LONG.optionalFieldOf("alone_since").forGetter(State::aloneSince),
                Codec.LONG.optionalFieldOf("alone_ticks", 0L).forGetter(State::aloneTicks)
        ).apply(instance, State::new));
    }

    /** Null in a world that has never seen it; from then on it stays, wherever the spirit is. */
    @Nullable
    private SpiritRecord spirit;
    private Presence presence = Presence.NOWHERE;
    @Nullable
    private UUID creature;
    @Nullable
    private Arrival arrival;
    /** Where each piece was seen last. */
    private final Map<SwordPart, Sighting> sightings = new EnumMap<>(SwordPart.class);
    /** The pieces that nobody has. */
    private final Set<SwordPart> alone = EnumSet.noneOf(SwordPart.class);
    /** Real time in milliseconds since which nobody has any of it; null while somebody has a piece. */
    @Nullable
    private Long aloneSinceEpochMs;
    /** How long the server has run since then. */
    private long aloneRunningTicks;
    /** A state this version cannot read, kept beside the new one. */
    @Nullable
    private Tag unreadable;

    SpiritLedger() {}

    public static SpiritLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, FILE);
    }

    /** What the spirit knows, or null when this world has never seen it. */
    @Nullable
    public SpiritRecord spirit() {
        return spirit;
    }

    public Presence presence() {
        return presence;
    }

    /** Whether nature may bring it now: a ruin its sword, a desert its creature. */
    public boolean mayAppear() {
        return presence == Presence.NOWHERE;
    }

    /** How it came into this world; null unless it has been found. */
    @Nullable
    public Arrival arrival() {
        return arrival;
    }

    /** Where any of it was seen last; null as long as nobody has seen it since it came. */
    @Nullable
    public Sighting sighting() {
        return sightings.values().stream().max(Comparator.comparingLong(Sighting::epochMs)).orElse(null);
    }

    /** Where this piece was seen last; null when nobody has seen it, or there is none. */
    @Nullable
    public Sighting sighting(SwordPart part) {
        return sightings.get(part);
    }

    // -- Coming and going -------------------------------------------------------------------------------------------------

    /**
     * It comes into this world for good. Only for {@code Dwellings}, and only while it {@link #mayAppear}.
     *
     * @return what to write on the one stack that is its home
     */
    public SwordIdentity arrive(Arrival how) {
        requireNowhere();
        found(how);
        return record(UUID.randomUUID()).moveIntoOne(null, SwordPart.WHOLE);
    }

    /**
     * A creature carries it from now on, and nobody has met that one yet. Only for {@code Dwellings}, and only while it
     * {@link #mayAppear}.
     */
    public SwordIdentity sendOut(UUID carrier) {
        requireNowhere();
        presence = Presence.OUT_THERE;
        creature = carrier;
        setDirty();
        return record(UUID.randomUUID()).moveIntoOne(null, SwordPart.WHOLE);
    }

    private void requireNowhere() {
        if (!mayAppear()) {
            throw new IllegalStateException("There is only one of it, and it is " + presence.getSerializedName());
        }
    }

    /**
     * Somebody has fought the creature or slain it: it has been found for good, and from now on it counts how long nobody has it.
     * Nothing for any other being, and nothing twice. Only for {@code Dwellings}.
     */
    public void creatureMet(UUID carrier, Arrival how, Sighting where) {
        if (presence == Presence.OUT_THERE && carrier.equals(creature)) {
            found(how);
            sightings.put(SwordPart.WHOLE, where);
            alone.add(SwordPart.WHOLE);
            // The time begins only now.
            stopClock();
            startOrStopClock(where.epochMs());
        }
    }

    /** The creature has gone and nobody ever met it: the spirit is nowhere again. Nothing for any other being, and nothing twice. */
    public void creatureGone(UUID carrier) {
        if (presence == Presence.OUT_THERE && carrier.equals(creature)) {
            goBack();
        }
    }

    private void found(Arrival how) {
        presence = Presence.FOUND;
        creature = null;
        arrival = how;
        setDirty();
    }

    /** It leaves every sword and waits to be found again; it keeps what it knows. Only for {@code Dwellings}. */
    public void goBack() {
        presence = Presence.NOWHERE;
        creature = null;
        arrival = null;
        if (spirit != null) {
            spirit.leaveAll();
        }
        forgetWhereItWas();
    }

    /** It lives in other pieces from now on, and nobody has seen those yet. */
    private void forgetWhereItWas() {
        sightings.clear();
        alone.clear();
        stopClock();
        setDirty();
    }

    private SpiritRecord record(UUID tokenOfANewOne) {
        if (spirit == null) {
            spirit = watched(SpiritRecord.fresh(tokenOfANewOne));
        }
        return spirit;
    }

    private SpiritRecord watched(SpiritRecord record) {
        record.onChange(this::setDirty);
        return record;
    }

    // -- Which stack is its home ------------------------------------------------------------------------------------------

    /** What a stack is that says the spirit lives in it, by what it says. Changes nothing. */
    public Verdict judge(@Nullable SwordIdentity identity) {
        if (identity == null) {
            return mayAppear() ? Verdict.NEW : Verdict.STEEL;
        }
        if (spirit == null) {
            return Verdict.ADOPTED;
        }
        return spirit.token().equals(identity.token()) ? spirit.judge(identity) : Verdict.STEEL;
    }

    /**
     * Somebody puts this stack to use. The version goes up when another being than the last holder does, or when the stack was
     * not known to be the newest: whatever else claims to be the spirit's home is steel from then on. Only for {@code Dwellings},
     * and only when {@link #judge} has not said steel.
     *
     * @return what the stack has to say from now on; the same as before when nothing has changed
     */
    public SwordIdentity use(SwordIdentity identity, UUID user) {
        Verdict verdict = judge(identity);
        if (verdict == Verdict.STEEL) {
            throw new IllegalArgumentException("The spirit does not live in " + identity);
        }
        SpiritRecord record = record(identity.token());
        return verdict == Verdict.HOME && user.equals(record.lastHolder(identity.part())) ? identity
                : record.settle(identity.part(), identity.version());
    }

    /**
     * A stack of a world whose ledger was lost, or older than it: the ledger takes the spirit as found, and the stack as the piece
     * it says it is if it knows of nothing else in its place. Only for {@code Dwellings}.
     */
    public void adopt(SwordIdentity identity, Arrival how) {
        record(identity.token()).takeIn(identity);
        if (presence != Presence.FOUND) {
            found(how);
        }
    }

    /**
     * All of it lives in this one piece from now on, nearly always a whole sword. Only for {@code Dwellings}.
     *
     * @param from the piece it leaves for that, or the half that is a whole sword again
     * @return what to write on the one stack that is its home
     */
    public SwordIdentity moveIntoOne(SwordIdentity from, SwordPart into) {
        SwordIdentity home = spiritInThisWorld().moveIntoOne(from, into);
        forgetWhereItWas();
        return home;
    }

    /** Its antique sword has broken, and it lives on in both halves. Only for {@code Dwellings}. */
    public SpiritRecord.Halves breakInTwo() {
        SpiritRecord.Halves halves = spiritInThisWorld().breakInTwo();
        forgetWhereItWas();
        return halves;
    }

    private SpiritRecord spiritInThisWorld() {
        if (spirit == null || presence != Presence.FOUND) {
            throw new IllegalStateException("Nobody has found it, it is " + presence.getSerializedName());
        }
        return spirit;
    }

    // -- Who has it -------------------------------------------------------------------------------------------------------

    /** A player has it on them, now. */
    public void held(SwordIdentity identity, Sighting where) {
        see(identity, where);
        alone.removeIf(identity.part()::excludes);
        startOrStopClock(where.epochMs());
    }

    /** It lies or stands somewhere, flies, or a creature carries it. If nobody had any of it before, the time goes on. */
    public void alone(SwordIdentity identity, Sighting where) {
        see(identity, where);
        alone.add(identity.part());
        startOrStopClock(where.epochMs());
    }

    private void see(SwordIdentity identity, Sighting where) {
        sightings.keySet().removeIf(identity.part()::excludes);
        sightings.put(identity.part(), where);
        if (spirit != null) {
            spirit.see(identity);
        }
        setDirty();
    }

    /** The time runs exactly while nobody has any piece of it. */
    private void startOrStopClock(long nowEpochMs) {
        boolean nobodyHasAny = !alone.isEmpty()
                && (spirit == null || spirit.parts().stream().allMatch(part -> alone.stream().anyMatch(part::excludes)));
        if (!nobodyHasAny) {
            stopClock();
        } else if (aloneSinceEpochMs == null) {
            aloneSinceEpochMs = nowEpochMs;
            aloneRunningTicks = 0;
            setDirty();
        }
    }

    private void stopClock() {
        if (aloneSinceEpochMs != null) {
            aloneSinceEpochMs = null;
            aloneRunningTicks = 0;
            setDirty();
        }
    }

    /** Since when nobody has any of it, real time in milliseconds; null while somebody has a piece. */
    @Nullable
    public Long aloneSinceEpochMs() {
        return aloneSinceEpochMs;
    }

    /**
     * One server tick.
     *
     * @param afterHours real hours without anybody after which it goes back; 0 for never
     * @return whether it is time to go back ({@code Dwellings.goBack}); nothing has happened yet
     */
    public boolean tick(long nowEpochMs, int afterHours) {
        if (aloneSinceEpochMs == null || presence != Presence.FOUND) {
            return false;
        }
        aloneRunningTicks++;
        if (aloneRunningTicks % SAVE_CLOCK_EVERY_TICKS == 0) {
            setDirty();
        }
        return afterHours > 0 && aloneRunningTicks >= LEAST_RUNNING_TICKS
                && nowEpochMs - aloneSinceEpochMs >= TimeUnit.HOURS.toMillis(afterHours);
    }

    // -- Saving -----------------------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        State state = new State(Optional.ofNullable(spirit), presence, Optional.ofNullable(creature), Optional.ofNullable(arrival),
                sightings, List.copyOf(alone), Optional.ofNullable(aloneSinceEpochMs), aloneRunningTicks);
        tag.putInt("format", FORMAT);
        tag.put("state", State.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), state)
                .getOrThrow(error -> new IllegalStateException("The spirit's ledger cannot be written: " + error)));
        if (unreadable != null) {
            tag.put("unreadable", unreadable);
        }
        return tag;
    }

    static SpiritLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        SpiritLedger ledger = new SpiritLedger();
        ledger.unreadable = tag.get("unreadable");
        // Half a state is none: taking it would lose the other half with the next save.
        DataResult<State> read = State.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.getCompound("state"));
        read.error().ifPresent(error -> LOGGER.error("The state in {} cannot be read and is kept as it is: {}", FILE, error.message()));
        read.result().ifPresentOrElse(ledger::take, () -> ledger.unreadable = tag.get("state"));
        return ledger;
    }

    private void take(State state) {
        spirit = state.spirit().map(this::watched).orElse(null);
        presence = state.presence();
        creature = state.creature().orElse(null);
        arrival = state.arrival().orElse(null);
        sightings.putAll(state.sightings());
        alone.addAll(state.alone());
        aloneSinceEpochMs = state.aloneSince().orElse(null);
        aloneRunningTicks = state.aloneTicks();
        if (presence == Presence.OUT_THERE) {
            // The server stopped and with it the creature nobody had met.
            goBack();
        }
    }
}
