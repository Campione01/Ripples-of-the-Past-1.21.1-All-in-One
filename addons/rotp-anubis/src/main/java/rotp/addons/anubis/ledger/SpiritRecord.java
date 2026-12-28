package rotp.addons.anubis.ledger;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.util.Mth;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.ledger.SpiritLedger.Verdict;

/**
 * What the spirit itself knows and is, whatever sword it lives in: it goes along from host to host, and it is still there
 * when the spirit has gone back to the desert. Lives in the {@link SpiritLedger}, server thread only; every change marks the
 * ledger to be saved, and what a holder is shown raises {@link #revision()}.
 */
public final class SpiritRecord {
    public static final int MAX_GROWTH = 100;

    /** What to write on the two halves of a sword that has just broken. */
    public record Halves(SwordIdentity hilt, SwordIdentity point) {}

    /**
     * One piece it lives in.
     *
     * @param version of the one stack that is this piece now
     * @param lastHolder who had it out last, a player or a mob; empty as long as nobody has
     * @param lastPlace the last firm ground under whoever carried it, or where it lies as long as nobody has
     */
    private record Piece(int version, Optional<UUID> lastHolder, Optional<GlobalPos> lastPlace) {
        static final Codec<Piece> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("version").forGetter(Piece::version),
                UUIDUtil.CODEC.optionalFieldOf("last_holder").forGetter(Piece::lastHolder),
                GlobalPos.CODEC.optionalFieldOf("last_place").forGetter(Piece::lastPlace)
        ).apply(instance, Piece::new));

        static Piece untouched(int version) {
            return new Piece(version, Optional.empty(), Optional.empty());
        }
    }

    static final Codec<SpiritRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("token").forGetter(SpiritRecord::token),
            Codec.unboundedMap(SwordPart.CODEC, Piece.CODEC).fieldOf("pieces").forGetter(record -> record.pieces),
            Codec.INT.fieldOf("last_version").forGetter(record -> record.lastVersion),
            Codec.unboundedMap(SwordPart.CODEC, Codec.INT).optionalFieldOf("steel_below", Map.of())
                    .forGetter(record -> record.steelBelow),
            AttackBook.CODEC.optionalFieldOf("attacks", AttackBook.EMPTY).forGetter(SpiritRecord::attacks),
            Codec.INT.optionalFieldOf("growth", 0).forGetter(SpiritRecord::growth),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, HolderRecord.CODEC).optionalFieldOf("holders", Map.of())
                    .forGetter(record -> record.holders),
            UUIDUtil.CODEC_SET.optionalFieldOf("caught_by", Set.of()).forGetter(record -> record.caughtBy)
    ).apply(instance, SpiritRecord::new));

    private final UUID token;
    /** Everything it lives in: a whole sword, or the two halves of the antique sword. Empty while it is nowhere. */
    private final Map<SwordPart, Piece> pieces = new EnumMap<>(SwordPart.class);
    /** The highest version any piece ever had: moving, mending and breaking must not make an old stack look new. */
    private int lastVersion;
    /** A stack of this piece with a lower version stayed behind when the spirit left it: nothing brings it to life again. */
    private final Map<SwordPart, Integer> steelBelow = new EnumMap<>(SwordPart.class);
    private AttackBook attacks;
    private int growth;
    private final Map<UUID, HolderRecord> holders;
    /** Whose Stand has caught its blade. Nothing pushes them out: it does not fall for that twice, however much it learns besides. */
    private final Set<UUID> caughtBy;

    /** Pieces whose newest stack somebody has had since the server started; not saved. */
    private final Set<SwordPart> seen = EnumSet.noneOf(SwordPart.class);
    private int revision;
    private Runnable changed = () -> {};

    private SpiritRecord(UUID token, Map<SwordPart, Piece> pieces, int lastVersion, Map<SwordPart, Integer> steelBelow,
            AttackBook attacks, int growth, Map<UUID, HolderRecord> holders, Set<UUID> caughtBy) {
        this.token = Objects.requireNonNull(token, "token");
        this.pieces.putAll(pieces);
        this.lastVersion = pieces.values().stream().map(Piece::version).reduce(lastVersion, Math::max);
        this.steelBelow.putAll(steelBelow);
        this.attacks = attacks;
        this.growth = Mth.clamp(growth, 0, MAX_GROWTH);
        this.holders = new HashMap<>(holders);
        this.caughtBy = new HashSet<>(caughtBy);
    }

    static SpiritRecord fresh(UUID token) {
        return new SpiritRecord(token, Map.of(), 0, Map.of(), AttackBook.EMPTY, 0, Map.of(), Set.of());
    }

    void onChange(Runnable changed) {
        this.changed = changed;
    }

    private void touch() {
        revision++;
        changed.run();
    }

    public UUID token() {
        return token;
    }

    /** Goes up with every change since the server started: whoever shows this record compares it with what they showed. */
    public int revision() {
        return revision;
    }

    // -- Which stack is its home ------------------------------------------------------------------------------------------

    /** Every piece it lives in now; empty while it is nowhere. */
    public Set<SwordPart> parts() {
        return Set.copyOf(pieces.keySet());
    }

    public boolean livesIn(SwordPart part) {
        return pieces.containsKey(part);
    }

    /** What a stack is that says it is this spirit's home. */
    Verdict judge(SwordIdentity identity) {
        if (identity.version() < steelBelow.getOrDefault(identity.part(), 0)) {
            return Verdict.STEEL;
        }
        if (isNewest(identity)) {
            return Verdict.HOME;
        }
        // Somebody has had a newer one, or something that cannot be there beside it.
        return seen.stream().anyMatch(part -> part.excludes(identity.part()) && pieces.get(part).version() > identity.version())
                ? Verdict.STEEL : Verdict.ADOPTED;
    }

    private boolean isNewest(SwordIdentity identity) {
        Piece piece = pieces.get(identity.part());
        return piece != null && piece.version() == identity.version();
    }

    void see(SwordIdentity identity) {
        if (isNewest(identity)) {
            seen.add(identity.part());
        }
    }

    /** A piece this record knows nothing of, and nothing it knows speaks against it: then it is there, as it says. */
    void takeIn(SwordIdentity identity) {
        if (pieces.keySet().stream().noneMatch(identity.part()::excludes)) {
            pieces.put(identity.part(), Piece.untouched(identity.version()));
            lastVersion = Math.max(lastVersion, identity.version());
            changed.run();
        }
    }

    /**
     * The piece gets a home that is newer than every other: whatever else says it is this piece, or cannot be there beside it, is
     * steel from now on.
     */
    SwordIdentity settle(SwordPart part, int atLeastVersion) {
        return settle(part, atLeastVersion, pieces.getOrDefault(part, Piece.untouched(0)));
    }

    /** @param before whose holder and place go on */
    private SwordIdentity settle(SwordPart part, int atLeastVersion, Piece before) {
        lastVersion = Math.max(lastVersion, atLeastVersion) + 1;
        pieces.keySet().removeIf(part::excludes);
        pieces.put(part, new Piece(lastVersion, before.lastHolder(), before.lastPlace()));
        seen.retainAll(pieces.keySet());
        seen.add(part);
        changed.run();
        return new SwordIdentity(token, part, lastVersion);
    }

    /**
     * All of it lives in this one piece from now on: it has come into the world, has gone over into another sword, or its broken
     * blade has been put together. What is left over somewhere is steel for good, also when nobody has seen the new home since the
     * server started.
     *
     * @param from the piece this sword was until now, or the one it has left; null when it was nowhere
     */
    SwordIdentity moveIntoOne(@Nullable SwordIdentity from, SwordPart into) {
        int atLeastVersion = from == null ? 0 : from.version();
        for (SwordPart part : SwordPart.values()) {
            // The one it comes from may be all there is after a crash; then it is told by its version.
            if (part != into && (from == null || part != from.part())) {
                steelBelow.put(part, Math.max(lastVersion, atLeastVersion) + 1);
            }
        }
        Piece before = from == null ? null : pieces.get(from.part());
        pieces.clear();
        return settle(into, atLeastVersion, before == null ? Piece.untouched(0) : before);
    }

    /** The whole sword breaks. Whoever had it has the half with the grip. */
    Halves breakInTwo() {
        Piece whole = pieces.get(SwordPart.WHOLE);
        if (whole == null) {
            throw new IllegalStateException("There is no whole sword it lives in, only " + parts());
        }
        SwordIdentity hilt = settle(SwordPart.HILT, 0, whole);
        return new Halves(hilt, settle(SwordPart.POINT, 0, new Piece(0, Optional.empty(), whole.lastPlace())));
    }

    /** It leaves every sword there is. */
    void leaveAll() {
        for (SwordPart part : SwordPart.values()) {
            steelBelow.put(part, lastVersion + 1);
        }
        pieces.clear();
        seen.clear();
        changed.run();
    }

    // -- What it knows ----------------------------------------------------------------------------------------------------

    public AttackBook attacks() {
        return attacks;
    }

    public void setAttacks(AttackBook book) {
        if (!attacks.equals(book)) {
            attacks = Objects.requireNonNull(book, "book");
            touch();
        }
    }

    /** How much stronger its fights have made it for good, 0 to {@link #MAX_GROWTH}. */
    public int growth() {
        return growth;
    }

    public void setGrowth(int points) {
        int next = Mth.clamp(points, 0, MAX_GROWTH);
        if (growth != next) {
            growth = next;
            touch();
        }
    }

    /** Whether the Stand of this being has ever caught its blade between the palms. */
    public boolean wasCaughtBy(UUID rival) {
        return caughtBy.contains(rival);
    }

    /** For good: from now on it knows how they do it. */
    public void setCaughtBy(UUID rival) {
        if (caughtBy.add(rival)) {
            changed.run();
        }
    }

    /** What it knows of this player; {@link HolderRecord#STRANGER} for one it has never met. */
    public HolderRecord holder(UUID player) {
        return holders.getOrDefault(player, HolderRecord.STRANGER);
    }

    public void setHolder(UUID player, HolderRecord record) {
        HolderRecord before = holder(player);
        if (record.equals(before)) {
            return;
        }
        holders.put(player, record);
        if (record.drawn() != before.drawn() || record.tamed() != before.tamed()) {
            touch();
        } else {
            // The rest changes from second to second and is not told to them this way.
            changed.run();
        }
    }

    /** Whether this player has ever drawn it. */
    public boolean knows(UUID player) {
        return holder(player).drawn();
    }

    /** Who drew this piece last, a player or a mob; null while nobody has, and for a piece there is not. */
    @Nullable
    public UUID lastHolder(SwordPart part) {
        Piece piece = pieces.get(part);
        return piece == null ? null : piece.lastHolder().orElse(null);
    }

    /** Only for {@code Grips}. */
    public void drawnBy(SwordPart part, UUID holder, boolean player) {
        if (player) {
            setHolder(holder, holder(holder).withDrawn());
        }
        Piece piece = pieces.get(part);
        if (piece != null && !holder.equals(lastHolder(part))) {
            pieces.put(part, new Piece(piece.version(), Optional.of(holder), piece.lastPlace()));
            changed.run();
        }
    }

    // -- Where it can come back to ----------------------------------------------------------------------------------------

    /** The carrier of this piece stands on firm ground here. */
    public void setLastPlace(SwordPart part, GlobalPos place) {
        Piece piece = pieces.get(part);
        if (piece != null && !place.equals(piece.lastPlace().orElse(null))) {
            pieces.put(part, new Piece(piece.version(), piece.lastHolder(), Optional.of(place)));
            changed.run();
        }
    }

    /** This piece has come to rest here. Counts only while no other place is known: what somebody has stood on is safer ground. */
    public void setFirstPlace(SwordPart part, GlobalPos place) {
        Piece piece = pieces.get(part);
        if (piece != null && piece.lastPlace().isEmpty()) {
            setLastPlace(part, place);
        }
    }

    /**
     * Where this piece was last on firm ground, or null. Forgotten with this call: a place it falls from again must not be tried
     * twice.
     */
    @Nullable
    public GlobalPos takeLastPlace(SwordPart part) {
        Piece piece = pieces.get(part);
        if (piece == null || piece.lastPlace().isEmpty()) {
            return null;
        }
        pieces.put(part, new Piece(piece.version(), piece.lastHolder(), Optional.empty()));
        changed.run();
        return piece.lastPlace().get();
    }
}
