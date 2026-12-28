package rotp.addons.twoh;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.fx.TwohFxParticles;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class TwohErosion {
    private static final String CORPSE_CLAIM = "rotp_d4c:corpse_claim";
    private static final ResourceLocation HELD_CORPSE = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "held_saint_corpse");
    private static final ResourceLocation ABSORBED_CORPSE = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
    private static final TagKey<Item> CORPSE_PARTS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_parts"));
    private static final Set<LivingDeathEvent> DEATHS_WITH_CORPSE = Collections.newSetFromMap(new WeakHashMap<>());
    private static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    public static final ResourceKey<DamageType> EROSION_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("erosion"));
    public static final DeferredHolder<MobEffect, MobEffect> ERODED = EFFECTS.register("eroded",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0x251629, TwohFxParticles.ERODED_VAPOUR) {
                @Override
                public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
                    return true;
                }

                @Override
                public boolean applyEffectTick(LivingEntity victim, int amplifier) {
                    pulse(victim);
                    return true;
                }
            });
    public static final DeferredHolder<MobEffect, MobEffect> IN_DARK_FOG = EFFECTS.register("dark_fog",
            () -> new MobEffect(MobEffectCategory.NEUTRAL, 0x251629) {});
    private static final Supplier<AttachmentType<Optional<Link>>> LINK = ATTACHMENTS.register("erosion_source",
            () -> AttachmentType.builder(Optional::<Link>empty).build());
    private static final int FOG_MARKER_TICKS = 5;
    private static Supplier<Settings> settings = () -> Settings.DEFAULTS;

    private TwohErosion() {}

    public record Settings(int erosionIntervalTicks, List<Double> erosionDamagePercents, List<Integer> erosionTierParts,
            int darkFogEffectSeconds, int darkFogLevelTwoParts) {
        public static final Settings DEFAULTS = new Settings(15, List.of(1D, 2D, 3D, 5D),
                List.of(1, 4, CorpsePower.PART_COUNT), 3, 3);

        public Settings {
            erosionDamagePercents = List.copyOf(erosionDamagePercents);
            erosionTierParts = List.copyOf(erosionTierParts);
            if (erosionIntervalTicks < 1 || darkFogEffectSeconds < 1
                    || darkFogEffectSeconds > Integer.MAX_VALUE / 20
                    || darkFogLevelTwoParts < 0 || darkFogLevelTwoParts > CorpsePower.PART_COUNT
                    || erosionDamagePercents.size() != 4
                    || erosionDamagePercents.stream().anyMatch(value -> !Double.isFinite(value) || value < 0 || value > 100)
                    || erosionTierParts.size() != 3 || erosionTierParts.get(0) < 1
                    || erosionTierParts.get(2) > CorpsePower.PART_COUNT
                    || erosionTierParts.get(0) >= erosionTierParts.get(1) || erosionTierParts.get(1) >= erosionTierParts.get(2)) {
                throw new IllegalArgumentException("Invalid erosion or dark fog settings");
            }
        }

        public double damagePercent(int parts) {
            int tier = 0;
            while (tier < erosionTierParts.size() && parts >= erosionTierParts.get(tier)) {
                tier++;
            }
            return erosionDamagePercents.get(tier);
        }
    }

    public static void configure(Supplier<Settings> preferences) {
        settings = Objects.requireNonNull(preferences);
    }

    public static int fogAmplifier(LivingEntity viewer) {
        MobEffectInstance fog = viewer.getEffect(IN_DARK_FOG);
        return fog == null ? -1 : fog.getAmplifier();
    }

    public static int erodedRemainingTicks(LivingEntity viewer) {
        MobEffectInstance erosion = viewer.getEffect(ERODED);
        return erosion == null ? 0 : erosion.isInfiniteDuration() ? Integer.MAX_VALUE : erosion.getDuration();
    }

    static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(TwohErosion::captureCorpseAtDeath);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, TwohErosion::expired);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, TwohErosion::removed);
    }

    static void apply(LivingEntity eroder, LivingEntity victim, StandEntity stand) {
        if (victim.level() instanceof ServerLevel level && victim != stand && TwohArmament.mayHit(eroder, victim)) {
            applyErosion(level, eroder, victim, stand, CorpsePower.parts(eroder), settings.get());
        }
    }

    static void touchFog(LivingEntity eroder, LivingEntity victim, StandEntity stand) {
        if (!(victim.level() instanceof ServerLevel level) || victim == stand || !TwohArmament.mayHit(eroder, victim)) {
            return;
        }
        var tuning = settings.get();
        int parts = CorpsePower.parts(eroder);
        applyErosion(level, eroder, victim, stand, parts, tuning);
        int amplifier = parts >= tuning.darkFogLevelTwoParts() ? 1 : 0;
        int ticks = tuning.darkFogEffectSeconds() * 20;
        addEffect(victim, new MobEffectInstance(MobEffects.DARKNESS, ticks, amplifier, false, false, true), stand);
        addEffect(victim, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, amplifier, false, false, true), stand);
        if (addEffect(victim, new MobEffectInstance(IN_DARK_FOG, FOG_MARKER_TICKS, amplifier, false, false, false), stand)) {
            rotp.addons.twoh.overwrite.CorpseMiracles.recordWithering(eroder, victim, IN_DARK_FOG.getId());
        }
    }

    private static boolean addEffect(LivingEntity victim, MobEffectInstance effect, @Nullable Entity source) {
        if (victim instanceof BossEffectTarget boss) {
            return boss.twoh$addErosionEffect(effect, source);
        }
        return victim.addEffect(effect, source);
    }

    // Bosses with a blanket effect veto use the native effect merge for these four effects.
    public interface BossEffectTarget {
        boolean twoh$addErosionEffect(MobEffectInstance effect, @Nullable Entity source);
    }

    private static void applyErosion(ServerLevel level, LivingEntity eroder, LivingEntity victim, StandEntity stand,
            int parts, Settings tuning) {
        long now = level.getGameTime();
        var previous = linkOf(victim);
        int duration = TwohCorpsePower.of(eroder).erosionTicks();
        boolean applied = addEffect(victim, new MobEffectInstance(ERODED, duration), stand);
        MobEffectInstance effect = victim.getEffect(ERODED);
        if (effect == null) {
            return;
        }
        UUID id = eroder.getUUID();
        boolean claimsCorpse = eroder instanceof ServerPlayer && CorpsePower.hasD4cPublication();
        long until = now + (effect.isInfiniteDuration() ? duration : effect.getDuration());
        if (!applied && (previous == null || previous.credited() || !previous.eroder().equals(id)
                || claimsCorpse && !matchesClaim(victim, previous))) {
            return;
        }
        boolean continuing = previous != null && !previous.credited() && previous.until() >= now;
        long nextDamageAt = continuing ? previous.nextDamageAt() : now + tuning.erosionIntervalTicks();
        if (continuing && previous.eroder().equals(id)) {
            until = Math.max(until, previous.until());
        }
        victim.setData(LINK, Optional.of(new Link(id, eroder.getScoreboardName(), until, nextDamageAt, parts, false)));
        rotp.addons.twoh.overwrite.CorpseMiracles.recordWithering(eroder, victim, ERODED.getId());
        if (claimsCorpse) {
            writeCorpseClaim(victim, id, until);
        }
    }

    private static void pulse(LivingEntity victim) {
        if (!(victim.level() instanceof ServerLevel level) || !victim.isAlive()) {
            return;
        }
        long now = level.getGameTime();
        var link = linkOf(victim);
        if (link == null || link.credited() || now < link.nextDamageAt() || now > link.until()) {
            return;
        }
        var tuning = settings.get();
        victim.setData(LINK, Optional.of(link.withNextDamage(now + tuning.erosionIntervalTicks())));
        LivingEntity author = authorInServer(level, link.eroder());
        float amount = (float) (victim.getMaxHealth() * tuning.damagePercent(link.parts()) / 100.0);
        if (amount > 0 && TwohTrueDamage.permitsVictim(victim, link.eroder(), author, link.scoreboardName())) {
            LimitBreakingHits.hurt(victim,
                    TwohTrueDamage.erosion(level, link.eroder(), link.scoreboardName(), author, amount), amount);
        }
    }

    @Nullable
    private static LivingEntity authorInServer(ServerLevel level, UUID id) {
        ServerPlayer online = level.getServer().getPlayerList().getPlayer(id);
        if (online != null && !online.isRemoved()) {
            return online;
        }
        return level.getEntity(id) instanceof LivingEntity living && !(living instanceof ServerPlayer) ? living : null;
    }

    static void creditNative(LivingEntity victim, UUID authorId, @Nullable LivingEntity author) {
        if (author != null && author.level() == victim.level() && !author.isRemoved()) {
            if (author instanceof Player player) {
                victim.setLastHurtByPlayer(player);
                victim.lastHurtByPlayerTime = 100;
            } else {
                victim.setLastHurtByPlayer(null);
                victim.lastHurtByPlayerTime = 0;
            }
            victim.setLastHurtByMob(author);
            return;
        }
        if (victim.getKillCredit() instanceof Player previous && previous.getUUID().equals(authorId)) {
            victim.setLastHurtByPlayer(null);
            victim.lastHurtByPlayerTime = 0;
        }
        LivingEntity previous = victim.getLastHurtByMob();
        if (previous != null && previous.getUUID().equals(authorId)) {
            victim.setLastHurtByMob(null);
        }
    }

    private static void writeCorpseClaim(LivingEntity victim, UUID eroder, long until) {
        CompoundTag claim = new CompoundTag();
        claim.putUUID("claimant", eroder);
        claim.putLong("until", until);
        victim.getPersistentData().put(CORPSE_CLAIM, claim);
    }

    private static void captureCorpseAtDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level() instanceof ServerLevel level && !event.isCanceled()
                && victim.getExistingData(LINK).flatMap(value -> value)
                        .filter(link -> !link.credited() && link.until() >= level.getGameTime()).isPresent()
                && hasCorpse(victim)) {
            DEATHS_WITH_CORPSE.add(event);
        }
    }

    private static boolean hasCorpse(LivingEntity victim) {
        if (victim instanceof ServerPlayer player) {
            return hasPublishedParts(player, HELD_CORPSE) || hasPublishedParts(player, ABSORBED_CORPSE)
                    || player.getInventory().hasAnyMatching(stack -> stack.is(CORPSE_PARTS));
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (victim.getItemBySlot(slot).is(CORPSE_PARTS)) {
                return true;
            }
        }
        return victim instanceof InventoryCarrier carrier
                && carrier.getInventory().hasAnyMatching(stack -> stack.is(CORPSE_PARTS));
    }

    private static boolean hasPublishedParts(ServerPlayer player, ResourceLocation id) {
        var attachment = NeoForgeRegistries.ATTACHMENT_TYPES.get(id);
        return attachment != null && player.getExistingDataOrNull(attachment) instanceof Set<?> parts && !parts.isEmpty();
    }

    /** Whether a death of the victim now gives its soul to its eroder, as {@link #finishDeath} records it. */
    static boolean plundersSoul(LivingEntity victim) {
        return victim.level() instanceof ServerLevel level && plundersSoul(victim, level.getGameTime());
    }

    static boolean plundersSoul(LivingEntity victim, long gameTime) {
        var link = linkOf(victim);
        return link != null && !link.credited() && link.until() >= gameTime;
    }

    static boolean finishDeath(LivingDeathEvent event, boolean mayCredit) {
        LivingEntity victim = event.getEntity();
        boolean corpse = DEATHS_WITH_CORPSE.remove(event);
        if (!(victim.level() instanceof ServerLevel level)) {
            return false;
        }
        var link = linkOf(victim);
        if (link == null || link.until() < level.getGameTime()) {
            return false;
        }
        if (!link.credited()) {
            // The D4C death listener must still be able to consume the persistent claim.
            victim.setData(LINK, Optional.of(new Link(link.eroder(), link.scoreboardName(), link.until(),
                    link.nextDamageAt(), link.parts(), true)));
            ServerPlayer eroder = level.getServer().getPlayerList().getPlayer(link.eroder());
            if (mayCredit && eroder != null) {
                TwohSoulEnergy.credit(victim, eroder, event.getSource(), false, corpse);
            }
        }
        return true;
    }

    private static void expired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance().getEffect().is(ERODED.getId())) {
            clear(event.getEntity());
        }
    }

    private static void removed(MobEffectEvent.Remove event) {
        if (event.getEffect().is(ERODED.getId())) {
            clear(event.getEntity());
        }
    }

    private static void clear(LivingEntity victim) {
        if (victim.level().isClientSide() || !victim.isAlive()) {
            return;
        }
        var link = linkOf(victim);
        if (link == null) {
            return;
        }
        if (matchesClaim(victim, link)) {
            victim.getPersistentData().remove(CORPSE_CLAIM);
        }
        victim.removeData(LINK);
    }

    @Nullable
    private static Link linkOf(LivingEntity victim) {
        return victim.getExistingData(LINK).flatMap(value -> value).orElse(null);
    }

    private static boolean matchesClaim(LivingEntity victim, Link link) {
        var claim = victim.getPersistentData().getCompound(CORPSE_CLAIM);
        return claim.hasUUID("claimant") && claim.getUUID("claimant").equals(link.eroder())
                && claim.contains("until", Tag.TAG_LONG) && claim.getLong("until") == link.until();
    }

    private record Link(UUID eroder, String scoreboardName, long until, long nextDamageAt, int parts, boolean credited) {
        Link withNextDamage(long tick) {
            return new Link(eroder, scoreboardName, until, tick, parts, credited);
        }
    }
}
