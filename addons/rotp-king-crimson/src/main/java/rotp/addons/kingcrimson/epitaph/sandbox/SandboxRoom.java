package rotp.addons.kingcrimson.epitaph.sandbox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.epitaph.human.EpitaphPlayerPhantom;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.pathfinder.PathTypeCache;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.addons.kingcrimson.epitaph.record.EpitaphRecord;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.view.PhantomTracker;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.ActionReplayState;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The phantoms of one prediction, and what is theirs alone: the blocks they changed, their random streams, their
 * path cache, their clock. The phantoms stand in the real level without being registered in it; while the room is
 * entered, lookups made in the level answer from here.
 */
public final class SandboxRoom {
    /** One phantom and what the room keeps about it. */
    public static final class Phantom {
        public final Entity entity;
        public final ActorKey key;
        public final ActorKey owner;
        public final boolean child;
        public final EntityTrack track;
        /** The game's own bookkeeping of what a client was told of it: what changed in a tick is asked of it. */
        public final PhantomTracker tracker;
        /** The saved data it began with: its body's at the press, or that of its spawn. Null where nobody asks for it. */
        @Nullable
        final CompoundTag began;
        boolean ended;
        /** Not shown to the one who foresees, whatever its owner: the loot of a death that will not happen. */
        boolean unseen;
        boolean atEdge;
        boolean dying;
        boolean faulted;
        /** What it holds, wears and keeps, or is as an item; null for one that can have nothing. */
        @Nullable
        ItemWatch items;
        /** The items it has laid down in the tick being lived. */
        final List<ItemWatch.Laid> laid = new ArrayList<>();
        @Nullable
        Entity vehicle;
        /** Per action slot: the generation the room last saw there, and whether it then held an action. */
        final long[] actionGenerations = new long[2];
        final boolean[] acting = new boolean[2];
        final ActionReplayState[] takenOver = new ActionReplayState[2];
        /** Per action slot: the phase the room last saw there. */
        final ActionPhase[] phases = new ActionPhase[2];
        /** What its Stand power waited for when the room last looked, and the tick of that look. */
        @Nullable
        List<PhantomActions.Wait> waits;
        int waitsAt;
        /** Something happened in the tick being lived by which a wait of its power may have risen. */
        boolean waitsDue;
        /** The tick from which it has held an item in use (a bow drawn), -1 while it holds none. */
        int usingSince = -1;

        private Phantom(Entity entity, ActorKey owner, boolean child, EntityTrack track, @Nullable CompoundTag began,
                PhantomTracker tracker) {
            this.entity = entity;
            this.tracker = tracker;
            this.key = ActorKey.of(entity);
            this.owner = owner;
            this.child = child;
            this.track = track;
            this.began = began;
        }

        public boolean ended() {
            return ended;
        }

        /** By slot: what this copy took over from its body at the press, null where it took nothing. */
        public ActionReplayState[] takenOver() {
            return takenOver;
        }
    }

    /** What a beat of the script came to in the room: the tick it was lived at, and the op it made on the phantom of the caster. */
    public record Fated(FatedBeat beat, int tick, RecordedOp op) {}

    /** What went wrong in a room, counted for the summary line of its prediction. */
    public static final class Counts {
        public int phantomFaults;
        public int notCopied;
        public int notShown;
        /** Packets room code sent straight to a real player (the core finds the tracker of a body by the int id): dropped. */
        public int dropped;
    }

    private final Counts counts = new Counts();
    private final ServerLevel level;
    private final EpitaphRecord record;
    private final int maxChildren;
    private final PhantomUuidRemap uuids = new PhantomUuidRemap();
    private final Map<Integer, Phantom> byId = new LinkedHashMap<>();
    private final Map<UUID, Phantom> byUuid = new HashMap<>();
    private final List<ServerPlayer> humans = new ArrayList<>();
    private final List<Entity> making = new ArrayList<>();
    /** Roots whose part of the future is no longer shown: they, and what they make from now on. */
    private final Set<Integer> hidden = new HashSet<>();
    /** Roots whose Stand is taken over by no copy, though they will be held to the record. */
    private final Set<Integer> leftOut = new HashSet<>();
    private final SandboxOverlay overlay = new SandboxOverlay();
    private final SandboxEntityGetter getter = new SandboxEntityGetter(this);
    private final PathTypeCache pathTypes = new PathTypeCache();
    private final Map<ResourceLocation, RandomSource> sequences = new HashMap<>();
    private final Long2ObjectOpenHashMap<LevelChunk> edgeChunks = new Long2ObjectOpenHashMap<>();
    private final long gameTime;
    private final long dayTime;
    @Nullable
    private RandomState random;
    @Nullable
    private RandomState realRandom;
    /** A shot made by a player is at the one whose eye it passes within this distance, in so many ticks of its flight. */
    private static final double NEAR_PASS = 2.0D;
    private static final int IN_FLIGHT_TICKS = 40;
    private int tick;
    @Nullable
    private List<Entity> live;
    private ActorKey clipCaster = ActorKey.NONE;
    private List<FatedBeat> script = List.of();
    private ActorKey scriptSubject = ActorKey.NONE;
    private final List<Fated> fated = new ArrayList<>();
    private boolean stepping;
    private int children;
    private int muted;
    private int silenced;
    private int exploding;
    @Nullable
    private SandboxView view;
    // While the drops of a dying phantom are gathered: what is added is its loot, not a spawn of its own.
    @Nullable
    private List<Entity> deathLoot;

    public SandboxRoom(ServerLevel level, EpitaphRecord record, int maxChildren) {
        this.level = level;
        this.record = record;
        this.maxChildren = maxChildren;
        this.gameTime = level.getGameTime();
        this.dayTime = level.getDayTime();
        this.random = RandomState.of(level.random);
    }

    public ServerLevel level() {
        return level;
    }

    public EpitaphRecord record() {
        return record;
    }

    public PhantomUuidRemap uuids() {
        return uuids;
    }

    public Counts counts() {
        return counts;
    }

    /** From now on whoever foresees is shown what the phantoms do. */
    public void watch(SandboxView eyes) {
        view = eyes;
    }

    @Nullable
    public SandboxView view() {
        return view;
    }

    /** Whether this phantom is shown to the one who foresees. */
    public boolean shows(@Nullable Entity phantom) {
        Phantom info = info(phantom);
        return view != null && info != null && !hides(info) && view.shows(phantom);
    }

    private boolean hides(Phantom phantom) {
        return phantom.unseen || hidden.contains(phantom.owner.id());
    }

    /** From now on this root and whatever it makes are not shown; the room lives on with them. */
    public void hide(ActorKey root) {
        hidden.add(root.id());
    }

    /** What the Stand of this root is in the middle of at the press is taken over by no copy. */
    public void leaveOut(ActorKey root) {
        leftOut.add(root.id());
    }

    boolean leavesOut(ActorKey root) {
        return leftOut.contains(root.id());
    }

    /** Whether what this phantom does is no longer shown. */
    public boolean hides(@Nullable Entity phantom) {
        Phantom info = info(phantom);
        return info != null && hides(info);
    }

    /** This one phantom is not shown any more. */
    public void unsee(ActorKey key) {
        Phantom phantom = byId.get(key.id());
        if (phantom != null) {
            phantom.unseen = true;
        }
    }

    /** A packet for the eyes the room is lived for, of the tick the room is working on: something the acting phantom did. */
    public void show(Packet<?> packet) {
        showOf(EpitaphSandbox.actor(), packet, 0);
    }

    /** A packet that tells of this phantom, for a tick that is this many ticks ahead of the one being worked on. */
    public void showOf(@Nullable Entity about, Packet<?> packet, int ticksFromNow) {
        if (view == null || silenced > 0) {
            return;
        }
        Phantom info = info(about);
        if (info == null || !hides(info)) {
            view.show(workingTick() + ticksFromNow, info != null ? info.key.id() : -1, packet);
        }
    }

    /** While silenced, what room code would send is neither recorded nor shown. */
    void silence() {
        silenced++;
    }

    void unsilence() {
        silenced--;
    }

    /** How many ticks of the future the room has lived. */
    public int tick() {
        return tick;
    }

    /** The tick whose ops are being made: the one a step is working on, else the last one lived. */
    public int workingTick() {
        return stepping ? tick + 1 : tick;
    }

    void beginStep() {
        stepping = true;
    }

    void endStep() {
        stepping = false;
        tick++;
    }

    public long gameTime() {
        return gameTime + workingTick();
    }

    public long dayTime() {
        return dayTime + workingTick();
    }

    public SandboxOverlay overlay() {
        return overlay;
    }

    public PathTypeCache pathTypes() {
        return pathTypes;
    }

    public LevelEntityGetter<Entity> getter() {
        return getter;
    }

    /** The human phantoms: the players of the level, as room code sees them. */
    public List<ServerPlayer> players() {
        return humans;
    }

    @Nullable
    public Entity phantom(int id) {
        Phantom phantom = byId.get(id);
        return phantom != null && !phantom.ended ? phantom.entity : null;
    }

    @Nullable
    public Entity phantom(UUID uuid) {
        Phantom phantom = byUuid.get(uuid);
        return phantom != null && !phantom.ended ? phantom.entity : null;
    }

    @Nullable
    public Phantom info(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        Phantom phantom = byId.get(entity.getId());
        return phantom != null && phantom.entity == entity ? phantom : null;
    }

    @Nullable
    public Phantom info(ActorKey key) {
        return byId.get(key.id());
    }

    /** A copy being made for this room, not yet in it: simulated (EpitaphSessions.simulates), and nothing else. */
    void making(Entity copy) {
        making.add(copy);
    }

    void made(Entity copy) {
        making.removeIf(each -> each == copy);
    }

    /** Whether this very object is a phantom of the room or a copy being made for it. */
    public boolean makes(@Nullable Entity entity) {
        if (owns(entity)) {
            return true;
        }
        for (Entity each : making) {
            if (each == entity) {
                return true;
            }
        }
        return false;
    }

    /** Whether this very object is a phantom of the room. A body has its phantom's id and is not. */
    public boolean owns(@Nullable Entity entity) {
        return info(entity) != null;
    }

    /**
     * Whether room code has reached something real: an entity that is in the level and is no phantom of the room. What
     * room code has just made and not yet added (a Stand its user is summoning, a child before it is taken in) is neither.
     */
    public boolean isReal(@Nullable Entity entity) {
        return entity != null && !owns(entity) && entity.isAddedToLevel();
    }

    public List<Phantom> all() {
        return new ArrayList<>(byId.values());
    }

    /** The phantoms that are still in the room. */
    public List<Entity> phantoms() {
        // asked by every human's eyes and goals each tick: made again only when a phantom came or went (EP3-15)
        List<Entity> present = live;
        if (present == null) {
            present = new ArrayList<>(byId.size());
            for (Phantom phantom : byId.values()) {
                if (!phantom.ended) {
                    present.add(phantom.entity);
                }
            }
            present = java.util.Collections.unmodifiableList(present);
            live = present;
        }
        return present;
    }

    /**
     * Puts a root phantom in the room; its track starts at the press with the state it was copied in.
     *
     * @param began the saved data of its body at the press; null for one that takes no end state from its phantom
     */
    public Phantom addRoot(Entity phantom, ActorKey owner, @Nullable CompoundTag began) {
        return add(phantom, owner, false, began);
    }

    private Phantom add(Entity entity, ActorKey owner, boolean child, @Nullable CompoundTag began) {
        ActorKey key = ActorKey.of(entity);
        PhantomIdentity.mark(entity);
        EntityTrack track = record.open(key, owner.isNone() ? key : owner, child ? workingTick() : 0, child);
        Phantom phantom = new Phantom(entity, owner.isNone() ? key : owner, child, track, began,
                new PhantomTracker(level, entity));
        byId.put(key.id(), phantom);
        byUuid.put(entity.getUUID(), phantom);
        live = null;
        if (entity instanceof ServerPlayer human) {
            humans.add(human);
        }
        return phantom;
    }

    /**
     * An entity that room code adds to the level: it is not added. It becomes a child of the room, with the id its
     * constructor drew, and is recorded to be spawned for real at this tick. Past the cap of children, or for a type
     * that is not predicted, it is recorded and not simulated.
     */
    public boolean adopt(Entity child) {
        if (child.isRemoved() || owns(child)) {
            return false;
        }
        if (deathLoot != null) {
            deathLoot.add(child);
            return true;
        }
        Entity actor = EpitaphSandbox.actor();
        Phantom maker = info(actor);
        boolean free = child instanceof ItemEntity || child instanceof ExperienceOrb;
        boolean simulated = children < maxChildren && !SandboxGuards.denied(child.getType());
        CompoundTag began = null;
        if (child instanceof StandEntity stand) {
            record(new RecordedOp.StandSummon(ActorKey.of(actor), ActorKey.of(child), ActorKey.of(stand.getUser()),
                    stand.isArmsOnlyMode(), stand.showArm(InteractionHand.MAIN_HAND), stand.showArm(InteractionHand.OFF_HAND)));
        } else {
            began = child.saveWithoutId(new CompoundTag());
            record(new RecordedOp.Spawn(ActorKey.of(actor), ActorKey.of(child), child.getType(), began, free || !simulated));
            noteShot(child);
        }
        if (child instanceof ItemEntity item && maker != null && !muted()) {
            maker.laid.add(new ItemWatch.Laid(ActorKey.of(child), item.getItem().copy()));
        }
        if (simulated) {
            children++;
            Phantom born = add(child, maker != null ? maker.owner : ActorKey.NONE, true, began);
            child.onAddedToLevel();
            SandboxDriver.pair(this, born);
            SandboxDriver.joinQuietly(this, child);
        }
        return true;
    }

    /** A phantom is about to press an ability: after the tick its power is looked at for what the press set. */
    public void notePress(Entity presser) {
        Phantom phantom = info(presser);
        if (phantom != null && presser instanceof LivingEntity living) {
            if (phantom.waits == null) {
                phantom.waits = PhantomActions.cooldowns(living);
                phantom.waitsAt = workingTick() - 1;
            }
            phantom.waitsDue = true;
        }
    }

    /** A phantom made by the room itself for the loot of a death: in the room, with no spawn of its own. */
    Phantom addLoot(Entity loot, ActorKey owner) {
        children++;
        Phantom phantom = add(loot, owner, true, null);
        phantom.items = ItemWatch.of(loot);
        // What a hidden phantom kills will not die of it for real: its loot is not shown.
        phantom.unseen = hides(EpitaphSandbox.actor());
        loot.onAddedToLevel();
        SandboxDriver.pair(this, phantom);
        return phantom;
    }

    void beginDeathLoot() {
        deathLoot = new ArrayList<>();
    }

    List<Entity> endDeathLoot() {
        List<Entity> loot = deathLoot != null ? deathLoot : List.of();
        deathLoot = null;
        return loot;
    }

    void end(Phantom phantom) {
        phantom.ended = true;
        live = null;
        if (phantom.entity instanceof ServerPlayer human) {
            humans.remove(human);
        }
    }

    public void record(RecordedOp op) {
        if (muted == 0) {
            record.add(workingTick(), op);
        }
    }

    /**
     * A room of the manga form, for this caster: attacks made at its players and what the phantom of the caster sees are
     * noted for the choice of a clip. A room of the full form notes neither, and its record is what it was.
     */
    public void clipFormFor(ActorKey caster) {
        clipCaster = caster;
    }

    public boolean clipForm() {
        return !clipCaster.isNone();
    }

    /** The one who foresees, in a room of the manga form; nobody in a room of the full form. */
    public ActorKey clipCaster() {
        return clipCaster;
    }

    /**
     * The nodes of a fate that name the one who foresees, to be brought about on his phantom at their ticks. Set before the
     * room is lived; a room with a script lives on to the end of its foresight though nobody is left in it.
     */
    public void script(ActorKey subject, List<FatedBeat> beats) {
        scriptSubject = subject;
        script = List.copyOf(beats);
    }

    public List<FatedBeat> script() {
        return script;
    }

    /** Whose phantom the beats of the script are lived on; nobody for a room with none. */
    public ActorKey scriptSubject() {
        return scriptSubject;
    }

    /** The beats that come due in the tick being worked on. */
    List<FatedBeat> beatsDue() {
        if (script.isEmpty()) {
            return List.of();
        }
        int now = workingTick();
        return script.stream().filter(beat -> beat.at() == now).toList();
    }

    /** A beat came to something on the phantom of the caster, in the tick being worked on. */
    void fated(FatedBeat beat, RecordedOp op) {
        fated.add(new Fated(beat, workingTick(), op));
    }

    /** What the beats of the script came to, in the order they were lived; a beat that did nothing to him is not here. */
    public List<Fated> fated() {
        return List.copyOf(fated);
    }

    // A shot or a cast made at a player: an attack, whether or not it finds him.
    private void noteShot(Entity child) {
        if (clipCaster.isNone()) {
            return;
        }
        if (child instanceof Projectile shot) {
            Entity owner = shot.getOwner();
            LivingEntity aimed = targetOf(owner);
            attack(owner, child, aimed != null ? aimed : nearestInFlight(shot), RecordedOp.AttackKind.PROJECTILE);
        } else if (child instanceof TraceableEntity cast) {
            attack(cast.getOwner(), child, targetOf(cast.getOwner()), RecordedOp.AttackKind.AREA);
        }
    }

    // The player phantom whose eye a shot passes nearest in its first two seconds of flight, within two blocks.
    @Nullable
    private Entity nearestInFlight(Projectile shot) {
        Entity nearest = null;
        double best = NEAR_PASS * NEAR_PASS;
        for (ServerPlayer human : humans) {
            if (human == shot.getOwner()) {
                continue;
            }
            Vec3 at = shot.position();
            Vec3 speed = shot.getDeltaMovement();
            Vec3 eye = human.getEyePosition();
            for (int flight = 0; flight < IN_FLIGHT_TICKS; flight++) {
                double near = at.distanceToSqr(eye);
                if (near < best) {
                    best = near;
                    nearest = human;
                }
                at = at.add(speed);
                speed = speed.scale(0.99D).subtract(0.0D, shot.getGravity(), 0.0D);
            }
        }
        return nearest;
    }

    /**
     * Whom an entity of a room fights: the target of a creature, else the one its brain attacks; the foe of a human
     * phantom's mind; for a Stand, whom its user fights.
     */
    @Nullable
    public static LivingEntity targetOf(@Nullable Entity entity) {
        if (entity instanceof StandEntity stand) {
            entity = stand.getUser();
        }
        if (entity instanceof EpitaphPlayerPhantom human) {
            return human.mind() != null ? human.mind().getTarget() : null;
        }
        if (entity instanceof Mob mob) {
            if (mob.getTarget() != null) {
                return mob.getTarget();
            }
            return mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                    ? mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) : null;
        }
        return null;
    }

    /** An attack made at a player phantom (R5 of the redesign): noted in a room of the manga form only. */
    public void attack(@Nullable Entity attacker, @Nullable Entity attack, @Nullable Entity aimedAt, RecordedOp.AttackKind kind) {
        attack(attacker, attack, aimedAt, kind, -1);
    }

    /** A Stand's move, by the action slot whose PERFORM phase it is. */
    public void attack(@Nullable Entity attacker, @Nullable Entity attack, @Nullable Entity aimedAt, RecordedOp.AttackKind kind,
            int slot) {
        if (clipCaster.isNone() || attacker == null || !(aimedAt instanceof ServerPlayer) || !owns(aimedAt) || attacker == aimedAt) {
            return;
        }
        Entity at = attack != null ? attack : attacker;
        Phantom drawer = info(attacker);
        int draw = kind == RecordedOp.AttackKind.PROJECTILE && drawer != null && drawer.usingSince >= 0
                ? workingTick() - drawer.usingSince : 0;
        record(new RecordedOp.Attack(EpitaphSandbox.actorKey(), ActorKey.of(attacker), ActorKey.of(attack), ActorKey.of(aimedAt),
                kind, at.getX(), at.getY(), at.getZ(), draw, slot));
    }

    /** While muted, what room code does to the world is absorbed without a record: it will not happen again for real. */
    public void mute() {
        muted++;
    }

    public void unmute() {
        muted--;
    }

    public boolean muted() {
        return muted > 0;
    }

    /** A random sequence of the room in place of a saved one of the world, which is not to be drawn from. */
    public RandomSource sequence(ResourceLocation id) {
        return sequences.computeIfAbsent(id, key -> RandomSource.create(gameTime * 31L + key.hashCode()));
    }

    /** The chunk room code gets where none is loaded: empty, never stored. The acting phantom stops there. */
    public LevelChunk edgeChunk(int x, int z) {
        Phantom acting = info(EpitaphSandbox.actor());
        if (acting != null) {
            acting.atEdge = true;
        }
        return edgeChunks.computeIfAbsent(ChunkPos.asLong(x, z), key -> new EmptyLevelChunk(level, new ChunkPos(x, z),
                level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS)));
    }

    void onEnter() {
        if (random != null) {
            realRandom = RandomState.of(level.random);
            random.writeTo(level.random);
        }
    }

    void onExit() {
        if (random != null && realRandom != null) {
            random = RandomState.of(level.random);
            realRandom.writeTo(level.random);
            realRandom = null;
        }
    }

    void beginExplosion() {
        exploding++;
    }

    void endExplosion() {
        exploding--;
    }

    /** An explosion of the room is at work: the game event of the blast is the real one's to post. */
    public boolean exploding() {
        return exploding > 0;
    }

    /** A block write of room code: the new state goes into the overlay, and the write is recorded. */
    public boolean setBlock(BlockPos pos, BlockState state, int flags) {
        if (level.isOutsideBuildHeight(pos)) {
            return false;
        }
        BlockState old = level.getBlockState(pos);
        if (old == state) {
            return false;
        }
        BlockPos at = pos.immutable();
        overlay.put(at, state);
        record(new RecordedOp.SetBlock(EpitaphSandbox.actorKey(), at, state, flags, old));
        return true;
    }

    /** A block destroyed by room code, taken whole: its effect, its drops and its game event are the real one's. */
    public boolean destroyBlock(BlockPos pos, boolean drop) {
        BlockState old = level.getBlockState(pos);
        if (old.isAir()) {
            return false;
        }
        BlockPos at = pos.immutable();
        overlay.put(at, old.getFluidState().createLegacyBlock());
        record(new RecordedOp.DestroyBlock(EpitaphSandbox.actorKey(), at, drop, old));
        return true;
    }
}
