package rotp.addons.twoh;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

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
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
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
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Codec<Long> NONNEGATIVE_LONG = Codec.LONG.xmap(value -> Math.max(0L, value), value -> value);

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
    private static final Supplier<AttachmentType<UUID>> CREATED = ATTACHMENTS.register("created",
            () -> AttachmentType.builder(() -> Util.NIL_UUID).serialize(UUIDUtil.STRING_CODEC).build());
    private static final Supplier<AttachmentType<UUID>> REALM_BOUND = ATTACHMENTS.register("realm_bound",
            () -> AttachmentType.builder(() -> Util.NIL_UUID).serialize(UUIDUtil.STRING_CODEC).build());

    /** Who brought this body back, and what that cost. */
    private record Revival(UUID reviver, long price) {
        private static final Codec<Revival> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.STRING_CODEC.fieldOf("reviver").forGetter(Revival::reviver),
                NONNEGATIVE_LONG.fieldOf("price").forGetter(Revival::price)).apply(instance, Revival::new));
    }

    private static final Supplier<AttachmentType<Revival>> REVIVAL = ATTACHMENTS.register("revival",
            () -> AttachmentType.builder(() -> new Revival(Util.NIL_UUID, Long.MAX_VALUE)).serialize(Revival.CODEC).build());

    private TwohSoulEnergy() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, TwohSoulEnergy::onDeath);
        NeoForge.EVENT_BUS.addListener((LivingConversionEvent.Post event) -> carryRevival(event.getEntity(), event.getOutcome()));
        NeoForge.EVENT_BUS.addListener(TwohSoulEnergy::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(TwohSoulEnergy::onLogin);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, TwohSoulEnergy::onRespawn);
    }

    public static long get(LivingEntity holder) {
        return holder.getExistingData(ENERGY).orElse(0L);
    }

    public static long set(LivingEntity holder, long value) {
        long previous = get(holder);
        if (holder.level().isClientSide()) {
            return previous;
        }
        long balance = Math.max(0L, value);
        if (balance != previous) {
            holder.setData(ENERGY, balance);
            if (holder instanceof ServerPlayer owner) {
                TwohPayloads.sendSoul(owner, balance, balance - previous);
            }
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

    /** Persistent completion marker, including when the server grants zero souls. */
    public static boolean hasAscended(LivingEntity holder) {
        return holder.getExistingData(ASCENSION_GRANTED).orElse(false);
    }

    /** Called after a successful ascension. Respawn and repeated calls keep the grant claimed. */
    public static boolean grantAscension(LivingEntity holder) {
        if (holder.level().isClientSide() || !TwohConfig.enabled() || !TheWorldOverHeavenAddon.isTwoh(holder)
                || hasAscended(holder)) {
            return false;
        }
        holder.setData(ASCENSION_GRANTED, true);
        grant(holder, TwohConfig.ASCENSION_SOULS.get());
        return true;
    }

    /** A cost already scaled by {@link #scaledCost(double)}. */
    public static boolean trySpend(LivingEntity holder, long cost) {
        long balance = get(holder);
        if (holder.level().isClientSide() || cost < 0 || cost > balance) {
            return false;
        }
        set(holder, balance - cost);
        return true;
    }

    public static long scaledCost(double baseCost) {
        return (long) Math.ceil(Math.max(0.0, baseCost) * TwohConfig.SOUL_COST_MULTIPLIER.get());
    }

    /** Whether it is of a people that talks, trades or barters, by what its mod makes it of. */
    public static boolean isHumanoid(LivingEntity being) {
        return being instanceof Npc || being instanceof AbstractPiglin;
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
        if (isHumanoid(living) || living.getType().is(SinnerQuotas.SINNERS)) {
            return 2.0;
        }
        return living instanceof Enemy ? 1.5 : 1.0;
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

    public static void clearRealmBound(Entity entity) {
        if (!entity.level().isClientSide()) {
            entity.removeData(REALM_BOUND);
        }
    }

    public static Optional<UUID> realmBinding(Entity entity) {
        return entity.getExistingData(REALM_BOUND);
    }

    public static void markRevival(LivingEntity body, ServerPlayer reviver, long price) {
        body.setData(REVIVAL, new Revival(reviver.getUUID(), price));
    }

    /** For a body that takes the place of another. */
    public static void carryRevival(LivingEntity former, LivingEntity replacement) {
        former.getExistingData(REVIVAL).ifPresent(revival -> replacement.setData(REVIVAL, revival));
    }

    private static void onDeath(LivingDeathEvent event) {
        DamageSource source = event.getSource();
        boolean erased = source.is(ERASE_DAMAGE);
        boolean executed = source.is(TwohExecution.DAMAGE);
        TwohAnnihilation.onDeath(event);
        boolean eroded = TwohErosion.finishDeath(event, !erased && !executed);
        if (erased || eroded && !executed) {
            return;
        }
        Player killer = SinnerVessels.responsiblePlayer(source);
        if (killer != null) {
            credit(event.getEntity(), killer, source,
                    source.is(OVERWRITE_DAMAGE) || source.is(ValueOverwrites.HARM_DAMAGE), false);
        }
    }

    static void credit(LivingEntity victim, Player killer, DamageSource source, boolean overwrite, boolean corpse) {
        if (!(victim.level() instanceof ServerLevel) || !TwohConfig.enabled()
                || killer == victim || !TheWorldOverHeavenAddon.isTwoh(killer)) {
            return;
        }
        long income = killValue(victim, killer, overwrite);
        if (income > 0) {
            add(killer, income);
            if (!source.is(TwohExecution.DAMAGE)
                    && (source.is(DARK_ENERGY) || BossLikeEntities.is(victim) || victim instanceof Player)) {
                TwohAttacks.sendErosionWisp(victim, killer, corpse);
            }
        }
    }

    /** Whoever kills a body they brought back themselves gets no more than bringing it back cost them. */
    static long killValue(LivingEntity victim, Player killer, boolean overwrite) {
        long value = killValue(victim, overwrite);
        return victim.getExistingData(REVIVAL).filter(revival -> revival.reviver().equals(killer.getUUID()))
                .map(revival -> Math.min(value, revival.price())).orElse(value);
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
        return cost.creditedIncome(base, overwrite, false, TwohConfig.SOUL_GAIN_MULTIPLIER.get());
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
        if (isHumanoid(victim)) {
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
        long interval = TwohCorpsePower.of(player).passiveSoulIntervalTicks(base);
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
            TwohPayloads.sendSoul(owner, get(owner), 0);
        }
    }
}
