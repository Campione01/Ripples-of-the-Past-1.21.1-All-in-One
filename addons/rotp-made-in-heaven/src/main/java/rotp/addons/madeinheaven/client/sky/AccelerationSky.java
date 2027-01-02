package rotp.addons.madeinheaven.client.sky;

import javax.annotation.Nullable;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.client.render.ClientSkyPresentation;
import rotp.core.api.client.render.ClientSkyPresentationProviders;
import rotp.core.client.NightVisionView;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.state.TimeAccelerationState;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * The accelerating universe's sky on every client where the acceleration's time runs (PFB-17): vanilla's own sky at
 * the day time's real rate (SkyClock), through the core's sky presentation. The world's light and the stars are the
 * frame's means of vanilla's curves, eased into the day's mean past two turns a second so the sky never flickers; the
 * sky colour and the clouds read the presented time of day, which carries the same daylight; the fog, which vanilla
 * reads from the unpresented day time, gets the same mean here. Without shaders AccelerationSkyRenderer draws the sky
 * with the sun and the moon as they race (CelestialSmear); under a shader pack the pack keeps its own sky, with their trail in the place
 * of vanilla's sun (SunRing) or laid into its picture. An ordinary sky of a mod's own stays too, and their round trail is added over it.
 */
@OnlyIn(Dist.CLIENT)
public final class AccelerationSky {
    // Just under the cinematic's days and a time erase's own presentation, which come first while they run.
    static final int PRIORITY = ClientSkyPresentationProviders.HIGHEST_PRIORITY - 3;
    private static final double[] KERNEL = {0.0D, 1.0D, 4.0D, 6.0D, 4.0D, 1.0D, 0.0D};
    private static final float[] REAL = new float[SkyCycle.CURVES];
    private static final float[] SHOWN = new float[SkyCycle.CURVES];
    private static final double[] FOG = new double[3];
    private static final float[] COLOUR = new float[3];
    private static final ClientSkyPresentation PRESENTATION = new ClientSkyPresentation() {
        @Override
        public float timeOfDay(float original, float partialTick) {
            return SkyClock.presentedTimeOfDay();
        }

        @Override
        public float skyDarken(float original, float partialTick) {
            return light(partialTick);
        }

        @Override
        public float starBrightness(float original, float partialTick) {
            return SkyClock.shown(SkyCycle.STARS);
        }
    };

    private AccelerationSky() {}

    /** At client construction. */
    public static void register() {
        ClientSkyPresentationProviders.register(MadeInHeavenAddon.id("acceleration_sky"), PRIORITY,
                query -> presentation(query.level()));
        AccelerationSkyRenderer.register();
        CelestialSmear.register();
        if (RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CLIENT_SKY_BODIES_V1)) {
            SunRing.register();
        }
    }

    @Nullable
    private static ClientSkyPresentation presentation(ClientLevel level) {
        return SkyClock.running(level) ? PRESENTATION : null;
    }

    /** How fast the clouds race, 0 to 1. */
    static float strength(ClientLevel level) {
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(level);
        return AccelerationSkyRules.strength(state.active() && state.covers(level), state.phase());
    }

    // ClientLevel.getSkyDarken with the frame's light: 0.2 + 0.8 x the weather's share x the light before the weather.
    private static float light(float partialTick) {
        ClientLevel level = Minecraft.getInstance().level;
        float weather = 1.0F;
        if (level != null) {
            weather = (1.0F - level.getRainLevel(partialTick) * 5.0F / 16.0F)
                    * (1.0F - level.getThunderLevel(partialTick) * 5.0F / 16.0F);
        }
        return 0.2F + 0.8F * weather * SkyClock.shown(SkyCycle.LIGHT);
    }

    /**
     * FogRenderer.setupColor reads the unpresented day time for the fog's brightness and its sunrise tint: in the plain
     * case (open air, no fog effect on the camera) that part is taken out of the colour again and the frame's mean of it
     * put in, under vanilla's own rain, thunder, void and boss darkening; elsewhere the colour stays vanilla's.
     */
    private static void correctFog(ViewportEvent.ComputeFogColor event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        Camera camera = event.getCamera();
        if (level == null || !SkyClock.running(level) || !AccelerationSkyRenderer.vanillaSky(level)
                || camera.getFluidInCamera() != FogType.NONE
                || camera.getEntity() instanceof LivingEntity living && (living.hasEffect(MobEffects.BLINDNESS)
                        || living.hasEffect(MobEffects.DARKNESS) || living.hasEffect(MobEffects.NIGHT_VISION)
                        || NightVisionView.seesInTheDark(living))) {
            return;
        }
        float partial = (float) event.getPartialTick();
        int chunks = minecraft.options.getEffectiveRenderDistance();
        boolean tint = chunks >= 4;
        float lookX = camera.getLookVector().x();
        double real = SkyCycle.timeOfDay(level.getDayTime());
        for (int curve = 0; curve < SkyCycle.CURVES; curve++) {
            REAL[curve] = (float) SkyCycle.curve(curve, real);
            SHOWN[curve] = SkyClock.shown(curve);
        }
        biomeFog(level, camera.getPosition());
        double keep = Math.pow(0.25D + 0.75D * chunks / 32.0D, 0.25D);
        float rain = level.getRainLevel(partial);
        float thunder = level.getThunderLevel(partial);
        double darkness = (camera.getPosition().y - level.getMinBuildHeight()) * level.getLevelData().getClearColorScale();
        double voidShare = darkness < 1.0D ? Math.max(0.0D, darkness) * Math.max(0.0D, darkness) : 1.0D;
        float boss = minecraft.gameRenderer.getDarkenWorldAmount(partial);
        boolean ownSky = CosmosPackRouter.general() == CosmosPackRoute.NO_SHADERS;
        COLOUR[0] = event.getRed();
        COLOUR[1] = event.getGreen();
        COLOUR[2] = event.getBlue();
        for (int channel = 0; channel < 3; channel++) {
            double weather = (1.0D - rain * (channel == 2 ? 0.4D : 0.5D)) * (1.0D - thunder * 0.5D)
                    * (1.0D - boss * (channel == 0 ? 0.3D : 0.4D)) * voidShare;
            double change = SkyCycle.fog(channel, FOG[channel], SHOWN, lookX, tint)
                    - SkyCycle.fog(channel, FOG[channel], REAL, lookX, tint);
            COLOUR[channel] = (float) Math.max(0.0D, COLOUR[channel] + weather * keep * change);
            if (ownSky) {
                COLOUR[channel] = (float) Math.min(1.0D, COLOUR[channel] * (1.0D + (SkyCycle.seenMeanFog(channel) - 1.0D) * SkyClock.averaging()));
            }
        }
        event.setRed(COLOUR[0]);
        event.setGreen(COLOUR[1]);
        event.setBlue(COLOUR[2]);
    }

    // CubicSampler.gaussianSampleVec3 of the biomes' fog colours around the camera, as FogRenderer takes it.
    private static void biomeFog(ClientLevel level, Vec3 camera) {
        BiomeManager biomes = level.getBiomeManager();
        double x = (camera.x - 2.0D) * 0.25D;
        double y = (camera.y - 2.0D) * 0.25D;
        double z = (camera.z - 2.0D) * 0.25D;
        int i = Mth.floor(x);
        int j = Mth.floor(y);
        int k = Mth.floor(z);
        double fx = x - i;
        double fy = y - j;
        double fz = z - k;
        double total = 0.0D;
        FOG[0] = 0.0D;
        FOG[1] = 0.0D;
        FOG[2] = 0.0D;
        for (int a = 0; a < 6; a++) {
            double wa = Mth.lerp(fx, KERNEL[a + 1], KERNEL[a]);
            for (int b = 0; b < 6; b++) {
                double wb = Mth.lerp(fy, KERNEL[b + 1], KERNEL[b]);
                for (int c = 0; c < 6; c++) {
                    double weight = wa * wb * Mth.lerp(fz, KERNEL[c + 1], KERNEL[c]);
                    Holder<Biome> biome = biomes.getNoiseBiomeAtQuart(i - 2 + a, j - 2 + b, k - 2 + c);
                    int fog = biome.value().getFogColor();
                    total += weight;
                    FOG[0] += weight * (fog >> 16 & 0xFF) / 255.0D;
                    FOG[1] += weight * (fog >> 8 & 0xFF) / 255.0D;
                    FOG[2] += weight * (fog & 0xFF) / 255.0D;
                }
            }
        }
        for (int channel = 0; channel < 3; channel++) {
            FOG[channel] /= total;
        }
    }

    @EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class Events {
        private Events() {}

        @SubscribeEvent
        public static void onRenderFrame(RenderFrameEvent.Pre event) {
            SkyClock.beginFrame(event.getPartialTick());
        }

        // Before any colour another effect sets outright, which then stands as it is.
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onFogColor(ViewportEvent.ComputeFogColor event) {
            correctFog(event);
        }

        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
                ClientLevel level = Minecraft.getInstance().level;
                if (level != null) {
                    CelestialSmear.afterSky(level);
                    CelestialSmear.addRing(event, level);
                }
            }
            else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                CelestialSmear.renderOverPack(event);
            }
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            SkyClock.leave();
            AccelerationSkyRenderer.release();
            CelestialSmear.release();
            StarTrails.release();
        }

        @SubscribeEvent
        public static void onLevelUnload(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                SkyClock.leave();
                CelestialSmear.release();
            }
        }
    }

    @EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(AccelerationClock::register);
        }

        @SubscribeEvent
        public static void registerShaders(RegisterShadersEvent event) {
            CelestialSmear.onRegisterShaders(event);
            StarTrails.onRegisterShaders(event);
        }
    }
}
