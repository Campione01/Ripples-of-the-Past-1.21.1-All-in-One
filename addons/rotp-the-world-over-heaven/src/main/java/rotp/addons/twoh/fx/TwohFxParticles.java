package rotp.addons.twoh.fx;

import java.util.function.Supplier;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * The canon FX messages (CANON-FX.md 4, A2 to A7): particle options the server sends with its usual
 * {@code sendParticles}, one at a time, speed 0, to players within 64 blocks. Each type bypasses the client's particle
 * setting and its 32-block limit (they carry state, not decoration); the client's provider makes no particle and hands
 * the data to the effect. {@link #ERODED_VAPOUR} is the one ordinary particle: the {@code rotp_twoh:eroded} effect's own.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohFxParticles {
    public static final ParticleType<WhirlwindFxOptions> WHIRLWIND =
            message(() -> WhirlwindFxOptions.CODEC, () -> WhirlwindFxOptions.STREAM_CODEC);
    public static final ParticleType<WindPressureFxOptions> WIND_PRESSURE =
            message(() -> WindPressureFxOptions.CODEC, () -> WindPressureFxOptions.STREAM_CODEC);
    public static final ParticleType<DarkFogFxOptions> DARK_FOG =
            message(() -> DarkFogFxOptions.CODEC, () -> DarkFogFxOptions.STREAM_CODEC);
    public static final ParticleType<ErosionWispFxOptions> EROSION_WISP =
            message(() -> ErosionWispFxOptions.CODEC, () -> ErosionWispFxOptions.STREAM_CODEC);
    public static final ParticleType<InfuseCrackleFxOptions> INFUSE_CRACKLE =
            message(() -> InfuseCrackleFxOptions.CODEC, () -> InfuseCrackleFxOptions.STREAM_CODEC);
    public static final SimpleParticleType ERODED_VAPOUR = new SimpleParticleType(false);

    private TwohFxParticles() {}

    // FML hands this to the mod bus by its event type (RegisterEvent is a mod-bus event).
    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.PARTICLE_TYPE, helper -> {
            helper.register(TheWorldOverHeavenAddon.id("whirlwind"), WHIRLWIND);
            helper.register(TheWorldOverHeavenAddon.id("wind_pressure"), WIND_PRESSURE);
            helper.register(TheWorldOverHeavenAddon.id("dark_fog"), DARK_FOG);
            helper.register(TheWorldOverHeavenAddon.id("erosion_wisp"), EROSION_WISP);
            helper.register(TheWorldOverHeavenAddon.id("infuse_crackle"), INFUSE_CRACKLE);
            helper.register(TheWorldOverHeavenAddon.id("eroded_vapour"), ERODED_VAPOUR);
        });
    }

    private static <T extends ParticleOptions> ParticleType<T> message(Supplier<MapCodec<T>> codec,
            Supplier<StreamCodec<? super RegistryFriendlyByteBuf, T>> stream) {
        return new ParticleType<>(true) {
            @Override
            public MapCodec<T> codec() {
                return codec.get();
            }

            @Override
            public StreamCodec<? super RegistryFriendlyByteBuf, T> streamCodec() {
                return stream.get();
            }
        };
    }

    static float clamp(float v, float lo, float hi) {
        return Float.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : lo;
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
