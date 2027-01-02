package rotp.addons.oasis.ground;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.building.SunkenBuildings;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.network.HeldToPayload;
import rotp.addons.oasis.network.SunkenPayload;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.subsystems.timestop.TimeStopState;

/** Everybody the ground has taken in, and the ground that is soft. Server only; every end leads through {@link Surfacing}. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public final class SunkenBodies {
    private static final AttributeModifier SUNK_WALK_MODIFIER = new AttributeModifier(OasisAddon.id("sunk_walk"), OasisSpec.SUNK_WALK_SHARE - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final AttributeModifier SUNK_JUMP_MODIFIER = new AttributeModifier(
            OasisAddon.id("sunk_jump"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    /** A body on its way up that is not out by then is put out. */
    private static final int RISING_LIMIT_TICKS = 30;
    private static final double OUT_BLOCKS = 0.02;

    private static final Map<ServerLevel, Place> PLACES = new HashMap<>();
    // Read for every block a body meets, so it is no map.
    private static volatile boolean busy;

    private static final class Place {
        final List<SoftField> fields = new ArrayList<>();
        final List<Sunken> bodies = new ArrayList<>();
    }

    private SunkenBodies() {}

    /** The first question of the collision hook on a server. */
    public static boolean isBusy() {
        return busy;
    }

    private static Place place(ServerLevel level) {
        busy = true;
        return PLACES.computeIfAbsent(level, key -> new Place());
    }

    /** Makes the ground round a wearer soft for as long as the supplier says so. */
    public static void softenRound(OasisControllerEntity stand, LivingEntity wearer, BooleanSupplier lasts) {
        ServerLevel level = (ServerLevel) wearer.level();
        HardLand land = new HardLand();
        if (wearer instanceof ServerPlayer player) {
            land.ask(player);
        }
        Sunken own = new Sunken(wearer);
        own.way = Sunken.Way.DIVER;
        own.land = land;
        // He may be deep in his domain.
        Sunken before = Sunken.find(wearer);
        own.lastFree = before != null && before.isInside() && before.lastFree != null ? before.lastFree : wearer.position();
        enter(own);
        place(level).fields.add(SoftField.ball(stand, wearer, land, wearer::position, OasisSpec.SOFT_RADIUS_BLOCKS, lasts));
    }

    /**
     * Makes the ground of a domain soft for as long as the supplier says so.
     *
     * @param middle as {@link Domain#middleUnder} gives it
     */
    public static Domain softenSquare(OasisControllerEntity stand, LivingEntity wearer, BlockPos middle, Predicate<Domain> lasts) {
        Domain domain = new Domain(stand, wearer, middle);
        place(domain.level()).fields.add(SoftField.square(domain, () -> lasts.test(domain)));
        return domain;
    }

    /** Makes the liquefied blocks this wearer has laid in his world soft while he wears the suit. Does nothing if they are. */
    public static void softenLaid(OasisControllerEntity stand, LivingEntity wearer) {
        ServerLevel level = (ServerLevel) wearer.level();
        UUID maker = wearer.getUUID();
        if (!SoftBlocks.hasAny(level, maker) || PLACES.get(level) instanceof Place place
                && place.fields.stream().anyMatch(field -> field.stand == stand && field.isLaidBlocks() && field.lasts(level))) {
            return;
        }
        place(level).fields.add(SoftField.laidBlocks(stand, wearer, () -> stand.isWorn() && SoftBlocks.hasAny(level, maker)));
    }

    /** Whether some ground is soft where a thing lies, or lay before it went down. */
    static boolean isSoftAt(ServerLevel level, AABB thing, double touchBlocks) {
        return PLACES.get(level) instanceof Place place && place.fields.stream().anyMatch(field -> field.lasts(level)
                && field.holds(thing, SoftField.RIM_BLOCKS)
                && SoftGround.touches(level, thing.expandTowards(0, -touchBlocks, 0), field.land));
    }

    /**
     * Leaves soft ground at a place, for whoever stands there.
     *
     * @return the land in it that stays hard
     */
    public static HardLand softenPlace(OasisControllerEntity stand, LivingEntity wearer, Vec3 middle, double radius, BooleanSupplier lasts) {
        HardLand land = new HardLand();
        if (wearer instanceof ServerPlayer player) {
            land.ask(player);
        }
        Supplier<Vec3> center = () -> middle;
        place((ServerLevel) wearer.level()).fields.add(SoftField.ball(stand, wearer, land, center, radius, lasts));
        return land;
    }

    static void sink(LivingEntity body, SoftField field) {
        Sunken sunken = new Sunken(body);
        sunken.land = field.land;
        sunken.limit = field.depthFor(body);
        sunken.by = field.wearer;
        sunken.lastFree = body.position();
        enter(sunken);
        if (sunken.limit != Sunken.Depth.OWN_SIDE) {
            body.level().playSound(null, body.getX(), body.getY(), body.getZ(), OasisAddon.SINK.get(), body.getSoundSource(), 0.6F, 1);
        }
    }

    private static void enter(Sunken sunken) {
        LivingEntity body = sunken.body;
        Sunken before = Sunken.find(body);
        Place place = place((ServerLevel) body.level());
        place.bodies.remove(before);
        if (sunken.way != Sunken.Way.WAIST) {
            slow(body, false);
        }
        holdJump(sunken);
        body.setData(OasisAddon.SUNKEN, sunken);
        place.bodies.add(sunken);
        tellOwnClient(sunken);
    }

    // A creature that goes anywhere jumps as soon as its feet are lower than their block, and would never sink. A player
    // climbs out by holding the key.
    private static void holdJump(Sunken sunken) {
        modify(sunken.body, Attributes.JUMP_STRENGTH, SUNK_JUMP_MODIFIER, sunken.way != Sunken.Way.DIVER
                && !(sunken.body instanceof Player) && (sunken.way == Sunken.Way.HELD || sunken.limit != Sunken.Depth.OWN_SIDE));
    }

    private static void tellOwnClient(Sunken sunken) {
        if (sunken.body instanceof ServerPlayer player && player.connection != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new SunkenPayload(sunken.way, sunken.down, sunken.limit));
            tellLand(sunken);
        }
    }

    // Without it a player would wade into land that stays hard, and the server would put him back at each step.
    private static void tellLand(Sunken sunken) {
        if (sunken.body instanceof ServerPlayer player && player.connection != null && !player.hasDisconnected()
                && (sunken.toldLand != sunken.land || sunken.toldChanges != sunken.land.changes())) {
            sunken.toldLand = sunken.land;
            sunken.toldChanges = sunken.land.changes();
            PacketDistributor.sendToPlayer(player, sunken.land.payload());
        }
    }

    /** Whether some ground is soft under a wearer who carries it with him. */
    public static boolean carriesSoftGround(LivingEntity wearer) {
        Sunken sunken = Sunken.find(wearer);
        return sunken != null && sunken.way == Sunken.Way.DIVER && !sunken.inDomain;
    }

    // Over his own domain a wearer dives by sneaking, as in the round he carries, unless somebody's hand has him.
    private static void letDive(SoftField field) {
        LivingEntity wearer = field.wearer;
        Sunken before = Sunken.find(wearer);
        if (field.domain == null || before != null && before.way != Sunken.Way.WAIST || !wearer.isAlive() || wearer.isSpectator()
                || !field.carriesWearer()) {
            return;
        }
        Sunken own = new Sunken(wearer);
        own.way = Sunken.Way.DIVER;
        own.inDomain = true;
        own.land = field.land;
        own.lastFree = before != null && before.lastFree != null ? before.lastFree : wearer.position();
        enter(own);
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        Place place = busy && event.getLevel() instanceof ServerLevel level ? PLACES.get(level) : null;
        if (place == null) {
            return;
        }
        ServerLevel level = (ServerLevel) event.getLevel();
        place.fields.removeIf(field -> !field.lasts(level));
        for (SoftField field : List.copyOf(place.fields)) {
            letDive(field);
            field.look(level);
        }
        for (Sunken sunken : List.copyOf(place.bodies)) {
            if (!TimeStopState.shouldFreezeOnServer(sunken.body)) {
                tick(level, place, sunken);
            }
        }
        if (place.fields.isEmpty() && place.bodies.isEmpty()) {
            PLACES.remove(level);
            busy = !PLACES.isEmpty();
        }
    }

    private static void tick(ServerLevel level, Place place, Sunken sunken) {
        LivingEntity body = sunken.body;
        Sunken now = Sunken.find(body);
        if (body.isRemoved() || body.level() != level) {
            place.bodies.remove(sunken);
            if (now == null) {
                loosen(body);
            }
            return;
        }
        if (now != sunken) {
            place.bodies.remove(sunken);
            if (now == null) {
                // Whoever took the mark off, a rewind or a command, did not tell the ground.
                loosen(body);
                Surfacing.bringUp(body);
                tellOut(body);
            }
            else {
                adopt(level, body);
            }
            return;
        }
        switch (sunken.way) {
            case DIVER -> tickDiver(place, sunken);
            case WAIST -> tickWaist(place, sunken);
            case HELD -> {
                if (sunken.holder == null || !sunken.holder.getAsBoolean()) {
                    release(body);
                }
                else if (body instanceof Player) {
                    body.resetFallDistance();
                }
                else {
                    if (body instanceof Mob mob) {
                        mob.getNavigation().stop();
                    }
                    sunken.pull();
                }
            }
        }
    }

    private static void tickDiver(Place place, Sunken sunken) {
        LivingEntity wearer = sunken.body;
        List<SoftField> own = place.fields.stream().filter(field -> field.wearer == wearer && field.carriesWearer()).toList();
        if (own.stream().noneMatch(field -> field.land == sunken.land)) {
            // His round is hard again, and he is in his domain still.
            SoftField square = own.stream().filter(field -> field.domain != null).findFirst().orElse(null);
            if (square == null) {
                release(wearer);
                return;
            }
            sunken.land = square.land;
            sunken.inDomain = true;
        }
        if (sunken.isInside()) {
            wearer.resetFallDistance();
        }
        else if (wearer.onGround()) {
            sunken.lastFree = wearer.position();
        }
        if (wearer instanceof ServerPlayer player) {
            if (!sunken.inDomain) {
                sunken.land.ask(player);
            }
            tellLand(sunken);
        }
    }

    private static void tickWaist(Place place, Sunken sunken) {
        LivingEntity body = sunken.body;
        SoftField field = null;
        Sunken.Depth depth = null;
        for (SoftField soft : place.fields) {
            Sunken.Depth there = soft.depthFor(body);
            if (there != null && (depth == null || there.compareTo(depth) > 0)) {
                field = soft;
                depth = there;
            }
        }
        if (field != null) {
            sunken.land = field.land;
            sunken.by = field.wearer;
        }
        if (sunken.down != (field != null) || depth != null && depth != sunken.limit) {
            if (sunken.down != (field != null)) {
                sunken.down = field != null;
                sunken.risingTicks = 0;
            }
            if (depth != null) {
                sunken.limit = depth;
            }
            holdJump(sunken);
            tellOwnClient(sunken);
        }
        tellLand(sunken);
        if (body instanceof Player) {
            sunken.followClient();
        }
        else {
            sunken.settle(sunken.down ? sunken.limit.blocks(body) : 0);
        }
        boolean out = sunken.depth() <= OUT_BLOCKS;
        slow(body, sunken.sticks() && sunken.depth() > Sunken.Depth.WAIST.blocks(body) / 4);
        if (!sunken.down && (out || ++sunken.risingTicks > RISING_LIMIT_TICKS)) {
            release(body);
        }
    }

    private static void slow(LivingEntity body, boolean sunk) {
        modify(body, Attributes.MOVEMENT_SPEED, SUNK_WALK_MODIFIER, sunk);
    }

    /** It walks and jumps as ever. */
    private static void loosen(LivingEntity body) {
        slow(body, false);
        modify(body, Attributes.JUMP_STRENGTH, SUNK_JUMP_MODIFIER, false);
    }

    private static void modify(LivingEntity body, Holder<Attribute> what, AttributeModifier modifier, boolean on) {
        AttributeInstance attribute = body.getAttribute(what);
        if (attribute == null || attribute.hasModifier(modifier.id()) == on) {
            return;
        }
        if (on) {
            attribute.addTransientModifier(modifier);
        }
        else {
            attribute.removeModifier(modifier.id());
        }
    }

    /** Whether Oasis can take this body down by its hand. Whom another hand has it does not get. */
    public static boolean canTakeDown(OasisControllerEntity stand, LivingEntity wearer, LivingEntity body) {
        return SoftField.takes(stand, wearer, body) && !isHeld(body);
    }

    /** Whether somebody has hold of this body now. */
    public static boolean isHeld(LivingEntity body) {
        return Sunken.find(body) instanceof Sunken sunken && sunken.holder != null && sunken.holder.getAsBoolean();
    }

    private static boolean isHeldBy(LivingEntity body, BooleanSupplier holder) {
        return Sunken.find(body) instanceof Sunken sunken && sunken.holder == holder;
    }

    // What he has asked already, or what he has to ask now.
    private static HardLand landOf(LivingEntity wearer) {
        if (Sunken.find(wearer) instanceof Sunken own) {
            return own.land;
        }
        HardLand land = new HardLand();
        if (wearer instanceof ServerPlayer player) {
            land.ask(player);
        }
        return land;
    }

    /** The top of the ground a body stands on or is sunk in, if this wearer could soften it; else NaN. */
    public static double softSurface(LivingEntity wearer, LivingEntity body) {
        return SoftGround.surface(body.level(), body.getBoundingBox(), body.getBbHeight(), landOf(wearer));
    }

    /** Whoever is in soft ground no further from a place than this, but its wearers. */
    public static List<LivingEntity> sunkenNear(ServerLevel level, Vec3 middle, double blocks) {
        Place place = PLACES.get(level);
        return place == null ? List.of() : place.bodies.stream().filter(sunken -> sunken.way != Sunken.Way.DIVER)
                .map(sunken -> sunken.body).filter(body -> body.position().distanceTo(middle) <= blocks).toList();
    }

    /** Where a held body is taken from now on. Does nothing to a body this holder does not have. */
    public static void takeTo(LivingEntity body, BooleanSupplier holder, Vec3 feet, double blocksPerTick) {
        Sunken sunken = Sunken.find(body);
        if (!isHeldBy(body, holder) || sunken.heldTo.equals(feet) && sunken.heldBlocksPerTick == blocksPerTick) {
            return;
        }
        sunken.heldTo = feet;
        sunken.heldBlocksPerTick = blocksPerTick;
        if (body instanceof ServerPlayer player && player.connection != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new HeldToPayload(feet, blocksPerTick));
        }
    }

    /**
     * Takes hold of a body so that no soft ground stops it, until the holder lets go. It stays where it is until
     * {@link #takeTo} says otherwise.
     *
     * @param holder asked every tick
     * @param home where the body is put if it is lower than that when it is let go, or null to leave it on any free place below
     */
    public static void hold(LivingEntity body, LivingEntity wearer, BooleanSupplier holder, @Nullable Vec3 home) {
        Sunken sunken = new Sunken(body);
        Sunken before = Sunken.find(body);
        sunken.way = Sunken.Way.HELD;
        sunken.land = landOf(wearer);
        sunken.lastFree = before != null && before.lastFree != null ? before.lastFree : body.position();
        sunken.holder = holder;
        sunken.home = home;
        enter(sunken);
        // His client may be a step further by now.
        if (body instanceof ServerPlayer player && player.connection != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new HeldToPayload(sunken.heldTo, sunken.heldBlocksPerTick));
        }
    }

    /**
     * Lets go of a body and has it on free ground afterwards.
     *
     * @return false if this holder does not have it; then nothing happens
     */
    public static boolean letGo(LivingEntity body, BooleanSupplier holder) {
        boolean own = isHeldBy(body, holder);
        if (own) {
            release(body);
        }
        return own;
    }

    /**
     * Throws a wearer up out of his own ground, which hardens. A finisher or a hand that has him keeps him.
     *
     * @return false if he is not in it; then nothing happens
     */
    public static boolean throwOut(OasisControllerEntity stand, LivingEntity wearer) {
        if (!(Sunken.find(wearer) instanceof Sunken sunken) || sunken.way != Sunken.Way.DIVER || !sunken.isInside()) {
            return false;
        }
        release(wearer);
        stand.harden();
        wearer.setDeltaMovement(0, OasisSpec.EARS_THROWN_BLOCKS_PER_TICK, 0);
        wearer.hurtMarked = true;
        return true;
    }

    static void release(LivingEntity body) {
        Sunken sunken = Sunken.find(body);
        if (sunken == null) {
            return;
        }
        if (body.level() instanceof ServerLevel level && PLACES.get(level) instanceof Place place) {
            place.bodies.remove(sunken);
        }
        loosen(body);
        Surfacing.bringUp(body);
        tellOut(body);
    }

    private static void tellOut(LivingEntity body) {
        if (body instanceof ServerPlayer player && player.connection != null && !player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, SunkenPayload.OUT);
        }
    }

    // ---- what ends it from outside

    // A body that is loaded with the mark was in the ground when its world, its chunk or its server went.
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity body) {
            adopt(level, body);
        }
    }

    // A rewind gives a body its saved state of then, the mark with it.
    @SubscribeEvent
    public static void onRewind(RewindAppliedEvent event) {
        if (PLACES.get(event.getLevel()) instanceof Place place) {
            for (SoftField field : List.copyOf(place.fields)) {
                if (field.domain != null && field.boxes().stream().anyMatch(event.getRegion()::intersects)) {
                    field.end();
                }
            }
        }
        for (LivingEntity body : rewound(event, LivingEntity.class)) {
            if (body.hasData(OasisAddon.SUNKEN)) {
                adopt(event.getLevel(), body);
            }
        }
    }

    // Not by the region: that of a whole world is as wide as the world, and the game would look into each of its sections.
    static <E extends Entity> List<E> rewound(RewindAppliedEvent event, Class<E> kind) {
        List<E> found = new ArrayList<>();
        for (Entity entity : event.getLevel().getAllEntities()) {
            if (kind.isInstance(entity) && event.getRegion().intersects(entity.getBoundingBox())) {
                found.add(kind.cast(entity));
            }
        }
        return found;
    }

    @SubscribeEvent
    public static void onWorldRewind(WorldRewindEvent.Post event) {
        PLACES.values().stream().flatMap(place -> List.copyOf(place.fields).stream()).filter(field -> field.domain != null).toList()
                .forEach(SoftField::end);
        // Everybody has joined anew by now, and what is out of the ground's hold is settled in the next tick.
        event.getServer().getPlayerList().getPlayers().forEach(SunkenBodies::softenAgain);
    }

    private static void adopt(ServerLevel level, LivingEntity body) {
        if (Sunken.find(body) instanceof Sunken sunken && !place(level).bodies.contains(sunken)) {
            place(level).bodies.add(sunken);
            sunken.down = false;
            sunken.risingTicks = RISING_LIMIT_TICKS;
            softenAgain(body);
        }
    }

    private static void softenAgain(LivingEntity body) {
        OasisControllerEntity stand = Sunken.find(body) instanceof Sunken sunken && sunken.wasDiver ? OasisAddon.controller(body) : null;
        if (stand != null) {
            stand.softenAgain();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        releaseOnServer(event.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof LivingEntity body) {
            releaseOnServer(body);
        }
    }

    // Posted before the player is saved, and the suit goes after it: the cooldown of a domain has to begin here.
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        OasisControllerEntity stand = OasisAddon.controller(event.getEntity());
        if (stand != null) {
            stand.closeDomain();
        }
        Player player = event.getEntity();
        releaseOnServer(player);
        markForReturn(player);
        // The game saves it with him and takes it out of the world.
        Entity ridden = player.getRootVehicle();
        if (ridden != player && ridden.hasExactlyOnePlayerPassenger()) {
            ridden.getSelfAndPassengers().forEach(SunkenBodies::markForReturn);
        }
    }

    // A building that is down rises without whoever is not in the world, and may stand where they were.
    private static void markForReturn(Entity leaving) {
        if (leaving instanceof LivingEntity body && !body.isSpectator() && !body.hasData(OasisAddon.SUNKEN)
                && body.level() instanceof ServerLevel level && SunkenBuildings.isSunkAt(level, body.getBoundingBox())) {
            body.setData(OasisAddon.SUNKEN, new Sunken(body));
        }
    }

    // Soft ground acts on whoever is in it, so it also ends when its wearer is out of the range and they are not.
    @SubscribeEvent
    public static void onNullification(StandNullificationEvent.Others event) {
        Place place = PLACES.get(event.getLevel());
        if (place == null) {
            return;
        }
        if (event.isTargetMode()) {
            if (event.getTarget() != null && Sunken.find(event.getTarget()) instanceof Sunken sunken && sunken.way != Sunken.Way.DIVER) {
                release(event.getTarget());
            }
            return;
        }
        for (SoftField field : List.copyOf(place.fields)) {
            if (!event.isCastersOwn(field.wearer) && place.bodies.stream()
                    .anyMatch(sunken -> sunken.land == field.land && event.isInRange(sunken.body))) {
                field.end();
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Place place : List.copyOf(PLACES.values())) {
            for (Sunken sunken : List.copyOf(place.bodies)) {
                release(sunken.body);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PLACES.clear();
        busy = false;
    }

    private static void releaseOnServer(LivingEntity body) {
        if (!body.level().isClientSide()) {
            release(body);
        }
    }

    // ---- what the ground does not do

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageTypes.IN_WALL) && event.getEntity().hasData(OasisAddon.SUNKEN)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        LivingEntity wearer = event.getEntity();
        Level level = wearer.level();
        if (Sunken.find(wearer) instanceof Sunken sunken && sunken.way == Sunken.Way.DIVER
                && !Double.isNaN(SoftGround.surface(level, wearer.getBoundingBox(), 0, sunken.land))) {
            event.setCanceled(true);
        }
    }
}
