package rotp.addons.twoh.client.env.real;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.env.EnvBlend;
import rotp.addons.twoh.client.env.EnvClient;
import rotp.addons.twoh.client.env.EnvGravity;
import rotp.addons.twoh.client.env.EnvLook;
import rotp.addons.twoh.client.env.EnvSky;
import rotp.addons.twoh.client.env.EnvZone;
import rotp.addons.twoh.client.env.EnvZones;
import rotp.addons.twoh.client.env.EyeLight;
import rotp.addons.twoh.client.realm.HeavenRealm;

/**
 * The realistic version of the environment rules' picture (ADDENDUM-52 section 3; env_mock.real_layers): over the frame
 * (after a pack's final image), before the batch, {@link RealEnvPass} relights the scene across the walls and lays the
 * rules' media and strong gravity's pressed dust; into the batch go the rain as thin streaks (lines with a coloured
 * medium and no light, at the frame's size), the snow's flakes and the gravity motes (round dots of the same medium: full
 * size, where the volume layer's lower resolution loses a speck of a pixel). The world's own
 * precipitation stays vanilla's (EnvPrecipRenderer draws its columns; a rule's are these instead).
 */
@OnlyIn(Dist.CLIENT)
public final class RealEnv implements RealFxItem {
    public static final RealEnv INSTANCE = new RealEnv();
    /**
     * A streak's width in pixels at its distance: the line's medium covers 1.78 times its width (its profile and window),
     * so 0.56 covers one pixel's worth across, as the prototype's 1-pixel streak at the frame's size.
     */
    static final float STREAK_PIXELS = 0.56F;
    /** A flake's or a mote's dot: the medium's round profile covers the area of the prototype's Gaussian at 1.3 x its radius. */
    static final float DOT_WIDTH = 1.3F;
    /** And never wider than 2 pixels' radius: a speck near the eye stays a speck (the prototype's 7 x 7 splat). */
    static final float DOT_MAX_PIXELS = 2.0F;

    private final RealEnvPass pass = new RealEnvPass();

    private RealEnv() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.ENV;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return EnvClient.on() && !EnvClient.tracked().isEmpty();
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(RealEnvPass.SPEC);
    }

    @Override
    public void tick(ClientLevel level) {
        pass.releaseIdle(System.nanoTime());
    }

    @Override
    public void close() {
        pass.close();
    }

    @Override
    public void collect(RealFxFrame f) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = f.level();
        if (mc.player == null) {
            return;
        }
        float partial = f.partial();
        Vec3 cam = f.camera();
        boolean realm = HeavenRealm.isRealm(level);
        long now = level.getGameTime();
        float gamma = mc.options.gamma().get().floatValue();
        int chunks = mc.options.getEffectiveRenderDistance();
        float lookEast = f.view().fwd().x;
        Biome biome = level.getBiome(BlockPos.containing(cam)).value();
        float[] skyBase = EnvSky.rgb(biome.getSkyColor());
        float[] fogBase = EnvSky.rgb(biome.getFogColor());
        EnvBlend blend = EnvClient.blend();
        EnvBlend.World world = EnvClient.world(level, partial);
        RealEnvMath.State worldState = new RealEnvMath.State(world.dayTime(), world.rain(), world.thunder(), false);
        RealEnvMath.State camState = new RealEnvMath.State(
                EnvClient.timeOn(level) ? EnvClient.dayTimeOfDay(level, 1.0F) : world.dayTime(), EnvClient.rain(level, 1.0F),
                EnvClient.thunder(level, 1.0F), level.getSkyFlashTime() > 0);
        float[] camLight = RealEnvMath.light(camState, gamma, 15.0F, 0.0F);
        float[] realmLight = realm ? EyeLight.at(mc, level, mc.player, cam, partial) : null;
        List<RealEnvMath.Zone> zones = new ArrayList<>();
        for (EnvClient.Tracked t : EnvClient.tracked()) {
            EnvZone zn = t.zone();
            float w = t.presence(partial);
            boolean passKind = zn.walled() && zn.kind() != EnvZone.Kind.GRAVITY
                    || zn.kind() == EnvZone.Kind.GRAVITY && zn.gravity() > 1.0F;
            // a rule past the render distance is not seen (its medium neither)
            if (w <= 0.0F || !passKind || outside(zn, cam) > chunks * 16.0 + EnvZones.FAR_COLUMNS) {
                continue;
            }
            RealEnvMath.State st = state(zn, world);
            float[] fog = realm ? RealEnvMath.REALM_FOG
                    : EnvSky.fogColor(fogBase, skyBase, st.tod(), st.rain(), st.thunder(), lookEast, 0.0F, chunks);
            float kcam = zn.kind() != EnvZone.Kind.GRAVITY && zn.equals(blend.target(zn.kind()))
                    ? blend.progress(zn.kind(), partial) : 0.0F;
            int bx = (int) Math.floor(zn.walled() ? zn.cx() : cam.x);
            int bz = (int) Math.floor(zn.walled() ? zn.cz() : cam.z);
            double base = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            zones.add(new RealEnvMath.Zone(zn, w, kcam, zn.contains(cam.x, cam.z), EnvClient.flashing(zn, now), st, fog, base));
        }
        zones.sort((a, b) -> Double.compare(outside(a.zone(), cam), outside(b.zone(), cam)));
        if (!zones.isEmpty()) {
            float[] worldLight = RealEnvMath.light(worldState, gamma, 15.0F, 0.0F);
            float[] worldFog = EnvSky.fogColor(fogBase, skyBase, worldState.tod(), worldState.rain(), worldState.thunder(),
                    lookEast, 0.0F, chunks);
            RealEnvPass.Params p = RealEnvMath.params(zones, cam.x, cam.y, cam.z, camLight, worldLight, worldFog,
                    realm ? realmLight : camLight, gamma, realm);
            RenderTarget main = mc.getMainRenderTarget();
            try {
                pass.draw(main.getColorTextureId(), main.frameBufferId, main.width, main.height, f.view(), RealFx.frameDepthA(), p,
                        System.nanoTime());
            } catch (RuntimeException | LinkageError e) {
                RealFx.report("the environment rules' pass", e);
                return;
            }
        }
        sprites(f, level, cam, partial, now, world, camState, camLight, realmLight, skyBase, gamma);
    }

    private static RealEnvMath.State state(EnvZone zn, EnvBlend.World world) {
        return switch (zn.kind()) {
            case TIME -> new RealEnvMath.State(zn.dayTime(), world.rain(), world.thunder(), false);
            case WEATHER -> new RealEnvMath.State(world.dayTime(), zn.weather().rain, zn.weather().thunder, false);
            case GRAVITY -> new RealEnvMath.State(world.dayTime(), world.rain(), world.thunder(), false);
        };
    }

    private static double outside(EnvZone zn, Vec3 cam) {
        return Math.max(0.0, -zn.depthIn(cam.x, cam.z));
    }

    private static void sprites(RealFxFrame f, ClientLevel level, Vec3 cam, float partial, long now, EnvBlend.World world,
                                RealEnvMath.State camState, float[] camLight, float[] realmLight, float[] skyBase, float gamma) {
        double t = (now + partial) / 20.0;
        RealEnvMath.Ground ground = (x, z) -> level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        RealFxBatch batch = f.batch();
        float pixel = f.view().pixelAngle();
        List<RealEnvMath.Sprite> out = new ArrayList<>();
        for (EnvClient.Tracked tr : EnvClient.tracked()) {
            EnvZone zn = tr.zone();
            float w = tr.presence(partial);
            double away = outside(zn, cam);
            if (w <= 0.0F || away > EnvLook.RAIN_RADIUS + 1.0) {
                continue;
            }
            out.clear();
            RealEnvMath.Owns owns = (x, z) -> EnvClient.column(x, z) == tr;
            if (zn.kind() == EnvZone.Kind.WEATHER && zn.weather().precip == EnvZone.Precip.RAIN) {
                RealEnvMath.State st = state(zn, world);
                float[] sky;
                float[] lm;
                if (realmLight != null) {
                    lm = RealEnvMath.lin(realmLight);
                    sky = new float[] {lm[0] * 0.5F, lm[1] * 0.5F, lm[2] * 0.5F};
                } else {
                    sky = RealEnvMath.lin(EnvSky.skyColor(skyBase, st.tod(), st.rain(), st.thunder(), 0.0F));
                    lm = RealEnvMath.lin(RealEnvMath.light(st, gamma, 15.0F, 0.0F));
                }
                float[] base = {0.55F * sky[0] + 0.45F * lm[0], 0.55F * sky[1] + 0.45F * lm[1], 0.55F * sky[2] + 0.45F * lm[2]};
                float glint = 0.5F * EnvSky.dayFactor(st.tod()) * (1.0F - st.rain() * 0.6F);
                float flash = EnvClient.flashing(zn, now) ? EnvLook.FLASH_DROP : 0.0F;
                RealEnvMath.drops(cam.x, cam.y, cam.z, t, ground, owns, base, EnvSky.sunDir(st.tod()), glint, flash, w, out);
                for (RealEnvMath.Sprite s : out) {
                    float dist = (float) Math.sqrt(s.x() * s.x() + s.y() * s.y() + s.z() * s.z());
                    float width = Math.max(1.0e-3F, STREAK_PIXELS * pixel * dist);
                    batch.lineGlow(s.x(), s.y(), s.z(), 1.0F, s.x() - s.tx(), s.y() - s.ty(), s.z() - s.tz(), 1.0F, 0.0F, 0.0F, 0.0F,
                            width, s.r(), s.g(), s.b(), s.a());
                }
            } else if (zn.kind() == EnvZone.Kind.WEATHER && zn.weather().precip == EnvZone.Precip.SNOW) {
                RealEnvMath.State st = state(zn, world);
                float[] c = realmLight != null ? RealEnvMath.lin(realmLight)
                        : RealEnvMath.lin(RealEnvMath.light(st, gamma, 15.0F, 3.75F));
                RealEnvMath.flakes(cam.x, cam.y, cam.z, t, ground, owns, new float[] {c[0] * 0.95F, c[1] * 0.95F, c[2] * 0.95F}, w,
                        out);
                dots(batch, out, pixel);
            } else if (zn.kind() == EnvZone.Kind.GRAVITY && away <= EnvGravity.RADIUS + 1.0) {
                List<EnvGravity.Mote> motes = EnvGravity.motes(zn, cam.x, cam.z, t, (x, z) -> ground.at(x, z), w);
                float[] dust = realmLight != null ? new float[] {RealEnvMath.lin(0.85F), RealEnvMath.lin(0.85F), RealEnvMath.lin(0.85F)}
                        : RealEnvMath.lin(EnvSky.rgb(EnvLook.DUST));
                float[] light = RealEnvMath.lin(realmLight != null ? realmLight : camLight);
                RealEnvMath.motes(motes, cam.x, cam.y, cam.z, dust, light, EnvSky.sunDir(camState.tod()),
                        EnvSky.dayFactor(camState.tod()), out);
                dots(batch, out, pixel);
            }
        }
    }

    static void dots(RealFxBatch batch, List<RealEnvMath.Sprite> out, float pixel) {
        for (RealEnvMath.Sprite s : out) {
            float dist = (float) Math.sqrt(s.x() * s.x() + s.y() * s.y() + s.z() * s.z());
            float width = DOT_WIDTH * Math.min(s.radius(), DOT_MAX_PIXELS * pixel * dist);
            batch.lineGlow(s.x(), s.y(), s.z(), 1.0F, s.x(), s.y(), s.z(), 1.0F, 0.0F, 0.0F, 0.0F, width, s.r(), s.g(), s.b(), s.a());
        }
    }
}
