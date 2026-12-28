package rotp.addons.tusk.client.breach;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.LoveTrainBreachTiming;

/**
 * 0.8.0 LoveTrainNativeParticles: when the wall opens, D4C's own gold light bursts out of the breach three times and
 * its light balls fly outward, D4C's gathering run backwards (rotp-d4c D4CParticle.reverseLightBall). The gold lights
 * fade in quarter steps here (D4CParticle.stepGoldLight), as the scene's other effects do; D4C's own keep their fade.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class LoveTrainBursts {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int GOLD_LIGHTS = 140;
    private static final int BALLS = 42;
    private static final int BALL_TICKS = 18;
    private static final Map<Integer, State> STATES = new HashMap<>();
    private static final Set<Integer> SEEN = new HashSet<>();
    @Nullable private static ClientLevel lastLevel;
    @Nullable private static Method reverse;
    private static boolean reverseLooked;
    @Nullable private static Method step;
    private static boolean stepLooked;

    private LoveTrainBursts() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != lastLevel) {
            STATES.clear();
            lastLevel = mc.level;
        }
        if (mc.level == null) {
            return;
        }
        SEEN.clear();
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (!TuskSceneIndex.live(stand) || !stand.isLoveTrainBreach()) {
                continue;
            }
            SEEN.add(stand.getId());
            int age = stand.getNailTicks();
            State state = STATES.get(stand.getId());
            if (state == null || state.stand != stand || age < state.lastAge) {
                // a client that comes upon the breach late does not replay the bursts already over
                state = new State(stand, LoveTrainBreachTiming.burstsMissed(age));
                STATES.put(stand.getId(), state);
            }
            state.lastAge = age;
            int due = LoveTrainBreachTiming.burstsDue(age);
            while (state.bursts < due) {
                burst(mc, stand, state.bursts++);
            }
        }
        STATES.keySet().retainAll(SEEN);
    }

    private static void burst(Minecraft mc, TuskEntity stand, int burst) {
        Random random = new Random(stand.getUUID().getLeastSignificantBits() + burst * 13007L);
        Vec3 center = stand.getBreachOrigin().add(0.0, 1.1, 0.0);
        for (int i = 0; i < GOLD_LIGHTS; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double radius = 4.0 + random.nextDouble() * 6.0;
            double height = random.nextDouble() * 3.0 - 1.0;
            Vec3 radial = new Vec3(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
            Vec3 at = center.add(radial.scale(0.05 + 0.1 * random.nextDouble()));
            Particle particle = create(mc, "gold_light", at, radial.scale(0.055));
            if (particle != null) {
                particle.setLifetime(14 + random.nextInt(5));
                step(particle);
            }
        }
        for (int i = 0; i < BALLS; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double cos = 1.0 - 2.0 * random.nextDouble();
            double sin = Math.sqrt(1.0 - cos * cos);
            double radius = (2.0 + random.nextDouble() * 5.0) * (0.6 + random.nextDouble() * 0.8);
            Vec3 radial = new Vec3(Math.cos(angle) * sin, cos, Math.sin(angle) * sin).scale(radius);
            Vec3 at = center.add(radial.scale(0.025));
            Vec3 end = center.add(radial);
            Particle particle = create(mc, "light_ball", at, end);
            if (particle != null && !reverse(particle, at, end)) {
                particle.remove();
            }
        }
    }

    @Nullable
    private static Particle create(Minecraft mc, String name, Vec3 at, Vec3 velocity) {
        ParticleType<?> type = BuiltInRegistries.PARTICLE_TYPE.get(ResourceLocation.fromNamespaceAndPath("rotp_d4c", name));
        return type instanceof SimpleParticleType simple
                ? mc.particleEngine.createParticle(simple, at.x, at.y, at.z, velocity.x, velocity.y, velocity.z)
                : null;
    }

    private static void step(Particle particle) {
        if (!stepLooked) {
            stepLooked = true;
            try {
                step = Class.forName("rotp.addons.d4c.client.D4CParticle").getMethod("stepGoldLight", Particle.class);
            } catch (ReflectiveOperationException | LinkageError missing) {
                LOGGER.warn("D4CParticle.stepGoldLight is missing; the gold light does not move", missing);
                step = null;
            }
        }
        if (step != null) {
            try {
                step.invoke(null, particle);
            } catch (ReflectiveOperationException error) {
                LOGGER.warn("D4CParticle.stepGoldLight failed; the gold light does not move", error);
                step = null;
            }
        }
    }

    private static boolean reverse(Particle particle, Vec3 from, Vec3 to) {
        if (!reverseLooked) {
            reverseLooked = true;
            try {
                reverse = Class.forName("rotp.addons.d4c.client.D4CParticle")
                        .getMethod("reverseLightBall", Particle.class, Vec3.class, Vec3.class, int.class);
            } catch (ReflectiveOperationException | LinkageError missing) {
                LOGGER.warn("D4CParticle.reverseLightBall is missing; the light balls are not shown", missing);
                reverse = null;
            }
        }
        if (reverse == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(reverse.invoke(null, particle, from, to, BALL_TICKS));
        } catch (ReflectiveOperationException error) {
            LOGGER.warn("D4CParticle.reverseLightBall failed; the light balls are not shown", error);
            reverse = null;
            return false;
        }
    }

    private static final class State {
        final TuskEntity stand;
        int lastAge = -1;
        int bursts;

        State(TuskEntity stand, int missed) {
            this.stand = stand;
            this.bursts = missed;
        }
    }
}
