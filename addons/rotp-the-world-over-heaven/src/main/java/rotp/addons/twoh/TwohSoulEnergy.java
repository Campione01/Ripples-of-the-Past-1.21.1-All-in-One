package rotp.addons.twoh;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;

import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.IncomeFloors;
import rotp.addons.twoh.overwrite.OverwriteCost.IncomeKind;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.ValueOverwrites;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandPower;

public final class TwohSoulEnergy {
    public static final ResourceKey<DamageType> OVERWRITE_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("overwrite"));
    public static final ResourceKey<DamageType> ERASE_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("erase"));

    private static final TagKey<DamageType> DARK_ENERGY =
            TagKey.create(Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("dark_energy"));
    private static final TagKey<EntityType<?>> CONSTRUCTS =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("soul_constructs"));
    private static final TagKey<EntityType<?>> HUMANOIDS =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("soul_humanoids"));
    private static final long PLAYER_VICTIM_COOLDOWN = 10 * 60 * 20L;
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Codec<Long> NONNEGATIVE_LONG = Codec.LONG.xmap(value -> Math.max(0L, value), value -> value);
    private static final Codec<Map<UUID, Long>> PLAYER_KILL_TIMES = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG);

    private static final Supplier<AttachmentType<Long>> ENERGY = ATTACHMENTS.register("soul_energy",
            () -> AttachmentType.builder(() -> 0L).serialize(NONNEGATIVE_LONG).copyOnDeath().build());
    private static final Supplier<AttachmentType<Boolean>> ASCENSION_GRANTED = ATTACHMENTS.register("ascension_souls_granted",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).copyOnDeath().build());
    // Numeric NBT also reads saved progress from before effective ticks could be fractional.
    private static final Supplier<AttachmentType<Double>> PASSIVE_TICKS =
            ATTACHMENTS.register("soul_passive_ticks",
                    () -> AttachmentType.builder(() -> 0.0)
                            .serialize(Codec.DOUBLE.xmap(value -> Math.max(0.0, value), value -> value))
                            .copyOnDeath().build());
    private static final Supplier<AttachmentType<Boolean>> REDUCED_YIELD =
            ATTACHMENTS.register("soul_reduced_yield",
                    () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).copyOnDeath().build());
    private static final Supplier<AttachmentType<Map<UUID, Long>>> RECENT_KILLERS =
            ATTACHMENTS.register("soul_recent_killers",
                    () -> AttachmentType.<Map<UUID, Long>>builder(Map::of).serialize(PLAYER_KILL_TIMES).copyOnDeath().build());
    private static final Supplier<AttachmentType<UUID>> CREATED = ATTACHMENTS.register("created",
            () -> AttachmentType.builder(() -> Util.NIL_UUID).serialize(UUIDUtil.STRING_CODEC).build());
    private static final Supplier<AttachmentType<UUID>> REALM_BOUND = ATTACHMENTS.register("realm_bound",
            () -> AttachmentType.builder(() -> Util.NIL_UUID).serialize(UUIDUtil.STRING_CODEC).build());

    private TwohSoulEnergy() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, TwohSoulEnergy::onDeath);
        NeoForge.EVENT_BUS.addListener(TwohSoulEnergy::onFinalizeSpawn);
        NeoForge.EVENT_BUS.addListener(TwohSoulEnergy::onJoinLevel);
        NeoForge.EVENT_BUS.addListener(TwohSoulEnergy::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(TwohSoulEnergy::onLogin);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, TwohSoulEnergy::onRespawn);
    }

    public static long get(LivingEntity holder) {
        return holder.getExistingData(ENERGY).orElse(0L);
    }

    public static long set(LivingEntity holder, long value) {
        return set(holder, value, null);
    }

    private static long set(LivingEntity holder, long value, @Nullable TwohTimeStop.Drain purchase) {
        long previous = get(holder);
        if (holder.level().isClientSide()) {
            return previous;
        }
        long balance = Math.max(0L, value);
        if (balance != previous) {
            holder.setData(ENERGY, balance);
        }
        if ((balance != previous || purchase != null) && holder instanceof ServerPlayer owner) {
            TwohPayloads.sendSoul(owner, balance, balance - previous, purchase);
        }
        return balance;
    }

    /** Applies an exact signed change, saturating in either direction. */
    public static long add(LivingEntity holder, long delta) {
        long balance = get(holder);
        long boundedDelta = Math.clamp(delta, -balance, Long.MAX_VALUE - balance);
        return set(holder, balance + boundedDelta);
    }

    /** Awards earned souls according to the server's gain multiplier. */
    public static long grant(LivingEntity holder, long amount) {
        if (!TwohConfig.enabled()) {
            return get(holder);
        }
        double multiplier = TwohConfig.SOUL_GAIN_MULTIPLIER.get();
        return add(holder, Math.round(Math.max(0L, amount) * multiplier));
    }

    /** Called after a successful ascension. Regression, respawn and repeated calls keep the grant claimed. */
    public static boolean grantAscension(LivingEntity holder) {
        if (holder.level().isClientSide() || !TwohConfig.enabled() || !TheWorldOverHeavenAddon.isTwoh(holder)
                || holder.getExistingData(ASCENSION_GRANTED).orElse(false)) {
            return false;
        }
        holder.setData(ASCENSION_GRANTED, true);
        grant(holder, TwohConfig.ASCENSION_SOULS.get());
        return true;
    }

    /** A cost already scaled by {@link #scaledCost(double)}. */
    public static boolean trySpend(LivingEntity holder, long cost) {
        return trySpend(holder, cost, null);
    }

    static boolean trySpend(LivingEntity holder, long cost, @Nullable TwohTimeStop.Drain purchase) {
        long balance = get(holder);
        if (holder.level().isClientSide() || cost < 0 || cost > balance) {
            return false;
        }
        set(holder, balance - cost, purchase);
        return true;
    }

    public static long scaledCost(double baseCost) {
        return (long) Math.ceil(Math.max(0.0, baseCost) * TwohConfig.SOUL_COST_MULTIPLIER.get());
    }

    public static double targetFactor(LivingEntity caster, Entity target) {
        if (target == caster || !(target instanceof LivingEntity living)) {
            return 0.5;
        }
        if (isBoss(living.getType())) {
            return 10.0;
        }
        if (StandSlots.holdsAnyStand(living)) {
            return 6.0;
        }
        if (living instanceof Player) {
            return 4.0;
        }
        if (living.getType().is(HUMANOIDS) || living.getType().is(SinnerQuotas.SINNERS)) {
            return 2.0;
        }
        return living instanceof Enemy ? 1.5 : 1.0;
    }

    /** Legacy marker for entities with reduced yield, including artificial spawns. */
    public static void markRevived(LivingEntity entity) {
        if (!entity.level().isClientSide()) {
            entity.setData(REDUCED_YIELD, true);
        }
    }

    public static void markCreated(Entity entity, UUID owner) {
        if (!entity.level().isClientSide()) {
            entity.setData(CREATED, owner);
        }
    }

    public static Optional<UUID> createdBy(Entity entity) {
        return entity.getExistingData(CREATED);
    }

    public static void markRealmBound(Entity entity, UUID session) {
        if (!entity.level().isClientSide()) {
            entity.setData(REALM_BOUND, session);
        }
    }

    public static Optional<UUID> realmBinding(Entity entity) {
        return entity.getExistingData(REALM_BOUND);
    }

    private static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (isArtificialSpawn(event.getSpawnType())) {
            markSpawnedFromEggOrSpawner(event.getEntity());
        }
    }

    // The spawn reason also covers EntityType.spawn callers and existing NeoForge mob saves.
    private static void onJoinLevel(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Mob mob
                && isArtificialSpawn(mob.getSpawnType())) {
            markSpawnedFromEggOrSpawner(mob);
        }
    }

    public static void markSpawnedFromEggOrSpawner(Entity entity) {
        entity.getSelfAndPassengers().forEach(spawned -> {
            if (spawned instanceof LivingEntity living) {
                markRevived(living);
            }
        });
    }

    private static boolean isArtificialSpawn(MobSpawnType reason) {
        return MobSpawnType.isSpawner(reason) || reason == MobSpawnType.SPAWN_EGG || reason == MobSpawnType.DISPENSER;
    }

    private static void onDeath(LivingDeathEvent event) {
        DamageSource source = event.getSource();
        boolean erased = source.is(ERASE_DAMAGE);
        if (TwohErosion.finishDeath(event, !erased) || erased) {
            return;
        }
        Player killer = SinnerVessels.responsiblePlayer(source);
        if (killer != null) {
            credit(event.getEntity(), killer, source,
                    source.is(OVERWRITE_DAMAGE) || source.is(ValueOverwrites.HARM_DAMAGE), false);
        }
    }

    static void credit(LivingEntity victim, Player killer, DamageSource source, boolean overwrite, boolean corpse) {
        if (!(victim.level() instanceof ServerLevel level) || !TwohConfig.enabled()
                || killer == victim || !TheWorldOverHeavenAddon.isTwoh(killer)) {
            return;
        }
        long income = killValue(victim, overwrite);
        long now = level.getServer().overworld().getGameTime();
        if (income > 0 && (!(victim instanceof Player) || recordPlayerKill(victim, killer.getUUID(), now))) {
            add(killer, income);
            if (source.is(DARK_ENERGY) || BossLikeEntities.is(victim) || victim instanceof Player) {
                TwohAttacks.sendErosionWisp(victim, killer, corpse);
            }
        }
    }

    static boolean recordPlayerKill(LivingEntity victim, UUID killer, long now) {
        Map<UUID, Long> previousKills = victim.getExistingData(RECENT_KILLERS).orElseGet(Map::of);
        long oldest = now - PLAYER_VICTIM_COOLDOWN;
        Long previous = previousKills.get(killer);
        if (previous != null && previous > oldest) {
            return false;
        }
        Map<UUID, Long> updated = new HashMap<>(previousKills);
        updated.values().removeIf(killTime -> killTime <= oldest);
        updated.put(killer, now);
        victim.setData(RECENT_KILLERS, updated);
        return true;
    }

    static long killValue(LivingEntity victim, boolean overwrite) {
        if (victim.hasData(REALM_BOUND)) {
            return 0L;
        }
        OverwriteCost cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
        StandPower stand = StandSlots.powers(victim).stream().filter(StandPower::hasPower).findFirst().orElse(null);
        boolean hasStand = stand != null;
        double strength = hasStand ? stand.getPowerType().getStandStats().power(stand.getStatsDevelopment()) : 0.0;
        var floors = new IncomeFloors(TwohConfig.SOUL_FLOOR_MONSTER.get(), TwohConfig.SOUL_FLOOR_PLAYER.get(),
                TwohConfig.SOUL_FLOOR_STAND_USER.get(), TwohConfig.SOUL_FLOOR_BOSS.get());
        long base = cost.soulIncome(incomeKind(victim, hasStand), attribute(victim, Attributes.MAX_HEALTH),
                attribute(victim, Attributes.ARMOR), attribute(victim, Attributes.ATTACK_DAMAGE), hasStand, strength,
                hasStand ? stand.getResolveLevel() : 0, floors);
        boolean reduced = victim.getExistingData(REDUCED_YIELD).orElse(false) || victim.hasData(CREATED)
                || ReviveService.isRevived(victim);
        return cost.creditedIncome(base, overwrite, reduced, false, TwohConfig.SOUL_GAIN_MULTIPLIER.get());
    }

    private static double attribute(LivingEntity victim, Holder<Attribute> attribute) {
        var value = victim.getAttribute(attribute);
        return value == null ? 0.0 : value.getValue();
    }

    private static IncomeKind incomeKind(LivingEntity victim, boolean hasStand) {
        EntityType<?> type = victim.getType();
        if (BossLikeEntities.is(type)) {
            return IncomeKind.BOSS;
        }
        if (hasStand) {
            return IncomeKind.STAND_USER;
        }
        if (victim instanceof Player) {
            return IncomeKind.PLAYER;
        }
        if (type.is(SinnerQuotas.SINNERS)) {
            return IncomeKind.SINNER;
        }
        if (type.is(CONSTRUCTS)) {
            return IncomeKind.CONSTRUCT;
        }
        if (type.is(HUMANOIDS)) {
            return IncomeKind.HUMANOID;
        }
        return victim instanceof Enemy ? IncomeKind.MONSTER : IncomeKind.OTHER;
    }

    private static boolean isBoss(EntityType<?> type) {
        return type == EntityType.WARDEN || type.is(Tags.EntityTypes.BOSSES);
    }

    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive()
                || !TwohConfig.enabled() || !TheWorldOverHeavenAddon.isTwoh(player)) {
            return;
        }
        long base = 20L * TwohConfig.value(TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS);
        long interval = Math.max(base / 4, Math.round(TwohCorpsePower.of(player).scaled(base, -160)));
        double carried = player.getExistingData(PASSIVE_TICKS).orElse(0.0);
        // A shortened interval can make at most one of the previously pending awards due.
        if (carried >= interval) {
            carried = interval - 1.0;
        }
        double elapsed = carried + RealmHomeField.soulRegenFactor(player);
        if (elapsed < interval) {
            player.setData(PASSIVE_TICKS, elapsed);
            return;
        }
        long awards = (long) (elapsed / interval);
        player.setData(PASSIVE_TICKS, Double.isFinite(elapsed) ? elapsed % interval : 0.0);
        // Preserve the rounding of the original one-soul award when several intervals settle together.
        long soulsPerAward = Math.round(TwohConfig.SOUL_GAIN_MULTIPLIER.get());
        if (soulsPerAward > 0) {
            long gain = awards > Long.MAX_VALUE / soulsPerAward ? Long.MAX_VALUE : awards * soulsPerAward;
            add(player, gain);
        }
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        sync(event.getEntity());
    }

    private static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        sync(event.getEntity());
    }

    private static void sync(Player player) {
        if (player instanceof ServerPlayer owner) {
            sync(owner);
        }
    }

    static void sync(ServerPlayer owner) {
        TwohPayloads.sendSoul(owner, get(owner), 0);
    }
}
