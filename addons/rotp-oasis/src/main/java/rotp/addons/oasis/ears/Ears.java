package rotp.addons.oasis.ears;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisConfig;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.ground.GroundHearing;
import rotp.addons.oasis.ground.Sunken;
import rotp.addons.oasis.ground.SunkenBodies;
import rotp.addons.oasis.network.EarsBurstPayload;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/** Loud sounds, which burst the eardrums of a wearer who is in the ground. Server only. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public final class Ears {
    private static final ResourceKey<DamageType> TYPE = ResourceKey.create(Registries.DAMAGE_TYPE, OasisAddon.id("ears"));
    /** What the server plays by its sound. Explosions, fireworks and lightning are only heard by what they are. */
    private static final Set<SoundEvent> LOUD = Stream.concat(
            Stream.of(SoundEvents.BELL_BLOCK, SoundEvents.WARDEN_SONIC_BOOM, SoundEvents.WARDEN_ROAR, SoundEvents.RAVAGER_ROAR),
            SoundEvents.GOAT_HORN_SOUND_VARIANTS.stream().map(Holder::value)).collect(Collectors.toUnmodifiableSet());
    /** Explosions of nothing but wind. */
    private static final Set<SoundEvent> WIND = Set.of(SoundEvents.WIND_CHARGE_BURST.value(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value());
    // Echoes need not be there, so its ACT1's sound on somebody and its ACT2 are known by name alone.
    private static final ResourceLocation ECHOES_SOUND = ResourceLocation.fromNamespaceAndPath("rotp_echoes", "sound_haunt");
    private static final ResourceLocation ECHOES_WORDS = ResourceLocation.fromNamespaceAndPath("rotp_echoes", "echoes_act2");

    /** Who has heard something loud in this tick, and what health they had then. */
    private static final Map<OasisControllerEntity, Float> HEARD = new IdentityHashMap<>();
    private static final Map<OasisControllerEntity, Long> BURST_AT = new WeakHashMap<>();
    /** On whose wearer Echoes has a sound, and how long the sickness from it had left at the last look. */
    private static final Map<OasisControllerEntity, Integer> SOUND_ON = new WeakHashMap<>();

    private Ears() {}

    // ---- what is loud

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSound(PlayLevelSoundEvent.AtPosition event) {
        onSound(event, event.getPosition());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSound(PlayLevelSoundEvent.AtEntity event) {
        onSound(event, event.getEntity().position());
    }

    private static void onSound(PlayLevelSoundEvent event, Vec3 at) {
        if (event.getSound() != null && LOUD.contains(event.getSound().value())) {
            loud(event.getLevel(), at);
        }
    }

    /** The core's own explosions come here too. One without a sound, as of a heavy punch, is none for the ears. */
    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        Holder<SoundEvent> sound = event.getExplosion().getExplosionSound();
        if (sound != null && !WIND.contains(sound.value())) {
            loud(event.getLevel(), event.getExplosion().center());
        }
    }

    @SubscribeEvent
    public static void onGameEvent(VanillaGameEvent event) {
        if (GroundHearing.worn().isEmpty()) {
            return;
        }
        Vec3 at = event.getEventPosition();
        if (event.getVanillaEvent().is(GameEvent.LIGHTNING_STRIKE) || event.getVanillaEvent().is(GameEvent.EXPLODE)
                && !event.getLevel().getEntitiesOfClass(FireworkRocketEntity.class, AABB.ofSize(at, 0.1, 0.1, 0.1)).isEmpty()) {
            loud(event.getLevel(), at);
        }
    }

    private static void loud(Level level, Vec3 at) {
        if (level.isClientSide()) {
            return;
        }
        for (OasisControllerEntity stand : GroundHearing.worn()) {
            LivingEntity wearer = stand.getUser();
            if (wearer != null && wearer.level() == level && wearer.position().distanceTo(at) <= OasisSpec.EARS_WITHIN_BLOCKS) {
                hears(stand, wearer);
            }
        }
    }

    // A word of ACT2 that hurts strikes as its user's Stand, without a fist and without a shot.
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (GroundHearing.worn().isEmpty() || event.getEntity().level().isClientSide()
                || event.getSource().getDirectEntity() instanceof StandEntity || event.getSource().getDirectEntity() instanceof Projectile) {
            return;
        }
        OasisControllerEntity stand = OasisAddon.controller(event.getEntity());
        if (stand != null && StandDamageContext.attackerOf(event.getSource()) instanceof StandDamageContext.Owner owner
                && ECHOES_WORDS.equals(owner.type().getId())) {
            hears(stand, event.getEntity());
        }
    }

    private static boolean hasSoundOn(OasisControllerEntity stand, LivingEntity wearer, Holder<MobEffect> haunt) {
        MobEffectInstance sickness = wearer.getEffect(MobEffects.CONFUSION);
        int left = sickness != null ? sickness.getDuration() : 0;
        Integer before = SOUND_ON.get(stand);
        // Echoes shows its sound on somebody for three seconds and plays it for thirty. All that time it renews the sickness.
        if (wearer.hasEffect(haunt) || before != null && left > 0 && left >= before) {
            SOUND_ON.put(stand, left);
            return true;
        }
        if (before != null) {
            SOUND_ON.remove(stand);
        }
        return false;
    }

    // ---- who hears it

    private static void hears(OasisControllerEntity stand, LivingEntity wearer) {
        if (Sunken.find(wearer) instanceof Sunken sunken && sunken.way() != Sunken.Way.WAIST && sunken.isInside()) {
            HEARD.putIfAbsent(stand, wearer.getHealth());
        }
    }

    // At the end of the tick: an explosion is heard before it hurts, and what it does by itself is not the ears' doing.
    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        Holder<MobEffect> haunt = GroundHearing.worn().isEmpty() ? null : BuiltInRegistries.MOB_EFFECT.getHolder(ECHOES_SOUND).orElse(null);
        if (haunt != null) {
            for (OasisControllerEntity stand : GroundHearing.worn()) {
                LivingEntity wearer = stand.getUser();
                if (wearer != null && hasSoundOn(stand, wearer, haunt)) {
                    hears(stand, wearer);
                }
            }
        }
        if (!HEARD.isEmpty()) {
            Map<OasisControllerEntity, Float> heard = new HashMap<>(HEARD);
            HEARD.clear();
            heard.forEach(Ears::burst);
        }
    }

    private static void burst(OasisControllerEntity stand, float healthThen) {
        LivingEntity wearer = stand.getUser();
        if (wearer == null || !wearer.isAlive() || !stand.isWorn() || !(wearer.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        Long before = BURST_AT.get(stand);
        if (before != null && now >= before && now - before < OasisSpec.EARS_COOLDOWN_TICKS) {
            return;
        }
        DamageSource source = new DamageSource(DamageUtil.type(level, TYPE));
        float amount = (float) Mth.lerp(level.getRandom().nextDouble(), OasisConfig.earDamageMin(), OasisConfig.earDamageMax());
        if (healthThen > OasisSpec.EARS_LEAVE_HEALTH) {
            // Nothing at all once an explosion has left no more than that.
            amount = DamageUtil.amountLeavingHealth(wearer, source, amount, OasisSpec.EARS_LEAVE_HEALTH);
        }
        if (amount > 0 && !DamageUtil.hurtThroughInvulTicks(wearer, source, amount)) {
            return;
        }
        BURST_AT.put(stand, now);
        Vec3 at = wearer.position();
        level.playSound(null, at.x, at.y, at.z, OasisAddon.EARS.get(), wearer.getSoundSource(), 1, 1);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(wearer, new EarsBurstPayload(wearer.getId(), at));
        if (wearer.isAlive()) {
            stand.deafen();
            SunkenBodies.throwOut(stand, wearer);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        HEARD.clear();
        BURST_AT.clear();
        SOUND_ON.clear();
    }
}
