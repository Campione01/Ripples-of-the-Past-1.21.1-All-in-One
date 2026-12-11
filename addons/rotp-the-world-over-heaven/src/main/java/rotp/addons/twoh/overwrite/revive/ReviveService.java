package rotp.addons.twoh.overwrite.revive;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.conversion.ConversionService;

import static rotp.addons.twoh.overwrite.revive.ReviveRecords.Category;
import static rotp.addons.twoh.overwrite.revive.ReviveRecords.DeadRecord;
import static rotp.addons.twoh.overwrite.revive.ReviveRecords.DeathData;
import static rotp.addons.twoh.overwrite.revive.ReviveRecords.Drop;
import static rotp.addons.twoh.overwrite.revive.ReviveRecords.EntityReference;

/** Revive checks, death-drop accounting and restoration on the Minecraft server thread. */
public final class ReviveService {
    public enum Check {
        OK, ALREADY_EXISTS, OFFLINE, DISABLED, NO_PERMISSION, MISSING, NO_SPACE, FAILED, CORPSE_ALL_NINE_REQUIRED
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, "rotp_twoh");
    private static final Supplier<AttachmentType<Boolean>> REVIVED = ATTACHMENTS.register("revived",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).build());
    private static final TagKey<EntityType<?>> FORBIDDEN =
            TagKey.create(Registries.ENTITY_TYPE, id("revive/forbidden"));
    private static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, id("overwrite/immune"));
    private static final String DROP_KEY = "rotp_twoh:death_drop";

    private record PendingDeath(@Nullable UUID deathId, DeathPossessions possessions, boolean revived) {}

    private record RespawnPoint(ServerLevel level, Vec3 position, float yaw, float pitch) {
        DimensionTransition transition() {
            return new DimensionTransition(level, position, Vec3.ZERO, yaw, pitch,
                    DimensionTransition.DO_NOTHING);
        }
    }

    private static final Map<LivingEntity, PendingDeath> PENDING_DEATHS = new IdentityHashMap<>();
    private static final Map<ServerPlayer, RespawnPoint> RESPAWN_POINTS = new IdentityHashMap<>();
    private static final Set<UUID> RESTORING = new HashSet<>();

    private ReviveService() {}

    public static void registerAttachment(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(new ReviveRules()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ReviveService::onDeath);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ReviveService::onDrops);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ReviveService::onExperienceDrop);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ReviveService::onRespawnPosition);
        NeoForge.EVENT_BUS.addListener(ReviveService::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(ReviveService::onServerTick);
    }

    public static ReviveSnapshot.Rules rules() {
        return ReviveRules.current();
    }

    public static ReviveRecords.Limits limits() {
        return new ReviveRecords.Limits(TwohConfig.maxEntityMarks(), TwohConfig.maxDeadRecords(),
                TwohConfig.maxFollowerSnapshots(), TwohConfig.maxPlayerSnapshots());
    }

    public static ReviveRecords.Limits limits(ServerPlayer author) {
        return new ReviveRecords.Limits(OverwriteMarks.capacity(author), TwohConfig.maxDeadRecords(),
                TwohConfig.maxFollowerSnapshots(), TwohConfig.maxPlayerSnapshots());
    }

    public static boolean isRevived(LivingEntity entity) {
        return entity.hasData(REVIVED) && entity.getData(REVIVED);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("rotp_twoh", path);
    }

    private static void onDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level() instanceof ServerLevel level) {
            recordDeath(level, entity, level.getServer().isHardcore());
        }
    }

    static void recordDeath(ServerLevel level, LivingEntity entity, boolean hardcore) {
        ReviveRecords records = ReviveRecords.get(level.getServer());
        UUID identity = entity.getUUID();
        boolean revived = isRevived(entity);
        boolean hasSnapshots = records.hasSnapshots(identity);
        List<DeadRecord> dead = hasSnapshots
                ? records.recordDeath(entity, level, captureDeathOverlay(entity), limits(), hardcore)
                : List.of();
        if (!hasSnapshots) {
            records.clearBackOnDeath(identity);
        }
        if (!dead.isEmpty() || revived) {
            UUID deathId = dead.isEmpty() ? null : dead.getFirst().deathId();
            PENDING_DEATHS.put(entity, new PendingDeath(deathId, DeathPossessions.of(entity), revived));
        }
    }

    private static CompoundTag captureDeathOverlay(LivingEntity entity) {
        CompoundTag overlay = ReviveSnapshot.captureDeathOverlay(entity, rules());
        ConversionService.deathConversion(entity).ifPresent(id -> overlay.putUUID(ReviveRecords.CONVERSION_KEY, id));
        return overlay;
    }

    private static void onDrops(LivingDropsEvent event) {
        LivingEntity entity = event.getEntity();
        PendingDeath pending = PENDING_DEATHS.remove(entity);
        if (pending == null || !(entity.level() instanceof ServerLevel level)) {
            return;
        }

        Map<ItemEntity, Integer> slots = pending.possessions().match(entity, List.copyOf(event.getDrops()));
        if (pending.revived()) {
            event.getDrops().removeIf(drop -> !slots.containsKey(drop));
        }
        if (pending.deathId() == null) {
            return;
        }

        List<Drop> drops = new ArrayList<>();
        for (ItemEntity item : event.getDrops()) {
            if (item.getItem().isEmpty()) {
                continue;
            }
            int slot = slots.getOrDefault(item, -1);
            CompoundTag stamp = new CompoundTag();
            stamp.putUUID("Death", pending.deathId());
            stamp.putInt("Slot", slot);
            item.getPersistentData().put(DROP_KEY, stamp);
            drops.add(new Drop(new EntityReference(level.dimension(), item.getUUID()), slot, item.getItem().getCount()));
        }
        ReviveRecords.get(level.getServer()).setDrops(pending.deathId(), drops);
    }

    private static void onExperienceDrop(LivingExperienceDropEvent event) {
        if (event.getEntity().level() instanceof ServerLevel && isRevived(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        // Vanilla fires LivingDropsEvent before returning from die. A mod may suppress that path entirely.
        PENDING_DEATHS.keySet().removeIf(entity -> entity.getServer() == event.getServer());
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.isAlive() && !player.isSpectator()) {
            ReviveRecords records = ReviveRecords.get(player.serverLevel().getServer());
            if (records.hasDeadForIdentity(player.getUUID())) {
                records.dropDeadForIdentity(player.getUUID());
            }
        }
    }

    public static Check check(ServerPlayer caster, DeadRecord requested) {
        return check(caster, requested, caster.serverLevel().getServer().isHardcore());
    }

    public static boolean ownsFollower(ServerPlayer caster, LivingEntity entity) {
        return ReviveSnapshot.ownsFollower(caster.getUUID(), entity, ReviveRules.current());
    }

    private static Check check(ServerPlayer caster, DeadRecord requested, boolean hardcore) {
        if (!requested.author().equals(caster.getUUID())) {
            return Check.NO_PERMISSION;
        }

        ServerLevel level = caster.serverLevel();
        ReviveRecords records = ReviveRecords.get(level.getServer());
        UUID identity = requested.identity();
        DeadRecord record = records.findDead(caster.getUUID(), requested.id());
        boolean playerRecord = (record == null ? requested : record).category() == Category.PLAYER;
        ServerPlayer target = playerRecord ? level.getServer().getPlayerList().getPlayer(identity) : null;
        if (records.isBack(identity) || (target != null && target.isAlive() && !target.isSpectator())
                || (record != null && ReviveRecords.hasLoadedLivingEntity(level.getServer(), identity))) {
            records.dropDeadForIdentity(identity);
            return Check.ALREADY_EXISTS;
        }
        if (record == null) {
            return Check.MISSING;
        }
        DeathData death = records.death(record.deathId());
        if (death == null) {
            return Check.MISSING;
        }

        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(record.snapshot().type()).orElse(null);
        boolean boss = isBoss(record, death);
        if (!TwohConfig.enabled() || type == null || type.is(FORBIDDEN) || type.is(IMMUNE)
                || (playerRecord && (!TwohConfig.allowHardcoreRevive() || !hardcore))
                || (record.category() == Category.FOLLOWER && !TwohConfig.reviveFollowers())
                || (boss && !TwohConfig.allowBossRevive())) {
            return Check.DISABLED;
        }
        if (playerRecord || boss) {
            var variant = playerRecord ? "player" : "boss";
            var gate = TwohCorpseLimits.check(caster, id("revive"), new TwohCorpseLimits.Params(0, variant, 1));
            if (gate.status() == TwohCorpseLimits.Status.DENY) {
                return gate.requirement().allNine() ? Check.CORPSE_ALL_NINE_REQUIRED : Check.NO_PERMISSION;
            }
        } else if (record.category() != Category.FOLLOWER
                && TwohCorpseLimits.limitsFor(caster, id("revive")).number("general_targets", 1) == 0) {
            return Check.NO_PERMISSION;
        }

        if (playerRecord) {
            if (death.playerMode() != GameType.SURVIVAL && death.playerMode() != GameType.ADVENTURE) {
                return Check.DISABLED;
            }
            if (target == null || target.connection == null || target.hasDisconnected()) {
                return Check.OFFLINE;
            }
        }

        AABB bounds = target != null ? target.getDimensions(Pose.STANDING).makeBoundingBox(Vec3.ZERO)
                : type.getDimensions().makeBoundingBox(Vec3.ZERO);
        return OverwritePosition.find(level, caster.position(), bounds, target) != null ? Check.OK : Check.NO_SPACE;
    }

    /**
     * Runs after the caller's operation, permission and soul checks. Drops and records are committed only
     * once there is a returned body. A spawn refusal leaves the death record and its ground drops available.
     */
    public static Check restore(ServerPlayer caster, DeadRecord requested) {
        return restore(caster, requested, new ArrayList<>());
    }

    public static Check restore(ServerPlayer caster, DeadRecord requested, List<Integer> returningDropEntityIds) {
        return restore(caster, requested, returningDropEntityIds, caster.serverLevel().getServer().isHardcore());
    }

    static Check restore(ServerPlayer caster, DeadRecord requested, List<Integer> returningDropEntityIds,
            boolean hardcore) {
        Check allowed = check(caster, requested, hardcore);
        if (allowed != Check.OK) {
            return allowed;
        }
        UUID identity = requested.identity();
        if (!RESTORING.add(identity)) {
            return Check.FAILED;
        }
        try {
            ServerLevel level = caster.serverLevel();
            ReviveRecords records = ReviveRecords.get(level.getServer());
            DeadRecord record = records.findDead(caster.getUUID(), requested.id());
            if (record == null) {
                return Check.MISSING;
            }
            DeathData death = records.death(record.deathId());
            if (death == null) {
                return Check.MISSING;
            }

            LivingEntity body;
            if (record.category() == Category.PLAYER) {
                ServerPlayer player = level.getServer().getPlayerList().getPlayer(identity);
                if (player == null) {
                    return Check.OFFLINE;
                }
                Vec3 position = OverwritePosition.find(level, caster.position(),
                        player.getDimensions(Pose.STANDING).makeBoundingBox(Vec3.ZERO), player);
                if (position == null) {
                    return Check.NO_SPACE;
                }
                body = restorePlayer(player, level, position, death.playerMode(), record.snapshot());
            } else {
                body = restoreMob(caster, level, record.snapshot(), death);
            }
            if (body == null) {
                return Check.FAILED;
            }

            records.markBack(identity);
            List<String> returned = returnDrops(body, death, returningDropEntityIds);
            Entity representation = ConversionService.onRevived(body, death.conversionId());
            // A replacement is a vessel, which can use a LivingEntity class for an object form.
            if (representation instanceof LivingEntity living && living == body) {
                if (record.category() == Category.GENERAL && living instanceof Mob mob
                        && (!isBoss(record, death) || TwohConfig.allowBossWill())) {
                    LivingOverwriteHandlers.bondRevived(caster, mob);
                }
                OverwriteMarks.contact(caster, living);
            }
            if (!TwohConfig.SERVER.isLoaded() || TwohConfig.OVERWRITE_LOG.get()) {
                Entity restored = representation != null ? representation : body;
                LOGGER.info("[TWOH-OVERWRITE] {} ({}) revived {} ({}) from record {} at {} {}. Returned drops {}",
                        caster.getGameProfile().getName(), caster.getUUID(), restored.getDisplayName().getString(), identity,
                        record.id(), level.dimension().location(), restored.position(), returned);
            }
            return Check.OK;
        } finally {
            RESTORING.remove(identity);
        }
    }

    private static boolean isBoss(DeadRecord record, DeathData death) {
        return ((record.snapshot().kindBits() | death.kindBits()) & ReviveSnapshot.BOSS) != 0;
    }

    @Nullable
    private static LivingEntity restoreMob(ServerPlayer caster, ServerLevel level, ReviveSnapshot snapshot,
            DeathData death) {
        CompoundTag tag = snapshot.mobTag(death.overlay());
        tag.putString("id", snapshot.type().toString());
        tag.put("Pos", coordinates(caster.position()));
        tag.put("Motion", coordinates(Vec3.ZERO));
        tag.putFloat("Health", revivedHealth(snapshot, snapshot.maxHealth()));
        tag.remove("DeathTime");
        tag.remove("HurtTime");
        tag.remove("HurtByTimestamp");
        tag.remove("Air");
        tag.remove("Fire");
        tag.remove("HasVisualFire");
        tag.remove("TicksFrozen");
        tag.remove("FallDistance");
        tag.remove("Passengers");
        tag.putBoolean("OnGround", true);

        Entity loaded;
        try {
            loaded = EntityType.create(tag, level).orElse(null);
        } catch (RuntimeException exception) {
            LOGGER.warn("[TWOH-OVERWRITE] Could not load revived entity {}", snapshot.type(), exception);
            return null;
        }

        if (!(loaded instanceof LivingEntity body) || loaded instanceof ServerPlayer || !body.isAlive()
                || !snapshot.identity().equals(body.getUUID()) || !DeathPossessions.of(body).isEmpty()) {
            return null;
        }
        body.refreshDimensions();
        Vec3 position = OverwritePosition.find(level, caster.position(),
                body.getDimensions(Pose.STANDING).makeBoundingBox(Vec3.ZERO), body);
        if (position == null) {
            return null;
        }
        body.moveTo(position, body.getYRot(), body.getXRot());
        body.setAirSupply(body.getMaxAirSupply());
        body.setData(REVIVED, true);
        return level.addFreshEntity(body) ? body : null;
    }

    private static float revivedHealth(ReviveSnapshot snapshot, float maxHealth) {
        double fraction = OverwriteDefinitions.current().tuning().revive().minHealthFraction();
        return Math.max(snapshot.health(), (float) (fraction * maxHealth));
    }

    private static ListTag coordinates(Vec3 point) {
        ListTag result = new ListTag();
        result.add(DoubleTag.valueOf(point.x));
        result.add(DoubleTag.valueOf(point.y));
        result.add(DoubleTag.valueOf(point.z));
        return result;
    }

    private static void onRespawnPosition(PlayerRespawnPositionEvent event) {
        RespawnPoint point = RESPAWN_POINTS.get(event.getEntity());
        if (point != null) {
            event.setDimensionTransition(point.transition());
        }
    }

    @Nullable
    private static ServerPlayer restorePlayer(ServerPlayer player, ServerLevel level, Vec3 position, GameType mode,
            ReviveSnapshot snapshot) {
        RespawnPoint point = new RespawnPoint(level, position, player.getYRot(), player.getXRot());
        if (!player.isAlive()) {
            if (player.gameMode.getGameModeForPlayer() != mode) {
                player.setGameMode(mode);
                if (player.gameMode.getGameModeForPlayer() != mode) {
                    return null;
                }
            }
            ServerPlayer deadPlayer = player;
            RESPAWN_POINTS.put(deadPlayer, point);
            try {
                player = level.getServer().getPlayerList().respawn(deadPlayer, false, Entity.RemovalReason.KILLED);
                player.connection.player = player;
            } finally {
                RESPAWN_POINTS.remove(deadPlayer);
            }
        } else {
            RespawnPoint original = new RespawnPoint(player.serverLevel(), player.position(), player.getYRot(),
                    player.getXRot());
            if (!movePlayer(player, point)) {
                return null;
            }
            player.setGameMode(mode);
            if (player.gameMode.getGameModeForPlayer() != mode) {
                movePlayer(player, original);
                return null;
            }
        }
        CompoundTag tag = snapshot.tag();
        player.getFoodData().setFoodLevel(tag.getInt("foodLevel"));
        player.getFoodData().setSaturation(tag.getFloat("foodSaturationLevel"));
        player.removeAllEffects();
        ListTag effects = tag.getList("active_effects", Tag.TAG_COMPOUND);
        for (int i = 0; i < effects.size(); i++) {
            MobEffectInstance effect = MobEffectInstance.load(effects.getCompound(i));
            if (effect != null) {
                player.addEffect(effect);
            }
        }
        player.setHealth(revivedHealth(snapshot, player.getMaxHealth()));
        return player;
    }

    private static boolean movePlayer(ServerPlayer player, RespawnPoint point) {
        player.setCamera(player);
        player.stopRiding();
        if (player.serverLevel() == point.level()) {
            player.teleportTo(point.level(), point.position().x, point.position().y, point.position().z,
                    point.yaw(), point.pitch());
            return true;
        }
        return player.changeDimension(point.transition()) == player;
    }

    private static List<String> returnDrops(LivingEntity body, DeathData death, List<Integer> returningDropEntityIds) {
        List<String> returned = new ArrayList<>();
        for (Drop drop : death.drops()) {
            ServerLevel level = body.getServer().getLevel(drop.item().dimension());
            if (level == null || !(level.getEntity(drop.item().uuid()) instanceof ItemEntity item)
                    || !item.isAlive() || item.getItem().isEmpty() || StandProof.protects(item.getItem())) {
                continue;
            }
            CompoundTag stamp = item.getPersistentData().getCompound(DROP_KEY);
            if (!stamp.hasUUID("Death") || !death.id().equals(stamp.getUUID("Death"))
                    || !stamp.contains("Slot", Tag.TAG_INT) || stamp.getInt("Slot") != drop.slot()) {
                continue;
            }

            item.getPersistentData().remove(DROP_KEY);
            if (drop.slot() < 0) {
                continue;
            }
            ItemStack ground = item.getItem();
            int available = Math.min(ground.getCount(), drop.count());
            ItemStack offered = ground.split(available);
            ItemStack remainder = DeathPossessions.insert(body, drop.slot(), offered);
            ground.grow(remainder.getCount());
            int moved = available - remainder.getCount();
            if (moved > 0) {
                returned.add(item.getUUID() + " x" + moved);
                if (level == body.level() && returningDropEntityIds.size() < rotp.addons.twoh.net.OverwriteFxPayload.MAX_RETURNING_DROPS) {
                    returningDropEntityIds.add(item.getId());
                }
            }
            if (ground.isEmpty()) {
                item.discard();
            } else {
                item.setItem(ground.copy());
            }
        }
        return returned;
    }
}

