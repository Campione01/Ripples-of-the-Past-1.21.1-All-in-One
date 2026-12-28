package rotp.addons.twoh.overwrite.conversion.sounds;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import rotp.addons.twoh.overwrite.conversion.sounds.mixin.MorphAmbientAccess;
import rotp.addons.twoh.overwrite.conversion.sounds.mixin.MorphSoundAccess;
import rotp.addons.twoh.overwrite.conversion.sounds.mixin.MorphWaterAccess;
import rotp.addons.twoh.overwrite.conversion.species.ActiveMorph;
import rotp.addons.twoh.overwrite.conversion.species.MorphSpecies;

/**
 * A morphed player's voice (ADDENDUM-61 section 1): the hurt, death and ambient sounds of the species he is, as a mob
 * of it makes them. Vanilla plays a player's hurt and death sounds from two places: the server sends them to everyone
 * else, his own client plays them for him. So the form is read on both sides (the server from the species API, a client
 * from its synced snapshot, installed by the client) and the sounds come from a probe of the species, made once per
 * level and never added to it, set where the player stands and as wet as he is (a guardian sounds different on land).
 * The ambient sounds follow a mob's timer (Mob.baseTick) and are played by the server to everyone, him included.
 */
@EventBusSubscriber(modid = "rotp_twoh")
public final class MorphSounds {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private static final Map<Level, Map<EntityType<?>, Optional<LivingEntity>>> PROBES =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** Server thread only: each morphed player's ambient timer, a mob's ambientSoundTime. */
    private static final Map<ServerPlayer, int[]> AMBIENT = new WeakHashMap<>();
    private static volatile Function<Player, EntityType<?>> clientForm = player -> null;

    private MorphSounds() {}

    /** The client's reading of a player's form (its synced snapshot); set once by the client at setup. */
    public static void installClient(Function<Player, EntityType<?>> form) {
        clientForm = form;
    }

    /** The species a player is (an add-on morph that sounds like it), or null. */
    @Nullable
    public static EntityType<?> form(Player player) {
        if (player instanceof ServerPlayer server) {
            return MorphSpecies.active(server).map(ActiveMorph::type).orElse(null);
        }
        return player.level().isClientSide ? clientForm.apply(player) : null;
    }

    /** The species' probe set where the player is, or null when he is no morph or the species has no living probe. */
    @Nullable
    public static LivingEntity voice(Player player) {
        EntityType<?> type = form(player);
        if (type == null) {
            return null;
        }
        LivingEntity probe = probe(player.level(), type);
        if (probe != null) {
            probe.setPos(player.getX(), player.getY(), player.getZ());
            ((MorphWaterAccess) probe).twoh$setTouchingWater(player.isInWater());
        }
        return probe;
    }

    @Nullable
    public static SoundEvent hurt(LivingEntity voice, DamageSource source) {
        return ((MorphSoundAccess) voice).twoh$hurtSound(source);
    }

    @Nullable
    public static SoundEvent death(LivingEntity voice) {
        return ((MorphSoundAccess) voice).twoh$deathSound();
    }

    public static float volume(LivingEntity voice) {
        return ((MorphSoundAccess) voice).twoh$soundVolume();
    }

    @Nullable
    static SoundEvent ambient(LivingEntity voice) {
        return voice instanceof Mob ? ((MorphAmbientAccess) voice).twoh$ambientSound() : null;
    }

    @Nullable
    static LivingEntity probe(Level level, EntityType<?> type) {
        Map<EntityType<?>, Optional<LivingEntity>> byType = PROBES.computeIfAbsent(level, key -> new HashMap<>());
        return byType.computeIfAbsent(type, key -> {
            try {
                return Optional.ofNullable(key.create(level)).filter(LivingEntity.class::isInstance)
                        .map(LivingEntity.class::cast);
            } catch (RuntimeException e) {
                LOGGER.warn("[TWOH] no voice for the morph species {}: {}", EntityType.getKey(key), e.toString());
                return Optional.empty();
            }
        }).orElse(null);
    }

    /** One tick of a morphed player's ambient timer: the sound played to everyone around (him too) when it comes. */
    @Nullable
    static SoundEvent tickAmbient(ServerPlayer player) {
        LivingEntity voice = player.isAlive() && !player.isSpectator() && !player.isSilent() ? voice(player) : null;
        if (!(voice instanceof Mob mob)) {
            AMBIENT.remove(player);
            return null;
        }
        int[] time = AMBIENT.computeIfAbsent(player, key -> new int[1]);
        if (player.getRandom().nextInt(1000) >= time[0]++) {
            return null;
        }
        time[0] = -mob.getAmbientSoundInterval();
        SoundEvent sound = ambient(mob);
        if (sound != null) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, player.getSoundSource(),
                    volume(mob), mob.getVoicePitch());
        }
        return sound;
    }

    public static void forget(ServerPlayer player) {
        AMBIENT.remove(player);
    }

    /** The ambient timer, for the tests; 0 when the player has none. */
    static int ambientTime(ServerPlayer player) {
        int[] time = AMBIENT.get(player);
        return time == null ? 0 : time[0];
    }

    static void setAmbientTime(ServerPlayer player, int value) {
        AMBIENT.computeIfAbsent(player, key -> new int[1])[0] = value;
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            tickAmbient(player);
        }
    }

    /** A level's probes go with it: each holds its level, so a weak key alone would never let the level go. */
    @SubscribeEvent
    public static void levelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level) {
            PROBES.remove(level);
        }
    }

    /** A mob is quiet for a while after it is hurt (Mob.playHurtSound resets its timer). */
    @SubscribeEvent
    public static void hurt(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getNewDamage() > 0 && AMBIENT.containsKey(player)
                && voice(player) instanceof Mob mob) {
            AMBIENT.get(player)[0] = -mob.getAmbientSoundInterval();
        }
    }
}
