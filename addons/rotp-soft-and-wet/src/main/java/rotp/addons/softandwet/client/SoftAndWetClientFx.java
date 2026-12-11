package rotp.addons.softandwet.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.client.film.FilmBubbles;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.addons.softandwet.entity.EncasementBubbleEntity;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.plunder.PlunderContents.Liquid;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.core.client.ClientGlobals;

/**
 * The pop (DESIGN.md 6.5): when one of our bubbles leaves the client's world because the server removed it (not
 * because its chunk unloaded), a ring of vanilla bubble-pop specks bursts where it was, sized to the bubble, with a
 * touch of what it held (a splash, lava, flame, the heat as small flames, a puff of its gas in the gas's colour). Only
 * for those who see Stands, within 48 blocks of the camera. The server's own sounds and particles are untouched.
 * While the realistic films run the specks give way to the film's own tear: a fading ring and a spray of droplets
 * (FilmBubbles, FilmPops).
 */
@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, value = Dist.CLIENT)
public final class SoftAndWetClientFx {
    private static final double RANGE_SQR = 48 * 48;

    private SoftAndWetClientFx() {}

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        Level level = event.getLevel();
        Entity entity = event.getEntity();
        if (!level.isClientSide() || !ClientGlobals.canSeeStands
                || entity.getRemovalReason() == null || !entity.getRemovalReason().shouldDestroy()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameRenderer == null || minecraft.gameRenderer.getMainCamera() == null) {
            return;
        }
        Vec3 centre = entity.position().add(0, entity.getBbHeight() / 2, 0);
        if (minecraft.gameRenderer.getMainCamera().getPosition().distanceToSqr(centre) > RANGE_SQR) {
            return;
        }
        if (FilmBubbles.pop(entity, centre)) {
            // the film tears into a ring and a spray of droplets; what it held still comes out
            if (entity instanceof PlunderBubbleEntity bubble && bubble.isCarrying()) {
                ParticleOptions extra = extra(bubble);
                if (extra != null && extra != ParticleTypes.SPLASH) {
                    burst(level, centre, extra, 6, 0.15);
                }
            }
            return;
        }
        switch (entity) {
            case PlunderBubbleEntity bubble -> {
                ring(level, centre, bubble.isCarrying() ? 0.3 : 0.25, 10);
                ParticleOptions extra = extra(bubble);
                if (extra != null && bubble.isCarrying()) {
                    burst(level, centre, extra, 6, 0.15);
                }
            }
            case CombatBubbleEntity bubble -> {
                if (bubble.getType() == SoftAndWetAddon.ITEM_BUBBLE.get()) {
                    ring(level, centre, 0.3, 8);
                } else {
                    ring(level, centre, bubble.getType() == SoftAndWetAddon.CHARGED_BOMB_BUBBLE.get() ? 0.4 : 0.2, 8);
                    burst(level, centre, ParticleTypes.POOF, 3, 0.04);
                }
            }
            case EncasementBubbleEntity bubble -> ring(level, centre, 0.9, 22);
            default -> { }
        }
    }

    private static ParticleOptions extra(PlunderBubbleEntity bubble) {
        PlunderKind kind = bubble.getPlunderKind();
        return switch (kind) {
            case MOISTURE -> bubble.getCarriedLiquid() == Liquid.LAVA ? ParticleTypes.LAVA
                    : bubble.getCarriedLiquid() == Liquid.WATER ? ParticleTypes.SPLASH : null;
            case OXYGEN -> bubble.carriesFire() ? ParticleTypes.FLAME : null;
            // the heat it held comes out: what it touches catches fire
            case HEAT -> ParticleTypes.SMALL_FLAME;
            case GAS -> bubble.getGasColor() != 0
                    ? ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0xFF000000 | bubble.getGasColor())
                    : ParticleTypes.EFFECT;
            default -> null;
        };
    }

    /** Bubble-pop specks on a ring around the centre, thrown outward a little. */
    private static void ring(Level level, Vec3 centre, double radius, int count) {
        RandomSource random = level.getRandom();
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count + random.nextDouble() * 0.3;
            double b = (random.nextDouble() - 0.5) * Math.PI;
            double x = Math.cos(a) * Math.cos(b);
            double y = Math.sin(b);
            double z = Math.sin(a) * Math.cos(b);
            level.addParticle(ParticleTypes.BUBBLE_POP, centre.x + x * radius, centre.y + y * radius,
                    centre.z + z * radius, x * 0.06, y * 0.06, z * 0.06);
        }
    }

    private static void burst(Level level, Vec3 centre, ParticleOptions particle, int count, double speed) {
        RandomSource random = level.getRandom();
        for (int i = 0; i < count; i++) {
            level.addParticle(particle, centre.x, centre.y, centre.z, (random.nextDouble() - 0.5) * 2 * speed,
                    random.nextDouble() * speed, (random.nextDouble() - 0.5) * 2 * speed);
        }
    }
}
