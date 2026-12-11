package rotp.addons.twoh.client.canonfx.fog.screen;

import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * What the client knows about the local player and the dark fog (ADDENDUM-54 section 3): in the fog and at which level,
 * and how long the erosion still lasts. The backend decides how the first reaches the client (the addendum suggests a
 * hidden short marker effect renewed for 5 ticks at each touch, the level in its amplifier). The second is
 * the synced {@code rotp_twoh:eroded} effect's remaining duration.
 */
@OnlyIn(Dist.CLIENT)
public final class DarkFogCue {
    /** In the fog: -1 not, 0 level I, 1 level II. */
    public interface Source {
        int fogLevel(LivingEntity player);
    }

    /** The server renews this marker while the local player is inside the fog. */
    public static final ResourceLocation MARKER = TheWorldOverHeavenAddon.id("dark_fog");
    public static final ResourceLocation ERODED = TheWorldOverHeavenAddon.id("eroded");

    /** The cue in use; the backend's wiring sets its own when the field exists. */
    public static Source source = player -> marker(player, MARKER);

    private static long fixtureUntil = Long.MIN_VALUE;
    private static int fixtureLevel;
    private static long fixtureErodedUntil = Long.MIN_VALUE;

    private DarkFogCue() {}

    /** The level of a marker effect on the player (its amplifier, 0 or 1 and more), -1 without it. */
    public static int marker(LivingEntity player, ResourceLocation id) {
        MobEffectInstance e = effect(player, id);
        return e == null ? -1 : Math.min(1, Math.max(0, e.getAmplifier()));
    }

    /** In the fog now: -1, 0 or 1 (the fixture first, then the source). */
    public static int fogLevel(LivingEntity player, long now) {
        if (now < fixtureUntil) {
            return fixtureLevel;
        }
        return source.fogLevel(player);
    }

    /** The erosion's remaining ticks (0 when none; the fixture's while it runs). */
    public static float erodedTicks(LivingEntity player, long now) {
        if (now < fixtureErodedUntil) {
            return fixtureErodedUntil - now;
        }
        MobEffectInstance e = effect(player, ERODED);
        if (e == null) {
            return 0.0F;
        }
        return e.isInfiniteDuration() ? Float.MAX_VALUE : e.getDuration();
    }

    /**
     * The isolate's fixture: in the fog at {@code level} for {@code fogTicks}, eroded until {@code fogTicks + erodedTicks}
     * (the erosion runs out after leaving, as the server's does).
     */
    public static void fixture(long now, int level, int fogTicks, int erodedTicks) {
        fixtureUntil = now + fogTicks;
        fixtureLevel = level;
        fixtureErodedUntil = now + fogTicks + erodedTicks;
    }

    public static void reset() {
        fixtureUntil = Long.MIN_VALUE;
        fixtureErodedUntil = Long.MIN_VALUE;
    }

    private static MobEffectInstance effect(LivingEntity player, ResourceLocation id) {
        Optional<Holder.Reference<MobEffect>> holder = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceKey.create(
                Registries.MOB_EFFECT, id));
        return holder.isEmpty() ? null : player.getEffect(holder.get());
    }
}
