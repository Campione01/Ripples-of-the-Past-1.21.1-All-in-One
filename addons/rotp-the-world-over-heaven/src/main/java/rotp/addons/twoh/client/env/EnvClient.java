package rotp.addons.twoh.client.env;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The environment rules on the client (ADDENDUM-52 section 3): the rules the world-rule lane's sync gives (a stub until
 * its fields exist), each with a presence that rises over a second when it appears and falls over a second when it ends;
 * the camera's weather and time ({@link EnvBlend}), which the client level reports through the hooks
 * (mixin.env.LevelEnvMixin, ClientLevelEnvMixin) so vanilla's sky, light, fog and clouds and a shader pack's sun follow
 * it; a thunder rule's flashes and distant thunder ({@link EnvThunder}). With no rule and no switch running nothing is
 * touched: every hook returns the world's own value.
 */
@OnlyIn(Dist.CLIENT)
public final class EnvClient {
    /** Where the rules come from (the world-rule lane's sync; none until its fields are given). */
    public interface Source {
        List<EnvZone> zones(ClientLevel level);
    }

    /** One rule as drawn: the newest record of it, its presence in ticks (0..TICKS), whether it has ended. */
    public static final class Tracked {
        private EnvZone zone;
        private int presence;
        private boolean gone;

        Tracked(EnvZone zone, int presence) {
            this.zone = zone;
            this.presence = presence;
        }

        public EnvZone zone() {
            return zone;
        }

        /** 0..1, eased, at the partial tick. */
        public float presence(float partial) {
            float p = gone ? presence - partial : presence + partial;
            return EnvZones.smooth(Mth.clamp(p, 0.0F, EnvBlend.TICKS) / EnvBlend.TICKS);
        }

        public boolean gone() {
            return gone;
        }
    }

    public static Source source = level -> List.of();
    @Nullable private static List<EnvZone> fixture;

    private static final EnvBlend BLEND = new EnvBlend();
    private static final Map<Long, Tracked> TRACKED = new LinkedHashMap<>();
    private static List<EnvZone> live = List.of();
    private static boolean any;
    private static boolean fresh = true;
    private static float framePartial;
    private static final RandomSource SOUND_RANDOM = RandomSource.create();

    private EnvClient() {}

    /** Offline checks and development: these rules instead of the source's (null: the source's). */
    public static void fixture(@Nullable List<EnvZone> zones) {
        fixture = zones;
    }

    /** Each client tick (not paused). */
    public static void tick(Minecraft mc, ClientLevel level) {
        List<EnvZone> zones = fixture != null ? fixture : source.zones(level);
        live = zones == null ? List.of() : zones;
        for (Tracked t : TRACKED.values()) {
            t.gone = true;
        }
        for (EnvZone zn : live) {
            Tracked t = TRACKED.get(zn.id());
            if (t == null) {
                TRACKED.put(zn.id(), new Tracked(zn, fresh ? EnvBlend.TICKS : 0));
            } else {
                t.zone = zn;
                t.gone = false;
                t.presence = Math.min(EnvBlend.TICKS, t.presence + 1);
            }
        }
        for (Iterator<Tracked> it = TRACKED.values().iterator(); it.hasNext();) {
            Tracked t = it.next();
            if (t.gone && --t.presence <= 0) {
                it.remove();
            }
        }
        fresh = false;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        BLEND.tick(live, cam.x, cam.z, world(level, 1.0F));
        any = !TRACKED.isEmpty() || !BLEND.settledOnWorld();
        if (!any) {
            return;
        }
        thunder(mc, level, cam);
    }

    private static void thunder(Minecraft mc, ClientLevel level, Vec3 cam) {
        long tick = level.getGameTime();
        EnvZone mine = BLEND.target(EnvZone.Kind.WEATHER);
        for (Tracked t : TRACKED.values()) {
            EnvZone zn = t.zone;
            if (t.gone || zn.kind() != EnvZone.Kind.WEATHER || zn.weather() != EnvZone.Weather.THUNDER) {
                continue;
            }
            if (zn.equals(mine) && EnvThunder.flashing(zn, tick)) {
                level.setSkyFlashTime(2);
            }
            if (EnvThunder.thunderAt(zn, tick)) {
                float volume = EnvThunder.volume(zn, cam.x, cam.z) * t.presence(0.0F);
                if (volume > 0.0F) {
                    EnvThunder.Strike s = EnvThunder.strikeAt(zn, tick);
                    mc.getSoundManager().play(new SimpleSoundInstance(SoundEvents.LIGHTNING_BOLT_THUNDER.getLocation(),
                            SoundSource.WEATHER, volume, s.pitch(), SOUND_RANDOM, false, 0, SoundInstance.Attenuation.NONE,
                            s.x(), cam.y + 24.0, s.z(), false));
                }
            }
        }
    }

    /** Frame start: the partial tick the hooks without one use. */
    public static void beginFrame(float partial) {
        framePartial = partial;
    }

    /** Logout or a new dimension: every rule and switch forgotten, the next tick settles in place. */
    public static void reset() {
        TRACKED.clear();
        live = List.of();
        BLEND.reset();
        any = false;
        fresh = true;
    }

    // ---- what the hooks report ----

    /** The hooks change anything (a rule exists or a switch is running). */
    public static boolean on() {
        return any;
    }

    /** The world's own weather and time where the camera is (the level's fields, the dimension's fixed time). */
    public static EnvBlend.World world(Level level, float partial) {
        float rain = Mth.lerp(partial, level.oRainLevel, level.rainLevel);
        float thunder = Mth.lerp(partial, level.oThunderLevel, level.thunderLevel) * rain;
        return new EnvBlend.World(rain, thunder, level.dimensionType().fixedTime().orElse(level.getLevelData().getDayTime()));
    }

    public static float rain(Level level, float partial) {
        return BLEND.rain(world(level, partial), partial);
    }

    public static float thunder(Level level, float partial) {
        return BLEND.thunder(world(level, partial), partial);
    }

    /** The camera's time is the level's: not in a dimension whose time is fixed (its sky ignores the time). */
    public static boolean timeOn(Level level) {
        return any && level.dimensionType().fixedTime().isEmpty();
    }

    /** The camera's day time in [0, 24000), fractional. */
    public static double dayTimeOfDay(Level level, float partial) {
        return BLEND.dayTime(world(level, partial), partial);
    }

    /** The camera's day time with the world's day count kept (the moon's phase). */
    public static long dayTime(Level level) {
        long raw = level.getLevelData().getDayTime();
        long base = Math.floorDiv(raw, 24000L) * 24000L;
        return base + (long) dayTimeOfDay(level, framePartial);
    }

    public static float framePartial() {
        return framePartial;
    }

    // ---- what the pictures read ----

    public static EnvBlend blend() {
        return BLEND;
    }

    /** Every rule drawn now, the ended ones fading. */
    public static Collection<Tracked> tracked() {
        return TRACKED.values();
    }

    /** The rules in force (what the camera's switch picks from). */
    public static List<EnvZone> live() {
        return live;
    }

    /** A weather rule's columns reach the camera's precipitation (its far columns, the band past its wall). */
    public static boolean precipitationNear(double x, double z) {
        if (!any) {
            return false;
        }
        for (Tracked t : TRACKED.values()) {
            if (t.zone.kind() == EnvZone.Kind.WEATHER && t.zone.depthIn(x, z) > -(EnvZones.FAR_COLUMNS + 1.5)) {
                return true;
            }
        }
        return false;
    }

    /** The drawn rules of one kind. */
    public static List<Tracked> of(EnvZone.Kind kind) {
        List<Tracked> out = new ArrayList<>();
        for (Tracked t : TRACKED.values()) {
            if (t.zone.kind() == kind) {
                out.add(t);
            }
        }
        return out;
    }

    /** The weather rule over a column (the newest, most specific, in force or fading), or null: the world's own. */
    @Nullable
    public static Tracked column(int x, int z) {
        Tracked best = null;
        for (Tracked t : TRACKED.values()) {
            EnvZone zn = t.zone;
            if (zn.kind() == EnvZone.Kind.WEATHER && zn.depthIn(x + 0.5, z + 0.5) > 0.0
                    && (best == null || EnvZones.before(zn, best.zone))) {
                best = t;
            }
        }
        return best;
    }

    /** The column is the world's own, within the band outside a weather rule's wall. */
    public static boolean nearWall(int x, int z) {
        for (Tracked t : TRACKED.values()) {
            EnvZone zn = t.zone;
            if (zn.kind() == EnvZone.Kind.WEATHER && zn.walled()) {
                double d = zn.depthIn(x + 0.5, z + 0.5);
                if (d > -EnvZones.WALL_BAND && d <= 0.0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The rule flashes now (its sky, seen from anywhere). */
    public static boolean flashing(EnvZone zone, long gameTime) {
        return zone.kind() == EnvZone.Kind.WEATHER && zone.weather() == EnvZone.Weather.THUNDER
                && EnvThunder.flashing(zone, gameTime);
    }
}
