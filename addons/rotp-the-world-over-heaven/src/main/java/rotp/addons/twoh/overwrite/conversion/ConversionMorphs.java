package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.addons.twoh.overwrite.conversion.traits.MorphTraits;
import rotp.addons.twoh.overwrite.conversion.species.MorphSpecies;
import rotp.addons.twoh.overwrite.conversion.species.MorphSpeciesSync;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.addons.twoh.overwrite.conversion.relations.MorphRelations;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.sinner.SinnerVessels;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE;
import static rotp.addons.twoh.overwrite.conversion.ConversionMorphTraits.Trait.FALL_IMMUNITY;
import static rotp.addons.twoh.overwrite.conversion.ConversionMorphTraits.Trait.FIRE_IMMUNITY;
import static rotp.addons.twoh.overwrite.conversion.ConversionMorphTraits.Trait.FLIGHT;
import static rotp.addons.twoh.overwrite.conversion.ConversionMorphTraits.Trait.FREEZE_IMMUNITY;
import static rotp.addons.twoh.overwrite.conversion.ConversionMorphTraits.Trait.WATER_BREATHING;

/** Applies the gameplay properties of a TWOH-owned PlayerForms morph. */
@EventBusSubscriber(modid = "rotp_twoh")
public final class ConversionMorphs {
    public static final ResourceLocation SOURCE = id("conversion");

    /** Empty by itself; for data packs. */
    private static final TagKey<EntityType<?>> FORBIDDEN = TagKey.create(Registries.ENTITY_TYPE, id("overwrite/morph_forbidden"));
    private static final List<Holder<Attribute>> FORM_ATTRIBUTES = List.of(Attributes.MAX_HEALTH, Attributes.MOVEMENT_SPEED,
            Attributes.ATTACK_DAMAGE, Attributes.ARMOR, Attributes.KNOCKBACK_RESISTANCE, Attributes.STEP_HEIGHT,
            Attributes.FLYING_SPEED, Attributes.SCALE);
    /**
     * Speeds the form sets under every multiplier, as a species' own value is for a mob: sprinting, speed effects and a
     * time-flow field (the core's ADD_MULTIPLIED_TOTAL) still scale it. An exact total here undid them every tick, so a
     * Warden form crossed a x4 field at its own pace (M6).
     */
    private static final List<Holder<Attribute>> UNDER_MULTIPLIERS = List.of(Attributes.MOVEMENT_SPEED,
            Attributes.FLYING_SPEED);
    private static final ResourceLocation FLIGHT_MODIFIER = id("form/creative_flight");
    private static final String FLIGHT_SPEED_BACKUP = "rotp_twoh:form_flight_speed_backup";
    private static final String FLIGHT_SPEED_APPLIED = "rotp_twoh:form_flight_speed_applied";
    private static final float DEFAULT_PLAYER_FLIGHT_SPEED = 0.05F;
    private static final int RETALIATION_TICKS = 100;
    private static final Map<Mob, Retaliation> RETALIATION = new WeakHashMap<>();

    private ConversionMorphs() {}

    static boolean hasForm(ServerPlayer player) {
        return ownedForm(player) != null;
    }

    /** Whether the body's form sets this attribute itself, so that another write on it does not last a tick. */
    public static boolean decides(LivingEntity body, ResourceLocation attribute, boolean flat) {
        return body instanceof ServerPlayer player && hasForm(player) && FORM_ATTRIBUTES.stream().anyMatch(set ->
                set.is(attribute) && (flat || !UNDER_MULTIPLIERS.contains(set)));
    }

    public static boolean canApply(ServerPlayer player, EntityType<?> type) {
        return prepare(player, type) != null;
    }

    public static boolean apply(ServerPlayer player, EntityType<?> type, boolean permanent) {
        var modifiers = prepare(player, type);
        if (modifiers == null || !PlayerForms.set(player, new PlayerForms.Form(SOURCE, type, true, permanent))) {
            return false;
        }
        float healthFraction = healthFraction(player);
        install(modifiers);
        FormReach.fit(player);
        updateTraits(player, type);
        MorphTraits.onFormChanged(player);
        MorphSpeciesSync.refresh(player);
        player.setHealth(healthFraction * player.getMaxHealth());
        player.refreshDimensions();
        return true;
    }

    public static boolean clear(ServerPlayer player) {
        if (ownedForm(player) == null) {
            return false;
        }
        float healthFraction = healthFraction(player);
        if (!PlayerForms.clear(player, SOURCE)) {
            return false;
        }
        removeProperties(player);
        MorphTraits.onFormChanged(player);
        MorphSpeciesSync.refresh(player);
        player.setHealth(healthFraction * player.getMaxHealth());
        player.refreshDimensions();
        return true;
    }

    /** Rebuilds the properties after cloning the player, or reconciles them with the loaded form. */
    public static void refresh(ServerPlayer player) {
        var form = ownedForm(player);
        if (form == null) {
            float healthFraction = healthFraction(player);
            if (removeProperties(player)) {
                player.setHealth(healthFraction * player.getMaxHealth());
                player.refreshDimensions();
            }
            return;
        }
        refreshOwned(player, form.entityType());
    }

    @Nullable
    private static List<ModifierChange> prepare(ServerPlayer player, EntityType<?> type) {
        if (!player.isAlive() || type == EntityType.PLAYER || !type.canSummon() || type.is(FORBIDDEN)
                || OverwriteEntityCatalogue.isPuppet(type, player.server.overworld())
                || PlayerForms.form(player).filter(form -> !SOURCE.equals(form.source())).isPresent()) {
            return null;
        }
        if (!MorphSpecies.resolve(player.serverLevel(), type).allowed()) {
            return null;
        }
        return plan(player, type);
    }

    @Nullable
    private static PlayerForms.Form ownedForm(ServerPlayer player) {
        return PlayerForms.form(player).filter(form -> SOURCE.equals(form.source())).orElse(null);
    }

    private static void refreshOwned(ServerPlayer player, EntityType<?> type) {
        var maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        boolean restoringHealth = maxHealth != null && maxHealth.getModifier(modifierId(Attributes.MAX_HEALTH)) == null;
        float previousHealth = player.getHealth();
        float healthFraction = healthFraction(player);
        float scale = player.getScale();
        var changes = plan(player, type);
        if (changes != null && !changes.isEmpty()) {
            install(changes);
            player.setHealth(restoringHealth ? healthFraction * player.getMaxHealth() : previousHealth);
            if (scale != player.getScale()) {
                player.refreshDimensions();
            }
        }
        FormReach.fit(player);
        updateTraits(player, type);
    }

    @Nullable
    private static List<ModifierChange> plan(ServerPlayer player, EntityType<?> type) {
        AttributeSupplier defaults = defaults(type);
        if (defaults == null) {
            return null;
        }
        List<ModifierChange> changes = new ArrayList<>();
        for (var attribute : FORM_ATTRIBUTES) {
            var instance = player.getAttribute(attribute);
            if (instance == null) {
                return null;
            }
            double desired = defaultValue(defaults, attribute);
            double bossCap = TwohConfig.value(TwohConfig.MORPH_BOSS_MAX_HEALTH);
            if (attribute == Attributes.MAX_HEALTH && bossCap > 0
                    && type.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,
                        ResourceLocation.parse("c:bosses")))) {
                desired = Math.min(desired, bossCap);
            }
            if (attribute == Attributes.ATTACK_DAMAGE) {
                // Of the kind that is asked for: while the form is only being taken, the player still wears the one before.
                double own = desired;
                desired = MorphSpecies.resolve(player.serverLevel(), type).trait("attack")
                        .map(value -> value.number("damage", own)).orElse(own);
            }
            desired = MorphTraits.formAttribute(player, attribute, desired);
            var key = modifierId(attribute);
            var current = instance.getModifier(key);
            if (UNDER_MULTIPLIERS.contains(attribute)) {
                var modifier = underMultipliers(instance, key, desired);
                if (modifier == null) {
                    return null;
                }
                if (current == null || !closeEnough(modifier.amount(), current.amount())) {
                    changes.add(new ModifierChange(instance, modifier));
                }
                continue;
            }
            if (current != null && closeEnough(desired, instance.getValue())) {
                continue;
            }
            var modifier = exactModifier(instance, key, desired);
            if (modifier == null) {
                return null;
            }
            changes.add(new ModifierChange(instance, modifier));
        }
        return changes;
    }

    /** The form's value before the multipliers: the base and the other flat modifiers made up to {@code desired}. */
    @Nullable
    private static AttributeModifier underMultipliers(AttributeInstance instance, ResourceLocation key, double desired) {
        double flat = instance.getBaseValue();
        for (var other : instance.getModifiers(ADD_VALUE).values()) {
            if (!key.equals(other.id())) {
                flat += other.amount();
            }
        }
        double amount = desired - flat;
        return Double.isFinite(amount) ? new AttributeModifier(key, amount, ADD_VALUE) : null;
    }

    @Nullable
    private static AttributeModifier exactModifier(AttributeInstance instance, ResourceLocation key, double desired) {
        double base = instance.getBaseValue();
        for (var other : instance.getModifiers(ADD_VALUE).values()) {
            if (!key.equals(other.id())) {
                base += other.amount();
            }
        }
        double factor = 1.0;
        for (var other : instance.getModifiers(ADD_MULTIPLIED_BASE).values()) {
            factor += other.amount();
        }
        for (var other : instance.getModifiers(ADD_MULTIPLIED_TOTAL).values()) {
            factor *= 1.0 + other.amount();
        }
        if (!Double.isFinite(desired) || !Double.isFinite(factor)) {
            return null;
        }

        var probe = new AttributeInstance(instance.getAttribute(), ignored -> {});
        probe.replaceFrom(instance);
        probe.removeModifier(key);
        double amount = factor == 0.0 ? 0.0 : desired / factor - base;
        if (!Double.isFinite(amount)) {
            return null;
        }
        var modifier = new AttributeModifier(key, amount, ADD_VALUE);
        probe.addOrUpdateTransientModifier(modifier);
        if (!closeEnough(desired, probe.getValue()) && factor != 0.0) {
            amount += (desired - probe.getValue()) / factor;
            if (!Double.isFinite(amount)) {
                return null;
            }
            modifier = new AttributeModifier(key, amount, ADD_VALUE);
            probe.addOrUpdateTransientModifier(modifier);
        }
        return closeEnough(desired, probe.getValue()) ? modifier : null;
    }

    static boolean closeEnough(double expected, double actual) {
        return Math.abs(expected - actual) <= Math.max(1.0e-12, Math.ulp(expected) * 8.0);
    }

    private static void install(List<ModifierChange> changes) {
        for (var change : changes) {
            var modifier = change.modifier();
            var instance = change.instance();
            instance.removeModifier(modifier.id());
            // Vanilla reads attributes before clamping saved health to the loaded maximum.
            instance.addPermanentModifier(modifier);
        }
    }

    private static boolean removeProperties(ServerPlayer player) {
        boolean changed = false;
        for (var attribute : FORM_ATTRIBUTES) {
            var instance = player.getAttribute(attribute);
            changed |= instance != null && instance.removeModifier(modifierId(attribute));
        }
        changed |= FormReach.remove(player);
        updateFlight(player, false, DEFAULT_PLAYER_FLIGHT_SPEED);
        return changed;
    }

    private static void updateTraits(ServerPlayer player, EntityType<?> type) {
        boolean flight = ConversionMorphTraits.grants(player, type, FLIGHT);
        var defaults = flight ? defaults(type) : null;
        float flyingSpeed = defaults == null ? DEFAULT_PLAYER_FLIGHT_SPEED : (float) defaultValue(defaults, Attributes.FLYING_SPEED);
        updateFlight(player, flight, flyingSpeed);
        if (player.isOnFire() && ConversionMorphTraits.grants(player, type, FIRE_IMMUNITY)) {
            player.clearFire();
        }
        if (player.getTicksFrozen() != 0 && ConversionMorphTraits.grants(player, type, FREEZE_IMMUNITY)) {
            player.setTicksFrozen(0);
        }
    }

    private static void updateFlight(ServerPlayer player, boolean grant, float speed) {
        var ability = player.getAbilities();
        var data = player.getPersistentData();
        var attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        float previous = ability.getFlyingSpeed();
        boolean hasBackup = data.contains(FLIGHT_SPEED_BACKUP, Tag.TAG_ANY_NUMERIC);
        if (grant) {
            if (attribute != null && attribute.getModifier(FLIGHT_MODIFIER) == null) {
                attribute.addTransientModifier(new AttributeModifier(FLIGHT_MODIFIER, 1.0, ADD_VALUE));
            }
            if (!hasBackup || previous != data.getFloat(FLIGHT_SPEED_APPLIED)) {
                data.putFloat(FLIGHT_SPEED_BACKUP, previous);
            }
            data.putFloat(FLIGHT_SPEED_APPLIED, speed);
            if (previous != speed) {
                ability.setFlyingSpeed(speed);
                player.onUpdateAbilities();
            }
        } else {
            boolean removed = attribute != null && attribute.removeModifier(FLIGHT_MODIFIER);
            boolean restoreSpeed = hasBackup && previous == data.getFloat(FLIGHT_SPEED_APPLIED);
            if (restoreSpeed) {
                ability.setFlyingSpeed(data.getFloat(FLIGHT_SPEED_BACKUP));
            }
            if (hasBackup) {
                data.remove(FLIGHT_SPEED_BACKUP);
                data.remove(FLIGHT_SPEED_APPLIED);
            }
            boolean stopFlying = (removed || hasBackup) && ability.flying && !player.mayFly();
            if (stopFlying) {
                ability.flying = false;
            }
            if (restoreSpeed || stopFlying) {
                player.onUpdateAbilities();
            }
        }
    }

    private static float healthFraction(ServerPlayer player) {
        return Math.clamp(player.getHealth() / player.getMaxHealth(), 0.0F, 1.0F);
    }

    @SuppressWarnings("unchecked")
    @Nullable
    static AttributeSupplier defaults(EntityType<?> type) {
        return DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
    }

    private static double defaultValue(AttributeSupplier defaults, Holder<Attribute> attribute) {
        if (defaults.hasAttribute(attribute)) {
            return defaults.getValue(attribute);
        }
        // Non-attacking types have no attack value. Some flyers implement motion without a speed attribute.
        if (attribute.equals(Attributes.ATTACK_DAMAGE)) return 0.0;
        if (attribute.equals(Attributes.FLYING_SPEED)) return DEFAULT_PLAYER_FLIGHT_SPEED;
        return attribute.value().getDefaultValue();
    }

    static ResourceLocation modifierId(Holder<Attribute> attribute) {
        return id("form/" + attribute.unwrapKey().orElseThrow().location().getPath());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("rotp_twoh", path);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.isAlive()) {
            var form = ownedForm(player);
            if (form != null) {
                refreshOwned(player, form.entityType());
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBreathe(LivingBreatheEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && player.isEyeInFluidType(NeoForgeMod.WATER_TYPE.value()) && hasTrait(player, WATER_BREATHING)) {
            event.setCanBreathe(true);
        }
    }

    @SubscribeEvent
    public static void onCheckInvulnerability(EntityInvulnerabilityCheckEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var damage = event.getSource();
            if (damage.is(DamageTypeTags.IS_FIRE) && hasTrait(player, FIRE_IMMUNITY)
                    || damage.is(DamageTypeTags.IS_FREEZING) && hasTrait(player, FREEZE_IMMUNITY)
                    || damage.is(DamageTypeTags.IS_FALL) && hasTrait(player, FALL_IMMUNITY)) {
                event.setInvulnerable(true);
            }
        }
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && hasTrait(player, FALL_IMMUNITY)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Mob mob && deniesTarget(mob, event.getNewAboutToBeSetTarget())) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    @SubscribeEvent
    public static void onMobTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide() || !MorphRelations.anyoneTransformed()) {
            return;
        }
        if (deniesTarget(mob, mob.getTarget())) {
            mob.setTarget(null);
        }
        var brain = mob.getBrain();
        if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && deniesTarget(mob, brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null))) {
            brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        }
    }

    @SubscribeEvent
    public static void onMobDamaged(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide() && event.getNewDamage() > 0
                && SinnerVessels.responsiblePlayer(event.getSource()) instanceof ServerPlayer player
                && sameSpecies(mob, player)) {
            RETALIATION.put(mob, new Retaliation(player.getUUID(), mob.tickCount + RETALIATION_TICKS));
        }
    }

    private static boolean deniesTarget(Mob mob, @Nullable LivingEntity target) {
        if (!(target instanceof ServerPlayer player) || !sameSpecies(mob, player) || mob.getLastHurtByMob() == player) {
            return false;
        }
        var retaliation = RETALIATION.get(mob);
        return retaliation == null || mob.tickCount - retaliation.until() >= 0 || !retaliation.attacker().equals(player.getUUID());
    }

    private static boolean sameSpecies(Mob mob, ServerPlayer player) {
        var form = ownedForm(player);
        return form != null && form.entityType() == mob.getType();
    }

    private static boolean hasTrait(ServerPlayer player, ConversionMorphTraits.Trait trait) {
        var form = ownedForm(player);
        return form != null && ConversionMorphTraits.grants(player, form.entityType(), trait);
    }

    private record ModifierChange(AttributeInstance instance, AttributeModifier modifier) {}
    private record Retaliation(UUID attacker, int until) {}

    @EventBusSubscriber(modid = "rotp_twoh", bus = EventBusSubscriber.Bus.MOD)
    public static final class AttributesRegistration {
        private AttributesRegistration() {}

        @SubscribeEvent
        public static void addFlightSpeed(EntityAttributeModificationEvent event) {
            if (!event.has(EntityType.PLAYER, Attributes.FLYING_SPEED)) {
                event.add(EntityType.PLAYER, Attributes.FLYING_SPEED, DEFAULT_PLAYER_FLIGHT_SPEED);
            }
        }
    }
}
