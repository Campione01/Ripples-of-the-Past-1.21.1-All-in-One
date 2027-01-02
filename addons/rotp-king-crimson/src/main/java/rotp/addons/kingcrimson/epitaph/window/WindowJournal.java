package rotp.addons.kingcrimson.epitaph.window;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.RandomSequences;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.ShoulderRidingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.raid.Raids;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.levelgen.structure.StructureFeatureIndexSavedData;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.maps.MapIndex;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.ScoreboardSaveData;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.time.TimeImmunities;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.area.NotedBeings;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.uniqueness.AppearedStandsData;
import rotp.core.subsystems.uniqueness.CreatureStandRegistry;

/**
 * What the participants of one window do to the world while it is open (EPITAPH-ARCH 3.5), written down so that the
 * pull-back can undo it: who acts at every moment, the blocks that changed under him, the entities he made, and those he
 * hurt, used, took or removed. What cannot be put back makes him a hole: he is not pulled back, and what he did stays.
 * Nothing is kept on an entity or on disk: the journal is memory, and is gone with its window.
 *
 * <p>Blocks and entities are kept as copies of the core ({@link WorldCopies}), those of other mods too. Things proof
 * against Stands are never kept: they stay with whoever has them at the end, as in every other rewind.</p>
 */
public final class WindowJournal {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Whether any window is open. Every hook of the journal and of the walls starts by reading it. */
    public static boolean active;
    private static final List<WindowJournal> OPEN = new ArrayList<>();
    /** Who acts now, on the server thread: a participant of an open window, or nobody. */
    @Nullable
    private static Participant actor;

    /** One who is pulled back when the window closes, unless he became a hole. */
    public static final class Participant {
        final WindowJournal journal;
        Entity entity;
        final WindowSnapshot snapshot;
        /** Whose he is: a Stand is its user, a shot its shooter. A hole of the owner is his hole. */
        @Nullable
        final Participant owner;
        boolean hole;
        String why = "";

        private Participant(WindowJournal journal, Entity entity, @Nullable Participant owner) {
            this.journal = journal;
            this.entity = entity;
            this.owner = owner;
            this.snapshot = WindowSnapshot.of(entity);
        }

        /** The entity as it is now: the one of the press, or the one that was made again in its place. */
        public Entity entity() {
            return entity;
        }

        public boolean isHole() {
            return hole;
        }

        public String why() {
            return why;
        }
    }

    /** An entity nobody of the window made, as it was before a participant first hurt, used, took or removed it. */
    static final class Touched {
        final Entity entity;
        final EntityCopy was;
        final Vec3 at;
        final boolean noPhysics;
        /** What {@link #cargoOf} gave then. */
        @Nullable
        final List<ItemStack> cargo;
        final Set<Participant> by = new LinkedHashSet<>();

        private Touched(Entity entity, EntityCopy was) {
            this.entity = entity;
            this.was = was;
            this.at = entity.position();
            this.noPhysics = entity.noPhysics;
            this.cargo = cargoOf(entity);
        }
    }

    /** An entity a participant made in the window. Gone, it is fine only if it went by the hand of one who is pulled back. */
    static final class Made {
        final Entity entity;
        final Participant owner;
        /** What {@link #cargoOf} gave as it came. */
        @Nullable
        final List<ItemStack> cargo;
        /** The others who used it or took it away. It stays if its maker is not pulled back, and then they are not either. */
        final Set<Participant> users = new LinkedHashSet<>();
        /** Who acted as it went; null while it is there, and if that was somebody outside or it left in another way. */
        @Nullable
        Participant goneBy;

        private Made(Entity entity, Participant owner) {
            this.entity = entity;
            this.owner = owner;
            this.cargo = cargoOf(entity);
        }
    }

    /** Told when a participant becomes a hole, by the journal itself or at the pull-back. */
    public interface Listener {
        void onHole(Entity participant, String why);
    }

    final ServerLevel level;
    final String name;
    private final TimeImmunities.Rewinder rewinder;
    /** The game time of the level at the press. */
    private final long pressedAt;
    private final Listener listener;
    final Map<Integer, Participant> participants = new LinkedHashMap<>();
    final Map<Entity, Made> made = new IdentityHashMap<>();
    final WindowBlocks blocks;
    final Map<Entity, Touched> touched = new IdentityHashMap<>();
    /** By the id of a body that was turned into another, the id of that one. */
    final Map<UUID, UUID> turns = new HashMap<>();
    /** The rows of the world's list of Stands that have appeared as it was last seen, and those a participant brought about. */
    private List<String> appearedRows;
    final Map<String, Participant> appeared = new HashMap<>();
    /** What holes made and others used. */
    final List<Made> staying = new ArrayList<>();
    /** What no rewind touches: it is nobody's doing, whatever becomes of it. */
    private final Set<Entity> leftAlone = Collections.newSetFromMap(new IdentityHashMap<>());
    private boolean open = true;

    private WindowJournal(ServerPlayer user, Listener listener) {
        this.level = user.serverLevel();
        this.name = user.getScoreboardName();
        this.rewinder = EpitaphPredictions.rewinder(user);
        this.pressedAt = level.getGameTime();
        this.listener = listener;
        this.blocks = new WindowBlocks(level);
        this.appearedRows = AppearedStandsData.get(level.getServer()).records();
    }

    /** Opens the journal of a window of this user, in the level they are in. */
    public static WindowJournal open(ServerPlayer user, Listener listener) {
        WindowJournal journal = new WindowJournal(user, listener);
        OPEN.add(journal);
        active = true;
        return journal;
    }

    /** Takes an entity into the window as it is now: it will be put back so. Whose it is must have joined before it. */
    @Nullable
    public Participant join(Entity entity, @Nullable Entity ownedBy) {
        if (TargetContacts.owner(entity) != entity) {
            return null;
        }
        Participant owner = ownedBy != null ? participants.get(ownedBy.getId()) : null;
        Participant joined = new Participant(this, entity, owner != null && owner.entity == ownedBy ? owner : null);
        participants.put(entity.getId(), joined);
        return joined;
    }

    /** No new entry from here, and the walls of this window are down. What was written stays for the pull-back. */
    public void close() {
        if (open) {
            open = false;
            OPEN.remove(this);
            active = !OPEN.isEmpty();
            if (actor != null && actor.journal == this) {
                turnTo(null);
            }
        }
    }

    public boolean isOpen() {
        return open;
    }

    public List<Participant> participants() {
        return List.copyOf(participants.values());
    }

    /** The participant this very entity is in this window, hole or not; null for anything else. */
    @Nullable
    public Participant of(@Nullable Entity entity) {
        Participant found = entity != null ? participants.get(entity.getId()) : null;
        return found != null && found.entity == entity ? found : null;
    }

    // The one place where the actor changes: how the last one left the blocks he changed is written down here.
    private static void turnTo(@Nullable Participant next) {
        Participant last = actor;
        if (last != next) {
            actor = null;
            if (last != null) {
                last.journal.blocks.settle();
            }
            actor = next;
        }
    }

    /**
     * The journal looks at something itself, and nobody acts meanwhile: a copy of a type that is new to the core comes with a
     * trial object, which is loaded, may say that it changed, and goes again.
     */
    static <T> T unheard(Supplier<T> look) {
        Participant acting = actor;
        actor = null;
        try {
            return look.get();
        }
        finally {
            actor = acting;
        }
    }

    /** From here a bracket: what happens is the doing of the participant this entity is, was made by, or was first touched by. */
    public static void act(@Nullable Entity entity) {
        EpitaphSandbox.countPass();
        turnTo(entity != null ? actorOf(entity) : null);
    }

    /** From here a bracket: the tick of a block or a fluid at a place a participant changed is his who changed it last. */
    public static void actAt(Level level, BlockPos pos) {
        EpitaphSandbox.countPass();
        turnTo(lastAt(level, pos));
    }

    @Nullable
    private static Participant lastAt(Level level, BlockPos pos) {
        Participant last = null;
        for (WindowJournal journal : OPEN) {
            WindowBlocks.Entry entry = journal.level == level ? journal.blocks.at(pos) : null;
            if (entry != null) {
                for (Participant by : entry.by) {
                    last = by.hole ? last : by;
                }
            }
        }
        return last;
    }

    /** The same for the tick of a block entity: what a furnace or a hopper that a participant set does is his doing. */
    public static void tick(Level level, BlockPos pos, Runnable ticks) {
        Participant by = lastAt(level, pos);
        if (by == null) {
            ticks.run();
            return;
        }
        turnTo(by);
        try {
            by.journal.blocks.begin(pos);
            ticks.run();
        }
        finally {
            turnTo(null);
        }
    }

    /** The same work as a bracket of its own: for what is queued to the server thread on behalf of this entity. */
    public static Runnable bracket(Entity entity, Runnable work) {
        return () -> bracket(entity, () -> {
            work.run();
            return null;
        }).get();
    }

    /** The same, for work that answers. Who acted around it acts again when it is done. */
    public static <T> Supplier<T> bracket(Entity entity, Supplier<T> work) {
        return () -> {
            Participant around = actor;
            act(entity);
            try {
                return work.get();
            }
            finally {
                turnTo(around != null && !around.hole && around.journal.open ? around : null);
            }
        };
    }

    /** The end of a bracket: nobody acts. */
    public static void rest() {
        turnTo(null);
    }

    @Nullable
    static Participant actor() {
        return actor;
    }

    /** The participant who stands behind an entity: itself, the one who made it, or the first who touched it. No hole. */
    @Nullable
    static Participant actorOf(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        for (WindowJournal journal : OPEN) {
            Participant found = journal.of(entity);
            if (found == null) {
                Made thing = journal.made.get(entity);
                found = thing != null ? thing.owner : null;
            }
            if (found == null) {
                Touched other = journal.touched.get(entity);
                found = other != null && !other.by.isEmpty() ? other.by.iterator().next() : null;
            }
            if (found != null) {
                return found.hole ? null : found;
            }
        }
        return null;
    }

    /** Who acts now, or failing that who stands behind the first of these entities that somebody stands behind. */
    @Nullable
    static Participant actorOr(@Nullable Entity first, @Nullable Entity second) {
        if (actor != null) {
            return actor;
        }
        Participant behind = actorOf(first);
        return behind != null ? behind : actorOf(second);
    }

    /** The participant of an open window this very entity is, null for a hole and for anything else. */
    @Nullable
    public static Participant participantOf(@Nullable Entity entity) {
        for (WindowJournal journal : OPEN) {
            Participant found = journal.of(entity);
            if (found != null) {
                return found.hole ? null : found;
            }
        }
        return null;
    }

    public static boolean isParticipant(@Nullable Entity entity) {
        return active && participantOf(entity) != null;
    }

    /** Whether what this player earns is held back: he is in a window, and what he does may be undone. */
    public static boolean holdsBack(@Nullable Player player) {
        return participantOf(player) != null;
    }

    /** The participant who made this entity in an open window, null when nobody did. */
    @Nullable
    static Participant ownerOf(@Nullable Entity entity) {
        for (WindowJournal journal : OPEN) {
            Made thing = entity != null ? journal.made.get(entity) : null;
            if (thing != null) {
                return thing.owner;
            }
        }
        return null;
    }

    /** Whether a block was changed in an open window by somebody other than this participant: it is theirs till the window ends. */
    static boolean changedByOthers(LevelAccessor level, BlockPos pos, @Nullable Participant by) {
        for (WindowJournal journal : OPEN) {
            WindowBlocks.Entry entry = journal.level == level ? journal.blocks.at(pos) : null;
            if (entry != null && (by == null || !entry.by.contains(by))) {
                return true;
            }
        }
        return false;
    }

    /** Whether a participant of an open window made this entity. */
    public static boolean isMade(@Nullable Entity entity) {
        return active && ownerOf(entity) != null;
    }

    /** Whether this item is kept where it can be found again: a participant dropped it or took a part of it. */
    public static boolean walls(ItemEntity item) {
        return keeps(item, null);
    }

    /**
     * Whether this is kept from somebody, or from whatever is nobody (null), while the walls stand. What a participant made
     * only he collects; what he took a part of is put back whole, so that nobody outside gets the rest.
     */
    public static boolean keeps(Entity thing, @Nullable Entity from) {
        if (!WindowBoundary.wallsOn) {
            return false;
        }
        Participant owner = ownerOf(thing);
        Participant taker = participantOf(from);
        return owner != null ? owner != taker : taker == null && isTouched(thing);
    }

    private static boolean isTouched(Entity thing) {
        return OPEN.stream().anyMatch(journal -> journal.touched.containsKey(thing));
    }

    /**
     * Whether the window's end undoes what somebody outside does with this now: it takes part, or a participant made it or
     * did something to it.
     */
    static boolean belongsToWindow(Entity thing) {
        return participantOf(thing) != null || ownerOf(thing) != null || isTouched(thing);
    }

    /**
     * A creature is about to take this item up, all or a part of it: kept as it lies, as for a player. One that it leaves
     * alone after all, for it asks about everything that lies at its feet, is not kept.
     *
     * @param takes what the creature does; not run for an item that is kept from it
     */
    public static void takeUp(Entity taker, ItemEntity item, Runnable takes) {
        if (!keeps(item, taker)) {
            keepAsItLies(actorOf(taker), item, takes);
        }
    }

    /**
     * The same for a hopper, as a block or as a cart: it acts for whoever set it.
     *
     * @param takes what the hopper does, with its answer
     * @return that answer; false for an item that is kept from it
     */
    public static boolean swallow(ItemEntity item, BooleanSupplier takes) {
        if (walls(item)) {
            return false;
        }
        boolean[] answer = new boolean[1];
        keepAsItLies(actor, item, () -> answer[0] = takes.getAsBoolean());
        return answer[0];
    }

    private static void keepAsItLies(@Nullable Participant by, ItemEntity item, Runnable takes) {
        Touched before = by != null ? by.journal.touched.get(item) : null;
        if (by == null || before != null && before.by.contains(by)) {
            takes.run();
            return;
        }
        ItemStack lay = item.getItem().copy();
        touch(by, item);
        takes.run();
        Touched kept = by.journal.touched.get(item);
        if (kept != null && !item.isRemoved() && ItemStack.matches(lay, item.getItem())) {
            kept.by.remove(by);
            if (kept.by.isEmpty()) {
                by.journal.touched.remove(item);
            }
        }
    }

    /** A participant is gone from the game as it was at the press (dead, logged out, elsewhere): he is a hole. */
    public static void holeIfParticipant(Entity entity, String why) {
        Participant found = participantOf(entity);
        if (found != null) {
            found.journal.hole(found, why);
        }
    }

    /** He is not pulled back: what he made is his for good, and what he did stays. Whose owner he is goes with him. */
    void hole(Participant gone, String why) {
        if (gone.hole) {
            return;
        }
        leave(gone.entity, why);
        listener.onHole(gone.entity, why);
        for (Participant other : List.copyOf(participants.values())) {
            if (other.owner == gone) {
                hole(other, "whose it is is not pulled back");
            }
        }
    }

    /** The prediction itself says that this participant is out: the same, with no word back to it. */
    public void leave(Entity entity, String why) {
        Participant found = of(entity);
        if (found != null && !found.hole) {
            if (actor == found) {
                turnTo(null);
            }
            found.hole = true;
            found.why = why;
            for (Made thing : List.copyOf(made.values())) {
                if (thing.owner == found) {
                    made.remove(thing.entity);
                    if (!thing.users.isEmpty()) {
                        staying.add(thing);
                    }
                }
            }
            LOGGER.info("Epitaph[hole] {}: {} is not pulled back: {}", name, describe(found.entity), why);
        }
    }

    /** Whoever a rule of the core has exempted from the pull-back since the press is a hole. */
    public void letExemptGo() {
        for (Participant participant : participants()) {
            if (!participant.hole && isExempt(participant.entity)) {
                hole(participant, "no rewind reaches him");
            }
        }
    }

    /** Whether a rule of the core keeps this entity, there or gone, out of a rewind to the press. */
    boolean isExempt(Entity entity) {
        return TimeImmunities.exemptFromRewind(level, entity.getUUID(), pressedAt, rewinder);
    }

    /** The same for the block at this place. */
    boolean isExempt(BlockPos pos) {
        return TimeImmunities.exemptFromRewind(level, pos, pressedAt, rewinder);
    }

    static String describe(Entity entity) {
        return entity instanceof Player player ? player.getScoreboardName()
                : BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) + "#" + entity.getId();
    }

    /** From the head of Level.setBlock: a block is about to change while a participant acts. Kept once, as it was. */
    public static void blockChanging(Level level, BlockPos pos) {
        EpitaphSandbox.countPass();
        Participant by = actor;
        if (by != null && by.journal.level == level && !by.journal.blocks.changing(pos, by)) {
            by.journal.hole(by, "a block he changed could not be written down, at " + pos.toShortString());
        }
    }

    /** The core is about to write a block past Level.setBlock, as a rewind does. */
    public static void silentWrite(ServerLevel level, BlockPos pos) {
        if (active) {
            blockChanging(level, pos);
        }
    }

    /** A player clicks a block, and what is in it may change before anybody hears of it. */
    static void clicked(Player player, BlockPos pos) {
        Participant by = actor;
        if (by != null && by.entity == player && player.level() == by.journal.level) {
            by.journal.blocks.click(pos);
        }
    }

    /**
     * A block entity changed while a participant acted. Where he neither changed the block nor clicked it, what went into it
     * cannot be found again.
     */
    public static void blockEntityChanged(Level level, BlockPos pos) {
        Participant by = actor;
        if (by != null && by.journal.level == level && !by.journal.blocks.contentsChanged(pos, by)) {
            by.journal.hole(by, "a block entity changed under him at " + pos.toShortString());
        }
    }

    /**
     * An entity came into the level. It is his who acts; with nobody acting (what a key of a mod set off runs outside any
     * bracket), his who shot it, threw it, or whose Stand it is.
     */
    public static void entityAdded(Entity entity) {
        EpitaphSandbox.countPass();
        Participant owner = actor;
        if (owner == null) {
            owner = actorOf(entity instanceof Projectile shot ? shot.getOwner() : entity instanceof ItemEntity item ? item.getOwner()
                    : entity instanceof StandEntity stand ? stand.getUser() : null);
        }
        if (owner != null && owner.journal.level == entity.level() && owner.journal.of(entity) == null) {
            mark(owner, entity);
        }
    }

    static void mark(Participant owner, Entity entity) {
        WindowJournal journal = owner.journal;
        if (journal.open && !owner.hole && !journal.leavesAlone(entity)) {
            journal.made.put(entity, new Made(entity, owner));
        }
    }

    /**
     * A creature has become another one, by whatever hand: who stands behind the old body stands behind the new one, which goes
     * when the old one comes back.
     */
    static void turned(Entity from, Entity into) {
        Participant by = actorOf(from);
        if (by == null || from.getUUID().equals(into.getUUID())) {
            return;
        }
        WindowJournal journal = by.journal;
        // one that is turned back has its first id again, and the way from body to body must not run in a circle
        journal.turns.remove(into.getUUID());
        journal.turns.put(from.getUUID(), into.getUUID());
        Made thing = journal.made.get(into);
        if (thing == null) {
            mark(by, into);
        } else if (thing.owner != by) {
            thing.users.add(by);
        }
    }

    private boolean leavesAlone(Entity entity) {
        if (!leftAlone.contains(entity)) {
            if (!WorldCopies.isExempt(entity) && !unheard(() -> StandProofHistory.isItself(entity))) {
                return false;
            }
            // Remembered, for an item is empty by the time it goes.
            leftAlone.add(entity);
        }
        return true;
    }

    /**
     * What a cart or a boat with a chest holds, but for what is proof against Stands; null for anything else, and as long as
     * nobody has opened it for the first time. Nobody of a window opens a menu, so what comes into it or goes out of it is
     * somebody else's doing.
     */
    @Nullable
    static List<ItemStack> cargoOf(Entity entity) {
        return entity instanceof ContainerEntity box && !(box instanceof Hopper) && box.getLootTable() == null
                ? box.getItemStacks().stream().map(stack -> StandProofHistory.withoutProof(stack, entity.registryAccess()).copy())
                        .filter(stack -> !stack.isEmpty()).toList() : null;
    }

    /**
     * From the head of Entity.setRemoved. What a participant made may go while he, or it itself, acts: an arrow that hit,
     * an item he took back; or by the hand of another who is pulled back too. What he did not make and takes out of the
     * world is kept as it is, to be made again.
     */
    public static void entityRemoving(Entity entity, Entity.RemovalReason reason) {
        if (entity.level().isClientSide()) {
            return;
        }
        EpitaphSandbox.countPass();
        for (WindowJournal journal : OPEN) {
            Made thing = journal.made.get(entity);
            if (thing != null) {
                thing.goneBy = reason.shouldDestroy() ? actor : null;
                if (actor != null && actor != thing.owner) {
                    thing.users.add(actor);
                }
                return;
            }
        }
        // A parrot that sits down on a shoulder does so in its own tick, and from then on it is in the data of the player.
        Participant by = actor == null && entity instanceof ShoulderRidingEntity bird ? participantOf(bird.getOwner()) : actor;
        if (by != null && reason.shouldDestroy()) {
            touch(by, entity);
        }
    }

    /** An entity nobody of the window made is hurt, used, taken or removed by a participant: kept as it is now, once. */
    static void touch(Participant by, Entity entity) {
        WindowJournal journal = by.journal;
        if (!journal.open || by.hole || entity.level() != journal.level || journal.of(entity) != null) {
            return;
        }
        Made thing = journal.made.get(entity);
        if (thing != null) {
            if (thing.owner != by) {
                thing.users.add(by);
            }
            return;
        }
        // By its number the level knows only what is in it: not what somebody tries out and lets go of, nor what is gone.
        if (!WorldCopies.isRecorded(entity) || TargetContacts.owner(entity) != entity
                || journal.level.getEntity(entity.getId()) != entity || journal.leavesAlone(entity)) {
            return;
        }
        Touched kept = journal.touched.get(entity);
        if (kept == null) {
            if (entity instanceof ItemEntity item && item.getItem().isEmpty()) {
                // Whatever it was is in other hands already, and an item of nothing cannot be made again.
                journal.hole(by, "he took up an item that was not written down");
                return;
            }
            EntityCopy was = unheard(() -> WorldCopies.takeEntity(entity));
            if (was == null) {
                journal.hole(by, "what he touched cannot be written down: " + describe(entity));
                return;
            }
            kept = new Touched(entity, was);
            journal.touched.put(entity, kept);
        }
        kept.by.add(by);
    }

    /**
     * Saved data of the world was marked changed while a participant acted: a hole, but for what the game itself keeps so, for
     * what no rewind touches, as the register of things proof against Stands, which follows whoever carries one, and for the
     * core's records of creatures: as each is put back, made again or taken out, they say again what it has and where it is.
     */
    public static void savedDataChanged(SavedData data) {
        EpitaphSandbox.countPass();
        Participant by = actor;
        if (data instanceof AppearedStandsData list) {
            // whoever acts: what somebody outside has written there is not taken for a participant's afterwards
            for (WindowJournal journal : List.copyOf(OPEN)) {
                journal.appeared(list, by != null && by.journal == journal ? by : null);
            }
            return;
        }
        if (data instanceof CreatureStandRegistry || data instanceof NotedBeings) {
            return;
        }
        if (by == null || data instanceof MapItemSavedData || data instanceof MapIndex || data instanceof ScoreboardSaveData
                || data instanceof Raids || data instanceof RandomSequences || data instanceof ForcedChunksSavedData
                || data instanceof StructureFeatureIndexSavedData
                || HistoryPreservation.isWorldDataKept(by.journal.level.getServer(), data)) {
            return;
        }
        by.journal.hole(by, "saved data changed under him: " + data.getClass().getName());
    }

    // No creature that is put back takes its Stand off the list again, and one that is unmet again may never be met: then the
    // Stand would come to nobody any more. So the pull-back takes the row off.
    private void appeared(AppearedStandsData list, @Nullable Participant by) {
        List<String> before = appearedRows;
        appearedRows = list.records();
        if (by == null) {
            return;
        }
        List<String> added = appearedRows.stream().filter(row -> !before.contains(row)).toList();
        if (!appearedRows.containsAll(before) || added.stream().anyMatch(row -> list.isNeverAgain(
                ResourceLocation.parse(row.substring(0, row.lastIndexOf('#')))))) {
            hole(by, "a Stand was taken off the list of those that have appeared, or is never to come again");
            return;
        }
        added.forEach(row -> appeared.put(row, by));
    }
}
