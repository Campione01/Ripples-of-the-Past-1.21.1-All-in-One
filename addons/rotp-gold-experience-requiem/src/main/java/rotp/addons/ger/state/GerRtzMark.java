package rotp.addons.ger.state;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.HistorySession;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.network.GerRtzPayloads;
import rotp.addons.ger.network.GerRtzPayloads.GhostPose;
import rotp.addons.ger.state.GerRtzTimeStopPolicy.InstanceKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One mark of Return to Zero: the core's session over its chunks, and what of its time that session cannot tell. */
final class GerRtzMark {
    /**
     * One creature that became another since.
     *
     * @param first      what it was before all of its changes
     * @param wasHostile whether that stood against the user as it changed
     */
    record Conversion(UUID first, boolean wasHostile) {}

    /**
     * What a dinosaur was made of since, where that was no being: one of the two.
     *
     * @param block   where it stood
     * @param carrier in whose hand it was
     */
    record MadeOf(@Nullable GlobalPos block, @Nullable UUID carrier) {}

    private final WholeWorldSession session;
    private final UUID owner;
    final CompoundTag ownerThen;
    private final ResourceKey<Level> dimension;
    private final long tick;
    private final long dayTime;
    private final BlockPos center;
    private final ChunkPos centerChunk;
    /** Where the user stood as it was set. */
    private final GhostPose userPlace;
    private final int chunkRadius;
    private final Set<InstanceKey> timeStopInstances;
    @Nullable private final GerRtzBeginning beginning;
    /** The way of each living being it follows. One that dies or leaves the level is followed no longer. */
    private final Map<UUID, GerRtzPath> paths = new HashMap<>();
    /** Died as the user's enemies. One that lives again since is judged as the living one it is. */
    private final Set<UUID> hostileDead = new HashSet<>();
    private final Set<UUID> friendlyDead = new HashSet<>();
    final Set<UUID> playerDrops = new HashSet<>();
    /** Creatures as they went out of memory with their chunk, and whether they were hostile then. */
    private final Map<UUID, Boolean> hostileAsTheyLeft = new HashMap<>();
    /** By what came of it. */
    private final Map<UUID, Conversion> conversions = new HashMap<>();
    private final Map<UUID, MadeOf> dinosaursMade = new HashMap<>();
    /** What they were made of has come out of them or gone in since. */
    private final Set<UUID> dinosaursRefilled = new HashSet<>();
    private static final int NOTED_AT_FIRST = 1_024;
    /** How many of all these it takes before the next look at who of them is still needed. */
    private int lookAgainAt = NOTED_AT_FIRST;
    /** The level somebody else's rewind has put the user in, out of the square; null for a user who is in it. */
    @Nullable private ResourceKey<Level> carriedInto;
    private boolean opened;
    private boolean usedUp;
    /** How long the user has held the key of the mark; -1 while they do not. */
    private int heldTicks = -1;

    GerRtzMark(
            WholeWorldSession session,
            ServerLevel level,
            ServerPlayer owner,
            int chunkRadius,
            Set<InstanceKey> timeStopInstances,
            @Nullable GerRtzBeginning beginning) {
        this.session = session;
        this.owner = owner.getUUID();
        ownerThen = GerRtzReturnForm.noteOwner(owner);
        dimension = level.dimension();
        tick = level.getGameTime();
        dayTime = level.getDayTime();
        center = owner.blockPosition();
        centerChunk = owner.chunkPosition();
        userPlace = GhostPose.of(owner);
        this.chunkRadius = chunkRadius;
        this.timeStopInstances =
                Set.copyOf(timeStopInstances);
        this.beginning = beginning;
        chooseWhomToFollow(level, owner);
        follow(level, tick);
    }

    /** Players first, then whoever is hostile by now, then the others, who may become so. */
    private void chooseWhomToFollow(ServerLevel level, ServerPlayer user) {
        List<LivingEntity> living = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof LivingEntity being
                    && being != user
                    && !(being instanceof StandEntity stand && stand.getUser() == user)
                    && GerRtzWhoStays.isCreature(being.getType())
                    && contains(being.blockPosition())) {
                living.add(being);
            }
        }
        living.sort(Comparator.comparingInt(being -> being instanceof Player ? 0
                : GerSides.isOpponent(user, being) ? 1 : 2));
        for (LivingEntity being : living.subList(0, Math.min(living.size(), GerRtzPayloads.MAX_TRAIL_ENTITIES))) {
            paths.put(being.getUUID(), new GerRtzPath(Vec3.atCenterOf(center)));
        }
    }

    boolean contains(BlockPos position) {
        return centerChunk.getChessboardDistance(new ChunkPos(position)) <= chunkRadius;
    }

    /** The chunks contains() takes, the level's full height. */
    AABB region(Level level) {
        return new AABB(
                (centerChunk.x - chunkRadius) * 16.0D,
                level.getMinBuildHeight(),
                (centerChunk.z - chunkRadius) * 16.0D,
                (centerChunk.x + chunkRadius + 1) * 16.0D,
                level.getMaxBuildHeight(),
                (centerChunk.z + chunkRadius + 1) * 16.0D);
    }

    // ---- where its user is

    private boolean isInside(ServerPlayer user) {
        return user.level().dimension().equals(dimension) && contains(user.blockPosition());
    }

    /**
     * Whether it goes on for its user where they are. Leaving the square ends it, but where somebody else's rewind has put
     * them, or leads them at this moment, is no leaving of theirs.
     */
    boolean standsFor(ServerPlayer user) {
        return isInside(user) || isLed(user)
                || isUserCarriedOut() && (user.level().dimension().equals(carriedInto) || user.level().dimension().equals(dimension));
    }

    private static boolean isLed(ServerPlayer user) {
        return GoldExperienceRequiemAddon.livingState(user).returnToZeroLeads();
    }

    /** Somebody else's rewind is over, and the user is where it has put them. */
    void userWasPut(ServerPlayer user) {
        carriedInto = isInside(user) ? null : user.level().dimension();
    }

    /** At every tick: whoever is in the square again has come back by themselves, unless another's show leads them through it. */
    void lookForUser(ServerPlayer user) {
        if (carriedInto != null && isInside(user) && !isLed(user)) {
            carriedInto = null;
        }
    }

    /** Then a zero puts them back too, to {@link #userPlace()}. */
    boolean isUserCarriedOut() {
        return carriedInto != null;
    }

    GhostPose userPlace() {
        return userPlace;
    }

    /** The game time a zero goes back to: the core's own, which can be a tick later than the press. */
    long rewindPoint() {
        long taken = session.markGameTime();
        return taken >= 0L ? taken : tick;
    }

    // ---- what happened since

    /**
     * Whoever dies, changes or goes out of memory anywhere in the level is noted, for nobody knows then whether the core
     * has them too. From time to time those it does not have are let go of: else a mark that stands for hours would keep
     * every creature of a farm.
     */
    private void letGoOfStrangers() {
        if (noted() < lookAgainAt) {
            return;
        }
        Set<UUID> known = new HashSet<>();
        session.beings().forEach(being -> known.add(being.id()));
        conversions.values().removeIf(conversion -> !known.contains(conversion.first()));
        known.addAll(conversions.keySet());
        hostileDead.retainAll(known);
        friendlyDead.retainAll(known);
        hostileAsTheyLeft.keySet().retainAll(known);
        playerDrops.retainAll(known);
        dinosaursMade.keySet().retainAll(known);
        dinosaursRefilled.retainAll(known);
        lookAgainAt = Math.max(NOTED_AT_FIRST, 2 * noted());
    }

    private int noted() {
        return hostileDead.size() + friendlyDead.size() + hostileAsTheyLeft.size() + conversions.size() + playerDrops.size()
                + dinosaursMade.size() + dinosaursRefilled.size();
    }

    void died(UUID uuid, boolean hostile) {
        letGoOfStrangers();
        if (!hostile) {
            friendlyDead.add(uuid);
            hostileDead.remove(uuid);
            return;
        }
        friendlyDead.remove(uuid);
        hostileDead.add(uuid);
        Conversion conversion = conversions.get(uuid);
        if (conversion != null && conversion.wasHostile()) {
            hostileDead.add(conversion.first());
        }
    }

    boolean diedHostile(UUID uuid) {
        return hostileDead.contains(uuid);
    }

    boolean diedFriendly(UUID uuid) {
        return friendlyDead.contains(uuid);
    }

    void wentOutOfMemory(UUID uuid, boolean hostile) {
        letGoOfStrangers();
        hostileAsTheyLeft.put(uuid, hostile);
    }

    /** Null for a thing, and for a creature nobody saw leave. */
    @Nullable
    Boolean hostileAsItLeft(UUID uuid) {
        return hostileAsTheyLeft.get(uuid);
    }

    /** Whoever is again what they were at first has not changed. What came between may still be there, as a dinosaur that poses. */
    void converted(UUID before, UUID after, boolean wasHostile) {
        letGoOfStrangers();
        Conversion earlier = conversions.get(before);
        Conversion conversion = earlier != null ? earlier : new Conversion(before, wasHostile);
        if (conversion.first().equals(after)) {
            conversions.remove(after);
        }
        else {
            conversions.put(after, conversion);
        }
    }

    Map<UUID, Conversion> conversions() {
        return conversions;
    }

    /** What it takes in again after a pose is not what it was made of. */
    void dinosaurMade(UUID dinosaur, MadeOf of) {
        letGoOfStrangers();
        dinosaursMade.putIfAbsent(dinosaur, of);
    }

    Map<UUID, MadeOf> dinosaursMade() {
        return dinosaursMade;
    }

    void dinosaurRefilled(UUID dinosaur) {
        letGoOfStrangers();
        dinosaursRefilled.add(dinosaur);
    }

    Set<UUID> dinosaursRefilled() {
        return dinosaursRefilled;
    }

    /** At every tick. While somebody is outside the square their way has a gap. */
    void follow(ServerLevel level, long now) {
        long since = now - tick;
        if (since % GerRtzPath.FIRST_SPACING_TICKS != 0L) {
            return;
        }
        paths.entrySet().removeIf(entry -> {
            if (!(level.getEntity(entry.getKey()) instanceof LivingEntity being) || !being.isAlive()) {
                return true;
            }
            if (contains(being.blockPosition())) {
                entry.getValue().note(being, since);
            }
            return false;
        });
    }

    /**
     * The ways back of the user's opponents who stand in the square now, before the rewind moves them. Who rides or is
     * ridden has none.
     */
    Map<UUID, List<GhostPose>> waysBack(ServerLevel level, ServerPlayer user) {
        long since = level.getGameTime() - tick;
        Map<UUID, List<GhostPose>> ways = new HashMap<>();
        paths.forEach((uuid, path) -> {
            if (level.getEntity(uuid) instanceof LivingEntity being && being.isAlive()
                    && !being.isPassenger() && !being.isVehicle()
                    && contains(being.blockPosition()) && GerSides.isOpponent(user, being)) {
                ways.put(uuid, path.back(being, since));
            }
        });
        return ways;
    }

    // ---- the key that sets another or wipes it

    void hold() {
        heldTicks = 0;
    }

    /** @return whether it was held until now */
    boolean letGo() {
        boolean held = heldTicks >= 0;
        heldTicks = -1;
        return held;
    }

    /** One tick more of the hold, if there is one. */
    boolean heldFor(int ticks) {
        return heldTicks >= 0 && ++heldTicks >= ticks;
    }

    // ---- the zero

    /** The world has gone back to it: whatever fails from here on, it is over. */
    void useUp() {
        usedUp = true;
    }

    boolean isUsedUp() {
        return usedUp;
    }

    // ---- the core's session

    WholeWorldSession session() {
        return session;
    }

    /** Whether the core has taken its sample: before, there was nothing to go back to yet. */
    boolean opened() {
        opened |= session.state() == HistorySession.State.OPEN;
        return opened;
    }

    /** For what it came by itself; null if its user has set it. */
    @Nullable
    GerRtzBeginning beginning() {
        return beginning;
    }

    UUID owner() {
        return owner;
    }

    /** Null once they are gone. A body that the player list does not hold is one all the same. */
    @Nullable
    ServerPlayer ownerIn(ServerLevel level) {
        ServerPlayer listed = level.getServer().getPlayerList().getPlayer(owner);
        return listed != null ? listed
                : level.getEntity(owner) instanceof ServerPlayer present ? present : null;
    }

    ResourceKey<Level> dimension() {
        return dimension;
    }

    /** The level's game time as it was set. */
    long tick() {
        return tick;
    }

    long dayTime() {
        return dayTime;
    }

    BlockPos center() {
        return center;
    }

    ChunkPos centerChunk() {
        return centerChunk;
    }

    int centerChunkX() {
        return centerChunk.x;
    }

    int centerChunkZ() {
        return centerChunk.z;
    }

    int chunkRadius() {
        return chunkRadius;
    }

    Set<InstanceKey> timeStopInstances() {
        return timeStopInstances;
    }
}
