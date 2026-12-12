package rotp.addons.d4c;

import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.addons.d4c.api.D4CLoveTrainVessel;
import rotp.addons.d4c.api.D4CLoveTrainVessel.Check;
import rotp.addons.d4c.api.D4CLoveTrainVessel.CorpseSource;
import rotp.addons.d4c.api.D4CLoveTrainVessel.Reason;
import rotp.addons.d4c.client.D4CMummificationClient;
import rotp.addons.d4c.network.D4CPayloads;
import rotp.addons.d4c.network.MummificationStagePayload;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * D4C's Love Train in manga mode (R773, owner 2026-11-25; Steel Ball Run 74-90): the rules behind
 * {@link D4CLoveTrainVessel}. Love Train is the Corpse's gap in space centred on its unconscious vessel (SBR 78), so it
 * needs a Ticket to Ride user close to the D4C user, forced into the role; the complete corpse, held by either, goes
 * into the vessel for as long as Love Train runs and then back to whoever held it. Moving the vessel away drags the D4C
 * user after it (SBR 81) and breaks Love Train if it lasts. The vessel slowly becomes the Corpse (mummification), never
 * dies of it, and recovers faster at the shallower stages once Love Train is over.
 *
 * <p>Weight: the D4C user's side runs every 10 ticks only while his Love Train runs (one entity lookup, one distance);
 * vessels and recovering entities are a small tracked set updated every 20 ticks from the server tick.</p>
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CLoveTrainManga {
    public static final String TICKET_TO_RIDE_MOD = "rotp_ttr";
    public static final ResourceLocation TICKET_TO_RIDE =
            ResourceLocation.fromNamespaceAndPath(TICKET_TO_RIDE_MOD, "ticket_to_ride");
    public static final TagKey<EntityType<?>> REQUIRES_ALLOW =
            TagKey.create(Registries.ENTITY_TYPE, D4CAddon.id("love_train_vessel_requires_allow"));

    public static final String MSG_NEEDS_VESSEL = "message.rotp_d4c.love_train_manga.needs_vessel";
    public static final String MSG_VESSEL_NOT_ALLOWED = "message.rotp_d4c.love_train_manga.vessel_not_allowed";
    public static final String MSG_VESSEL_OWNED_BY_ANOTHER =
            "message.rotp_d4c.love_train_manga.vessel_owned_by_another";
    public static final String MSG_VESSEL_ALREADY_SERVING =
            "message.rotp_d4c.love_train_manga.vessel_already_serving";
    public static final String MSG_VESSEL_TOO_FAR = "message.rotp_d4c.love_train_manga.vessel_too_far";
    public static final String MSG_VESSEL_NO_CORPSE = "message.rotp_d4c.love_train_manga.vessel_no_corpse";
    public static final String MSG_VESSEL_BOUND = "message.rotp_d4c.love_train_manga.vessel_bound";
    public static final String MSG_BECAME_VESSEL = "message.rotp_d4c.love_train_manga.became_vessel";
    public static final String MSG_RELEASED = "message.rotp_d4c.love_train_manga.released";
    public static final String MSG_PULLED = "message.rotp_d4c.love_train_manga.pulled";
    public static final String MSG_END_VESSEL_LOST = "message.rotp_d4c.love_train_manga.ended_vessel_lost";
    public static final String MSG_END_TOO_FAR = "message.rotp_d4c.love_train_manga.ended_too_far";
    public static final String MSG_END_OTHER_DIMENSION = "message.rotp_d4c.love_train_manga.ended_other_dimension";
    public static final String MSG_END_NO_TICKET_TO_RIDE =
            "message.rotp_d4c.love_train_manga.ended_no_ticket_to_ride";

    // on the D4C user
    static final String VESSEL = "rotp_d4c.love_train.vessel";
    static final String OUTSIDE = "rotp_d4c.love_train.outside_ticks";
    static final String CORPSE_FROM = "rotp_d4c.love_train.corpse_from";
    static final String CORPSE_FROM_SLOT = "rotp_d4c.love_train.corpse_from_slot";
    // on the vessel
    static final String SERVING = "rotp_d4c.love_train.serving";
    static final String ALLOWED = "rotp_d4c.love_train.vessel_allowed";
    static final String EXPOSURE = "rotp_d4c.mummification";
    private static final String SENT_STAGE = "rotp_d4c.mummification_stage_sent";
    private static final String DARKNESS_RECOVERY_UNTIL = "rotp_d4c.love_train.darkness_recovery_until";

    static final int USER_CHECK_TICKS = 10;
    static final int UPDATE_TICKS = 20;
    static final int EFFECT_TICKS = 40;
    private static final int DARKNESS_RECOVERY_TICKS = 15 * 20;
    private static final String SLOT_PLAYER = "player";
    private static final String SLOT_CURIO = "curio:";
    private static final String SLOT_SOURCE = "source:";
    private static final DustParticleOptions DUST = new DustParticleOptions(new Vector3f(0.71F, 0.6F, 0.42F), 1.0F);

    // game tests only: Ticket to Ride counts as loaded, another Stand stands in for it, a type needs the allow toggle
    static volatile boolean testTicketToRideLoaded;
    @Nullable static volatile ResourceLocation testVesselStand;
    @Nullable static volatile Predicate<LivingEntity> testRequiresAllow;

    private static final List<CorpseSource> SOURCES = new CopyOnWriteArrayList<>();
    // vessels and recovering entities: entity -> its dimension
    private static final Map<UUID, ResourceKey<Level>> TRACKED = new ConcurrentHashMap<>();

    private D4CLoveTrainManga() {}

    public static boolean active() {
        return D4CConfig.loveTrainMangaMode()
                && (testTicketToRideLoaded || ModList.get() != null && ModList.get().isLoaded(TICKET_TO_RIDE_MOD));
    }

    static ResourceLocation vesselStand() {
        ResourceLocation stand = testVesselStand;
        return stand != null ? stand : TICKET_TO_RIDE;
    }

    @Nullable
    private static ResourceLocation standId(LivingEntity entity) {
        StandPower power = PowerClass.STAND.get(entity);
        return power == null ? null : power.getStandInstance().map(StandInstance::getStandId).orElse(null);
    }

    public static boolean hasTicketToRide(LivingEntity entity) {
        ResourceLocation stand = vesselStand();
        return stand.equals(standId(entity)) || !(entity instanceof Player) && MobStandSlots.holds(entity, stand);
    }

    private static final class MobStandSlots {
        @Nullable private static final Method POWERS = findPowers();

        @Nullable
        private static Method findPowers() {
            // The shared core pin predates the optional StandSlots API used by MiH.
            try {
                return Class.forName("rotp.core.api.stand.StandSlots").getMethod("powers", LivingEntity.class);
            }
            catch (ClassNotFoundException absentOnOldCore) {
                return null;
            }
            catch (NoSuchMethodException e) {
                throw new IllegalStateException("Missing StandSlots.powers", e);
            }
        }

        private static boolean holds(LivingEntity entity, ResourceLocation stand) {
            if (POWERS == null) {
                return false;
            }
            try {
                for (Object entry : (List<?>) POWERS.invoke(null, entity)) {
                    if (entry instanceof StandPower power
                            && power.getStandInstance().map(StandInstance::getStandId).filter(stand::equals).isPresent()) {
                        return true;
                    }
                }
                return false;
            }
            catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not read the mob's Stand slots", e);
            }
        }
    }

    static boolean isD4CUser(LivingEntity entity) {
        return D4CAddon.D4C.getId().equals(standId(entity));
    }

    public static boolean requiresAllow(LivingEntity vessel) {
        Predicate<LivingEntity> test = testRequiresAllow;
        return test != null ? test.test(vessel) : vessel.getType().is(REQUIRES_ALLOW);
    }

    public static void setAllowed(LivingEntity vessel, boolean allowed) {
        if (allowed) {
            vessel.getPersistentData().putBoolean(ALLOWED, true);
        }
        else {
            vessel.getPersistentData().remove(ALLOWED);
        }
    }

    public static boolean isAllowed(LivingEntity vessel) {
        return vessel.getPersistentData().getBoolean(ALLOWED);
    }

    public static void addCorpseSource(CorpseSource source) {
        SOURCES.add(source);
    }

    // ------------------------------------------------------------------ who can serve

    public static Check canServe(@Nullable LivingEntity vessel, @Nullable LivingEntity user) {
        if (!active()) {
            return Check.of(Reason.MANGA_MODE_OFF);
        }
        if (vessel == null || !vessel.isAlive() || vessel.isRemoved()) {
            return Check.of(Reason.DEAD);
        }
        if (user != null && vessel.getUUID().equals(user.getUUID())) {
            return Check.of(Reason.SELF);
        }
        if (!hasTicketToRide(vessel)) {
            return Check.of(Reason.NO_TICKET_TO_RIDE);
        }
        if (requiresAllow(vessel) && !isAllowed(vessel)) {
            return Check.of(Reason.NOT_ALLOWED);
        }
        if (user != null && vessel instanceof OwnableEntity owned && owned.getOwnerUUID() != null
                && !owned.getOwnerUUID().equals(user.getUUID())) {
            return Check.of(Reason.OWNED_BY_ANOTHER);
        }
        Optional<UUID> serving = servingUser(vessel);
        if (serving.isPresent() && (user == null || !serving.get().equals(user.getUUID()))) {
            return Check.of(Reason.ALREADY_SERVING);
        }
        if (user == null) {
            return Check.of(Reason.OK);
        }
        if (!isD4CUser(user)) {
            return Check.of(Reason.NOT_A_D4C_USER);
        }
        if (user.level() != vessel.level()) {
            return Check.of(Reason.OTHER_DIMENSION);
        }
        if (user.distanceTo(vessel) > D4CConfig.loveTrainVesselRadius()) {
            return Check.of(Reason.OUT_OF_RANGE);
        }
        if (!D4CPhase2BService.hasCorpseItem(user, D4CAddon.COMPLETE_SAINT_CORPSE.get()) && !holdsCorpse(vessel)) {
            return Check.of(Reason.NO_COMPLETE_CORPSE);
        }
        return Check.of(Reason.OK);
    }

    /** The nearest entity that can be this user's vessel now, or null. */
    @Nullable
    public static LivingEntity findVessel(ServerPlayer user) {
        return searched(user)
                .filter(entity -> canServe(entity, user).ok())
                .findFirst()
                .orElse(null);
    }

    /**
     * The line Love Train is refused with when {@link #findVessel} finds none: why the nearest Ticket to Ride user it
     * looked at cannot serve, or {@link #MSG_NEEDS_VESSEL} when it saw none (FB-13: a maid never allowed was
     * refused as if no one stood there).
     */
    static String refusalKey(ServerPlayer user) {
        Reason reason = searched(user)
                .map(entity -> canServe(entity, user).reason())
                .filter(found -> found != Reason.NO_TICKET_TO_RIDE)
                .findFirst()
                .orElse(Reason.NO_TICKET_TO_RIDE);
        return switch (reason) {
            case NOT_ALLOWED -> MSG_VESSEL_NOT_ALLOWED;
            case OWNED_BY_ANOTHER -> MSG_VESSEL_OWNED_BY_ANOTHER;
            case ALREADY_SERVING -> MSG_VESSEL_ALREADY_SERVING;
            case OUT_OF_RANGE -> MSG_VESSEL_TOO_FAR;
            case NO_COMPLETE_CORPSE -> MSG_VESSEL_NO_CORPSE;
            default -> MSG_NEEDS_VESSEL;
        };
    }

    // the living entities the vessel search looks at, nearest first
    private static Stream<LivingEntity> searched(ServerPlayer user) {
        double radius = D4CConfig.loveTrainVesselRadius();
        return user.level().getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(radius),
                        entity -> entity != user && entity.isAlive()).stream()
                .sorted(Comparator.comparingDouble(entity -> entity.distanceToSqr(user)));
    }

    // ------------------------------------------------------------------ the corpse

    /** The complete corpse carried, worn or absorbed (players), or in a mob's equipment, Curios or an add-on source. */
    static boolean holdsCorpse(LivingEntity holder) {
        Item complete = D4CAddon.COMPLETE_SAINT_CORPSE.get();
        if (holder instanceof Player) {
            return D4CPhase2BService.hasCorpseItem(holder, complete);
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (holder.getItemBySlot(slot).is(complete)) {
                return true;
            }
        }
        if (CuriosApi.getCuriosInventory(holder).flatMap(handler -> handler.findFirstCurio(complete)).isPresent()) {
            return true;
        }
        for (CorpseSource source : SOURCES) {
            if (source.stacks(holder).anyMatch(stack -> stack.is(complete))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Takes the complete corpse for Love Train: from the vessel if it holds one (the Corpse is in Lucy), else from the
     * user. Records on the user where it came from, so that it goes back there.
     */
    static boolean takeCorpse(ServerPlayer user, LivingEntity vessel) {
        CompoundTag data = user.getPersistentData();
        if (holdsCorpse(vessel)) {
            String slot = vessel instanceof ServerPlayer player
                    ? D4CPhase2BService.takeCorpseFrom(player, user) ? SLOT_PLAYER : null
                    : takeFromMob(vessel);
            if (slot != null) {
                data.putUUID(CORPSE_FROM, vessel.getUUID());
                data.putString(CORPSE_FROM_SLOT, slot);
                return true;
            }
        }
        return D4CPhase2BService.takeCorpseFrom(user, user);
    }

    @Nullable
    private static String takeFromMob(LivingEntity vessel) {
        Item complete = D4CAddon.COMPLETE_SAINT_CORPSE.get();
        for (EquipmentSlot equipment : EquipmentSlot.values()) {
            ItemStack stack = vessel.getItemBySlot(equipment);
            if (stack.is(complete) && takeMobCorpse(vessel, stack)) {
                vessel.setItemSlot(equipment, ItemStack.EMPTY);
                return equipment.getName();
            }
        }
        String slot = CuriosApi.getCuriosInventory(vessel).flatMap(handler -> handler.findFirstCurio(complete)
                .filter(result -> takeMobCorpse(vessel, result.stack())).map(result -> {
                    handler.setEquippedCurio(result.slotContext().identifier(), result.slotContext().index(),
                            ItemStack.EMPTY);
                    return SLOT_CURIO + result.slotContext().identifier() + ":" + result.slotContext().index();
                })).orElse(null);
        if (slot != null) return slot;
        for (int index = 0; index < SOURCES.size(); index++) {
            var found = SOURCES.get(index).stacks(vessel).filter(stack -> stack.is(complete)).findFirst();
            if (found.isPresent() && takeMobCorpse(vessel, found.get())) {
                found.get().shrink(1);
                return SLOT_SOURCE + index;
            }
        }
        return null;
    }

    private static boolean takeMobCorpse(LivingEntity vessel, ItemStack stack) {
        if (!D4CCorpseRegistry.enforced(vessel.getServer())) return true;
        var level = (ServerLevel) vessel.level();
        var registry = D4CCorpseRegistry.get(level.getServer());
        return registry.sight(stack, D4CCorpseRegistry.HolderKind.NONE, vessel.getUUID(), level,
                vessel.blockPosition()) != D4CCorpseRegistry.Verdict.REPLICA
                && registry.loveTrainConsumedElsewhere(level, vessel.blockPosition(), stack, vessel.getUUID());
    }

    /**
     * Love Train is over: the corpse goes back to the vessel it was taken from (its body or the slot it was in; a dead
     * mob drops it). False when it came from the user, or the vessel cannot be found, so the user gets it back.
     */
    static boolean returnToVessel(ServerPlayer user, boolean absorbedForm) {
        CompoundTag data = user.getPersistentData();
        if (!data.hasUUID(CORPSE_FROM)) {
            return false;
        }
        UUID from = data.getUUID(CORPSE_FROM);
        String slot = data.getString(CORPSE_FROM_SLOT);
        data.remove(CORPSE_FROM);
        data.remove(CORPSE_FROM_SLOT);
        Entity found = findEntity(user.server, from);
        if (found instanceof ServerPlayer player && !player.isRemoved()) {
            D4CPhase2BService.giveBack(player, absorbedForm);
            return true;
        }
        if (!(found instanceof LivingEntity mob) || found.isRemoved()) {
            D4CPhase2BService.giveBack(user, absorbedForm, from);
            return true;
        }
        ItemStack corpse = new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get());
        if (D4CCorpseRegistry.enforced(user.server)) {
            if (!D4CCorpseRegistry.get(user.server).loveTrainReturnedElsewhere((ServerLevel) mob.level(),
                    mob.blockPosition(), corpse, mob.getUUID())) return true;
        }
        ItemStack left = mob.isAlive() ? putBack(mob, slot, corpse) : corpse;
        if (!left.isEmpty()) {
            mob.spawnAtLocation(left);
        }
        return true;
    }

    private static ItemStack putBack(LivingEntity mob, String slot, ItemStack corpse) {
        if (slot.startsWith(SLOT_CURIO)) {
            String[] parts = slot.substring(SLOT_CURIO.length()).split(":");
            boolean placed = parts.length == 2 && CuriosApi.getCuriosInventory(mob).map(handler -> {
                int index = Integer.parseInt(parts[1]);
                return handler.getStacksHandler(parts[0]).map(stacks -> {
                    if (index >= stacks.getSlots() || !stacks.getStacks().getStackInSlot(index).isEmpty()) {
                        return false;
                    }
                    handler.setEquippedCurio(parts[0], index, corpse);
                    return true;
                }).orElse(false);
            }).orElse(false);
            return placed ? ItemStack.EMPTY : corpse;
        }
        if (slot.startsWith(SLOT_SOURCE)) {
            int index = Integer.parseInt(slot.substring(SLOT_SOURCE.length()));
            return index < SOURCES.size() ? SOURCES.get(index).insert(mob, corpse) : corpse;
        }
        for (EquipmentSlot equipment : EquipmentSlot.values()) {
            if (equipment.getName().equals(slot) && mob.getItemBySlot(equipment).isEmpty()) {
                mob.setItemSlot(equipment, corpse);
                if (mob instanceof Mob holder) {
                    holder.setGuaranteedDrop(equipment);
                }
                return ItemStack.EMPTY;
            }
        }
        return corpse;
    }

    @Nullable
    private static Entity findEntity(MinecraftServer server, UUID id) {
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player != null) {
            return player;
        }
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ binding

    static void bind(ServerPlayer user, LivingEntity vessel) {
        user.getPersistentData().putUUID(VESSEL, vessel.getUUID());
        user.getPersistentData().remove(OUTSIDE);
        vessel.getPersistentData().putUUID(SERVING, user.getUUID());
        track(vessel);
        user.displayClientMessage(Component.translatable(MSG_VESSEL_BOUND, vessel.getDisplayName()), false);
        if (vessel instanceof ServerPlayer player) {
            player.displayClientMessage(Component.translatable(MSG_BECAME_VESSEL, user.getDisplayName()), false);
        }
    }

    /** The user's Love Train is over: its vessel is free again and starts to recover. */
    static void unbind(ServerPlayer user) {
        CompoundTag data = user.getPersistentData();
        if (!data.hasUUID(VESSEL)) {
            return;
        }
        UUID id = data.getUUID(VESSEL);
        data.remove(VESSEL);
        data.remove(OUTSIDE);
        Entity found = findEntity(user.server, id);
        if (found instanceof LivingEntity vessel && user.getUUID().equals(servedBy(vessel))) {
            vessel.getPersistentData().remove(SERVING);
            if (vessel instanceof ServerPlayer player && player != user) {
                player.displayClientMessage(Component.translatable(MSG_RELEASED), true);
            }
        }
    }

    @Nullable
    private static UUID servedBy(LivingEntity vessel) {
        CompoundTag data = vessel.getPersistentData();
        return data.hasUUID(SERVING) ? data.getUUID(SERVING) : null;
    }

    /** The user whose Love Train the vessel carries, if it still runs on it. */
    public static Optional<UUID> servingUser(LivingEntity vessel) {
        return Optional.ofNullable(runningUser(vessel)).map(Entity::getUUID);
    }

    public static boolean isCarrying(LivingEntity vessel) {
        return runningUser(vessel) != null;
    }

    @Nullable
    private static ServerPlayer runningUser(LivingEntity vessel) {
        UUID id = servedBy(vessel);
        MinecraftServer server = vessel.getServer();
        if (id == null || server == null) {
            return null;
        }
        ServerPlayer user = findEntity(server, id) instanceof ServerPlayer player ? player : null;
        return user != null && user.hasEffect(D4CAddon.LOVE_TRAIN)
                && user.getPersistentData().hasUUID(VESSEL)
                && vessel.getUUID().equals(user.getPersistentData().getUUID(VESSEL)) ? user : null;
    }

    @Nullable
    static UUID vesselOf(ServerPlayer user) {
        CompoundTag data = user.getPersistentData();
        return data.hasUUID(VESSEL) ? data.getUUID(VESSEL) : null;
    }

    // ------------------------------------------------------------------ the tether (SBR 81)

    /** Every 10 ticks of the user's running Love Train with a vessel: the vessel's conditions and the distance. */
    static void tickUser(ServerPlayer user) {
        UUID id = vesselOf(user);
        if (id == null || user.tickCount % USER_CHECK_TICKS != 0) {
            return;
        }
        String end = null;
        Entity here = user.serverLevel().getEntity(id);
        if (!(here instanceof LivingEntity vessel)) {
            end = findEntity(user.server, id) != null ? MSG_END_OTHER_DIMENSION : MSG_END_VESSEL_LOST;
        }
        else if (!vessel.isAlive() || vessel.isRemoved()) {
            end = MSG_END_VESSEL_LOST;
        }
        else if (!hasTicketToRide(vessel)) {
            end = MSG_END_NO_TICKET_TO_RIDE;
        }
        else {
            double distance = user.distanceTo(vessel);
            CompoundTag data = user.getPersistentData();
            if (distance > D4CConfig.loveTrainTetherBreakRadius()) {
                end = MSG_END_TOO_FAR;
            }
            else if (distance > D4CConfig.loveTrainVesselRadius()) {
                int outside = data.getInt(OUTSIDE) + USER_CHECK_TICKS;
                data.putInt(OUTSIDE, outside);
                if (outside >= D4CConfig.loveTrainTetherGraceTicks()) {
                    end = MSG_END_TOO_FAR;
                }
                else {
                    pull(user, vessel);
                }
            }
            else {
                data.remove(OUTSIDE);
            }
            if (end == null && user.tickCount % UPDATE_TICKS == 0) {
                link(user, vessel);
            }
        }
        if (end != null) {
            D4CPhase2BService.endMangaLoveTrain(user, end);
        }
    }

    private static void pull(ServerPlayer user, LivingEntity vessel) {
        double speed = D4CConfig.loveTrainTetherPull();
        Vec3 toward = new Vec3(vessel.getX() - user.getX(), 0.0D, vessel.getZ() - user.getZ());
        if (speed > 0.0D && toward.lengthSqr() > 1.0E-6D) {
            Vec3 step = toward.normalize().scale(speed);
            user.setDeltaMovement(step.x, user.getDeltaMovement().y, step.z);
            user.hurtMarked = true;
        }
        user.displayClientMessage(Component.translatable(MSG_PULLED), true);
    }

    // a thin line of D4C's gold light from the vessel to its user, so the link can be seen
    private static void link(ServerPlayer user, LivingEntity vessel) {
        Vec3 from = vessel.position().add(0.0D, vessel.getBbHeight() * 0.6D, 0.0D);
        Vec3 to = user.position().add(0.0D, user.getBbHeight() * 0.6D, 0.0D);
        for (int point = 1; point <= 8; point++) {
            Vec3 at = from.lerp(to, point / 9.0D);
            user.serverLevel().sendParticles(D4CAddon.GOLD_LIGHT.get(), at.x, at.y, at.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    // ------------------------------------------------------------------ mummification (SBR 74, 77-78, 89-90)

    public static int mummificationStage(LivingEntity entity) {
        if (entity.level().isClientSide()) {
            return D4CMummificationClient.stage(entity);
        }
        return stageOf(exposure(entity), D4CConfig.mummificationStageTicks());
    }

    public static float mummificationProgress(LivingEntity entity) {
        return (float) Math.min(1.0D, exposure(entity) / D4CConfig.mummificationStageTicks()[3]);
    }

    static double exposure(LivingEntity entity) {
        double saved = entity.getPersistentData().getDouble(EXPOSURE);
        return Double.isFinite(saved) ? Math.max(0.0D, saved) : 0.0D;
    }

    private static int stageOf(double exposure, int[] stages) {
        int stage = 0;
        while (stage < stages.length && exposure >= stages[stage]) {
            stage++;
        }
        return stage;
    }

    static void track(LivingEntity entity) {
        TRACKED.put(entity.getUUID(), entity.level().dimension());
    }

    static boolean tracked(LivingEntity entity) {
        return TRACKED.containsKey(entity.getUUID());
    }

    /**
     * A carrier gains 20 ticks per update up to the last threshold. Recovery uses the stage at the start of the update.
     */
    static void update(LivingEntity entity) {
        CompoundTag data = entity.getPersistentData();
        boolean carrying = isCarrying(entity);
        if (!carrying) {
            data.remove(SERVING);
        }
        int[] stages = D4CConfig.mummificationStageTicks();
        double cap = stages[3];
        double before = Math.min(cap, exposure(entity));
        double exposure = before;
        if (carrying) {
            exposure = Math.min(cap, before + UPDATE_TICKS);
        }
        else if (before > 0.0D) {
            double rate = D4CConfig.mummificationRecoveryRate(stageOf(before, stages));
            // Keep making progress even if a very small positive rate rounds away at this exposure.
            exposure = Math.max(0.0D, Math.min(Math.nextDown(before), before - UPDATE_TICKS * rate));
        }
        if (exposure > 0.0D) {
            data.putDouble(EXPOSURE, exposure);
        }
        else {
            data.remove(EXPOSURE);
            if (!carrying) {
                TRACKED.remove(entity.getUUID());
            }
        }
        int stage = stageOf(exposure, stages);
        applyStage(entity, stage);
        if (entity instanceof Player player) {
            updateDarkness(player, data, stage, carrying);
        }
        syncChangedStage(entity, stage);
    }

    private static void updateDarkness(Player player, CompoundTag data, int stage, boolean carrying) {
        if (stage < 2) {
            data.remove(DARKNESS_RECOVERY_UNTIL);
            return;
        }
        long now = player.level().getGameTime();
        if (carrying) {
            // Retain a short recovery window from the last active update, including across relogging.
            data.putLong(DARKNESS_RECOVERY_UNTIL, now + DARKNESS_RECOVERY_TICKS);
        }
        long remaining = data.getLong(DARKNESS_RECOVERY_UNTIL) - now;
        if (remaining <= 0) {
            data.remove(DARKNESS_RECOVERY_UNTIL);
            return;
        }
        // Let vanilla merge and expire Darkness so an effect from another source can outlast the vessel's.
        int duration = (int) Math.min(EFFECT_TICKS, remaining);
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, duration, 0, true, false, true));
    }

    private static void syncChangedStage(LivingEntity entity, int stage) {
        CompoundTag data = entity.getPersistentData();
        if (data.getByte(SENT_STAGE) == stage) {
            return;
        }
        if (stage == 0) {
            data.remove(SENT_STAGE);
        }
        else {
            data.putByte(SENT_STAGE, (byte) stage);
        }
        if (entity.level() instanceof ServerLevel level) {
            var payload = new MummificationStagePayload(entity.getId(), (byte) stage);
            for (ServerPlayer player : level.getChunkSource().chunkMap.getPlayersWatching(entity)) {
                sendStage(player, payload);
            }
            if (entity instanceof ServerPlayer player) {
                sendStage(player, payload);
            }
        }
    }

    private static void sendStageSnapshot(LivingEntity entity, ServerPlayer player) {
        double current = exposure(entity);
        int stage = current > 0.0D ? stageOf(current, D4CConfig.mummificationStageTicks()) : 0;
        if (stage > 0 || tracked(entity)) {
            CompoundTag data = entity.getPersistentData();
            if (stage > 0 && !data.contains(SENT_STAGE)) {
                data.putByte(SENT_STAGE, (byte) stage);
            }
            sendStage(player, new MummificationStagePayload(entity.getId(), (byte) stage));
        }
    }

    private static void sendStage(ServerPlayer player, MummificationStagePayload payload) {
        if (D4CPayloads.canReceive(player, MummificationStagePayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static void applyStage(LivingEntity entity, int stage) {
        if (stage == 0) {
            entity.removeEffect(D4CAddon.MUMMIFICATION);
            return;
        }
        set(entity, D4CAddon.MUMMIFICATION, stage - 1);
        set(entity, MobEffects.MOVEMENT_SLOWDOWN, stage - 1);
        if (entity instanceof Player) {
            set(entity, MobEffects.DIG_SLOWDOWN, stage - 1);
        }
        if (stage >= 4) {
            // unconscious: the core's stun stops moving, clicks, abilities and a mob's AI; never any damage
            set(entity, ModStatusEffects.STUN, 0);
        }
        if (entity.level() instanceof ServerLevel level) {
            level.sendParticles(DUST, entity.getX(), entity.getY(0.5D), entity.getZ(), stage * 2,
                    entity.getBbWidth() * 0.4D, entity.getBbHeight() * 0.3D, entity.getBbWidth() * 0.4D, 0.0D);
            if (stage >= 4 && entity.tickCount % (UPDATE_TICKS * 2) < UPDATE_TICKS) {
                level.sendParticles(D4CAddon.GOLD_LIGHT.get(), entity.getX(), entity.getY(0.6D), entity.getZ(), 3,
                        0.3D, 0.4D, 0.3D, 0.01D);
            }
        }
    }

    // the stage's level for a short while, given again every update; a weaker stage replaces a stronger one only
    // where that one is this update's own (short), so a longer effect from elsewhere stays. The core gives a mob
    // without AI no stun, its own stun's renewal neither (1.16): a mob's short stun is taken off and given again at
    // once, so the mob never ticks without it; a short one from elsewhere is only lengthened by it
    private static void set(LivingEntity entity, Holder<MobEffect> effect, int amplifier) {
        MobEffectInstance current = entity.getEffect(effect);
        boolean withinOwnLength = current != null && !current.isInfiniteDuration()
                && current.getDuration() <= EFFECT_TICKS;
        if (withinOwnLength && (current.getAmplifier() > amplifier
                || entity instanceof Mob && current.is(ModStatusEffects.STUN))) {
            entity.removeEffect(effect);
        }
        entity.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, amplifier, true, false, true));
    }

    // ------------------------------------------------------------------ events

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (TRACKED.isEmpty() || server.getTickCount() % UPDATE_TICKS != 0) {
            return;
        }
        for (Map.Entry<UUID, ResourceKey<Level>> entry : List.copyOf(TRACKED.entrySet())) {
            ServerLevel level = server.getLevel(entry.getValue());
            Entity entity = level != null ? level.getEntity(entry.getKey()) : null;
            if (entity instanceof LivingEntity living && living.isAlive()) {
                update(living);
            }
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity living) {
            CompoundTag data = living.getPersistentData();
            if (exposure(living) > 0.0D || data.hasUUID(SERVING)) {
                track(living);
            }
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()) {
            TRACKED.remove(event.getEntity().getUUID());
        }
    }

    static void endVesselDeath(LivingEntity dying) {
        ServerPlayer user = runningUser(dying);
        if (user != null) {
            D4CPhase2BService.endMangaLoveTrain(user, MSG_END_VESSEL_LOST);
        }
        dying.getPersistentData().remove(EXPOSURE);
        dying.getPersistentData().remove(SERVING);
        dying.getPersistentData().remove(DARKNESS_RECOVERY_UNTIL);
        TRACKED.remove(dying.getUUID());
        syncChangedStage(dying, 0);
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof LivingEntity living) {
            sendStageSnapshot(living, player);
        }
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendStageSnapshot(player, player);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sendStageSnapshot(player, player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (vesselOf(player) != null && player.hasEffect(D4CAddon.LOVE_TRAIN)) {
            D4CPhase2BService.endMangaLoveTrain(player, null);
        }
        ServerPlayer user = runningUser(player);
        if (user != null) {
            D4CPhase2BService.endMangaLoveTrain(user, MSG_END_VESSEL_LOST);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        TRACKED.clear();
    }
}
