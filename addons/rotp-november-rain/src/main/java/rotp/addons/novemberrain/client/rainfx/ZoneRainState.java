package rotp.addons.novemberrain.client.rainfx;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntLinkedOpenHashSet;

import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.NovemberRainStandEntity;
import rotp.addons.novemberrain.NovemberRainZones;
import rotp.addons.novemberrain.ability.LightRainAbility;
import rotp.addons.novemberrain.ability.RainShieldAbility;
import rotp.addons.novemberrain.client.rainfx.own.OwnRainPass;
import rotp.addons.novemberrain.rainfx.OwnRainDrops;
import rotp.addons.novemberrain.rainfx.RainColumnBounds;
import rotp.addons.novemberrain.rainfx.RainColumnBounds.Landing;
import rotp.addons.novemberrain.rainfx.RainColumns;
import rotp.addons.novemberrain.rainfx.RainFxScope;
import rotp.addons.novemberrain.rainfx.RainFxShape;
import rotp.addons.novemberrain.rainfx.WetLook;
import rotp.addons.novemberrain.rainfx.ZoneRainField;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.ClientTimeStopHandler;
import rotp.core.powersystem.entityaction.EntityActionInstance;

/**
 * The client's November Rain zones: every tracked Stand and every Precision Drop column, read once a tick. Each zone
 * keeps its shape, its eased intensity, its columns (start under the Stand, landing, light) for the weather pass, its
 * field and wetness for the own pass, and spawns its splashes and rain sound. Drips stand in only for a failed path.
 */
@EventBusSubscriber(modid = NovemberRainAddon.MOD_ID, value = Dist.CLIENT)
public final class ZoneRainState {
    /** Zones are kept and drawn up to this far from the camera. */
    public static final double FX_RANGE = 64.0D;
    static final float EASE_STEP = 0.25F;
    private static final double SOUND_RANGE = 24.0D;
    private static final float TICK_SECONDS = 0.05F;
    private static final IntLinkedOpenHashSet STANDS = new IntLinkedOpenHashSet();
    private static final Int2ObjectLinkedOpenHashMap<Zone> ZONES = new Int2ObjectLinkedOpenHashMap<>();
    private static int nextDropId = -1;
    private static RainFxScope scope = RainFxScope.VANILLA;

    /** A drawn column: its centre's offset from the Stand, look, start and landing, light and UV phase. */
    public record DrawColumn(double dx, double dz, float w, boolean wall, float tangent, float width, double top,
            double bottom, Landing.Kind kind, int light, int hash) {}

    /** One zone on this client. */
    public static final class Zone {
        final int id;
        final boolean dropColumn;
        RainFxShape shape = RainFxShape.NONE;
        RainFxShape live = RainFxShape.NONE;
        float shown;
        double x;
        double y;
        double z;
        double xo;
        double zo;
        float yaw;
        float bodyYaw;
        double sink = -1.0D;
        double size = 1.0D;
        double body = 1.0D;
        List<DrawColumn> columns = List.of();
        @Nullable
        ZoneRainField field;
        float wet;
        float realWet;
        int dropTicks;
        double dropTop;
        double dropBottom;
        double slantX;
        double slantZ;
        int soundCounter;
        boolean gone;
        boolean seen;

        Zone(int id, boolean dropColumn) {
            this.id = id;
            this.dropColumn = dropColumn;
        }

        public int id() {
            return id;
        }

        public RainFxShape shape() {
            return shape;
        }

        /** The eased intensity drawn now. */
        public float shown() {
            return shown;
        }

        public RainFxScope scope() {
            return scope;
        }

        public float yaw() {
            return yaw;
        }

        public float bodyYaw() {
            return bodyYaw;
        }

        public double sink() {
            return sink;
        }

        /** The zone's width against a person-sized user's. */
        public double size() {
            return size;
        }

        /** The size the Stand's body is drawn at, which the rain falls from. */
        public double body() {
            return body;
        }

        public double y() {
            return y;
        }

        public double x(float partial) {
            return Mth.lerp(partial, xo, x);
        }

        public double z(float partial) {
            return Mth.lerp(partial, zo, z);
        }

        public List<DrawColumn> columns() {
            return columns;
        }

        @Nullable
        public ZoneRainField field() {
            return field;
        }

        /** The zone's wetness with the real rain's share taken out (4.8.6). */
        public float localWet() {
            return WetLook.fadeForRealRain(wet, realWet);
        }

        public boolean dropColumn() {
            return dropColumn;
        }

        public double dropTop() {
            return dropTop;
        }

        public double dropBottom() {
            return dropBottom;
        }

        /** Where a drop column's top stands from its landing (x, z), sideways; 0, 0 for a plumb column. */
        public double slantX() {
            return slantX;
        }

        public double slantZ() {
            return slantZ;
        }

        /** The box the zone's rain can fill. */
        public AABB box() {
            if (dropColumn) {
                return new AABB(Math.min(x, x + slantX) - 0.5D, dropBottom, Math.min(z, z + slantZ) - 0.5D,
                        Math.max(x, x + slantX) + 0.5D, dropTop, Math.max(z, z + slantZ) + 0.5D);
            }
            double radius = NovemberRainZones.RADIUS * size;
            return new AABB(Math.min(x, xo) - radius, y - NovemberRainZones.MAX_FALL, Math.min(z, zo) - radius,
                    Math.max(x, xo) + radius, y + NovemberRainZones.HEIGHT * body, Math.max(z, zo) + radius);
        }

        /** Rain is drawn (or still fading, or the ground still drying). */
        public boolean active() {
            return shown > 0.0F;
        }
    }

    private ZoneRainState() {}

    public static Collection<Zone> zones() {
        return ZONES.values();
    }

    public static boolean hasZones() {
        return !ZONES.isEmpty();
    }

    public static RainFxScope scope() {
        return scope;
    }

    /** A plumb column from its top down by length. */
    public static void addDropColumn(double x, double top, double z, double length) {
        addDropColumn(x, top, z, 0.0D, -length, 0.0D);
    }

    /**
     * A drop column from the server (RAIN_COLUMN: Precision Drop's plumb drop, the rain thread's slanted thread): one
     * narrow column for DROP_TICKS ticks from its top (x, top, z) to its landing, (dx, dy, dz) from there. The zone stands
     * at the landing, the top leans away from it.
     */
    public static void addDropColumn(double x, double top, double z, double dx, double dy, double dz) {
        double length = -dy;
        Zone zone = new Zone(nextDropId--, true);
        if (nextDropId < -1_000_000) {
            nextDropId = -1;
        }
        zone.x = zone.xo = x + dx;
        zone.z = zone.zo = z + dz;
        zone.slantX = -dx;
        zone.slantZ = -dz;
        zone.y = top - length;
        zone.dropTop = top;
        zone.dropBottom = top - Math.max(length, 0.25D);
        zone.shape = zone.live = RainFxShape.DROP;
        zone.dropTicks = RainFxShape.DROP_TICKS;
        zone.shown = RainFxShape.DROP.intensity();
        ZONES.put(zone.id, zone);
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof NovemberRainStandEntity stand) {
            STANDS.add(stand.getId());
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof NovemberRainStandEntity stand) {
            STANDS.remove(stand.getId());
        }
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            clear();
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        ScopeDetection.forget();
    }

    private static void clear() {
        STANDS.clear();
        ZONES.clear();
        scope = RainFxScope.VANILLA;
        ZoneRainRenderer.forget();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameMode == null || minecraft.level == null || minecraft.player == null) {
            clear();
            return;
        }
        ClientLevel level = minecraft.level;
        if (minecraft.isPaused()) {
            return;
        }
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        boolean frozen = ClientTimeStopHandler.shouldFreezeVisualTick();
        for (Zone zone : ZONES.values()) {
            zone.seen = false;
        }
        for (int id : STANDS) {
            Entity entity = level.getEntity(id);
            if (entity instanceof NovemberRainStandEntity stand) {
                Zone zone = ZONES.get(id);
                if (zone == null) {
                    zone = new Zone(id, false);
                    zone.x = zone.xo = stand.getX();
                    zone.z = zone.zo = stand.getZ();
                    ZONES.put(id, zone);
                }
                zone.seen = true;
                follow(zone, stand, frozen);
            }
        }
        boolean anyLive = false;
        for (Zone zone : ZONES.values()) {
            anyLive |= zone.live != RainFxShape.NONE || zone.shown > 0.0F || zone.wet > 0.01F;
        }
        scope = anyLive ? ScopeDetection.scope(level) : scope;
        RandomSource random = level.random;
        Iterator<Zone> zones = ZONES.values().iterator();
        while (zones.hasNext()) {
            Zone zone = zones.next();
            // in stopped time a drop's count, the fades and the drying wait with the rest of the world
            if (zone.dropColumn) {
                if (!frozen) {
                    zone.live = zone.dropTicks-- > 0 ? RainFxShape.DROP : RainFxShape.NONE;
                    zone.shown = approach(zone.shown, zone.live == RainFxShape.NONE ? 0.0F : RainFxShape.DROP.intensity());
                }
            }
            else if (!zone.seen) {
                zone.gone = true;
                zone.live = RainFxShape.NONE;
                zone.shown = frozen ? zone.shown : approach(zone.shown, 0.0F);
            }
            if (!frozen) {
                float wetTarget = zone.live != RainFxShape.NONE && !zone.dropColumn ? 1.0F : 0.0F;
                zone.wet = WetLook.ease(zone.wet, wetTarget, TICK_SECONDS);
                zone.realWet = WetLook.ease(zone.realWet, realRain(level, zone), TICK_SECONDS);
            }
            if ((zone.gone || zone.dropColumn) && zone.shown <= 0.0F && zone.wet < 0.01F
                    || zone.dropColumn && zone.dropTicks < -RainFxShape.DROP_TICKS) {
                zones.remove();
                continue;
            }
            if (zone.shown <= 0.0F || camera.distanceToSqr(zone.x, zone.y, zone.z) > FX_RANGE * FX_RANGE) {
                continue;
            }
            // a drop's column is built once, as it comes: it has no Stand to rebuild it from
            if (!zone.dropColumn && !zone.gone && zone.live != RainFxShape.NONE) {
                if (level.getEntity(zone.id) instanceof NovemberRainStandEntity stand) {
                    rebuild(level, zone, stand);
                }
            }
            else if (zone.dropColumn && zone.columns.isEmpty()) {
                zone.columns = List.of(new DrawColumn(0.0D, 0.0D, 1.0F, false, 0.0F, RainColumns.DROP_WIDTH,
                        zone.dropTop, zone.dropBottom, Landing.Kind.SOLID,
                        LevelRenderer.getLightColor(level, BlockPos.containing(zone.x, zone.dropBottom + 0.01D, zone.z)),
                        OwnRainDrops.mix(zone.id, 3)));
            }
            if (!frozen) {
                splashes(minecraft, level, zone, random, camera);
                if (drips(level, zone)) {
                    dripFallback(minecraft, level, zone, random);
                }
            }
        }
    }

    private static void follow(Zone zone, NovemberRainStandEntity stand, boolean frozen) {
        EntityActionInstance action = stand.getCurStandAction();
        RainFxShape live = RainFxShape.of(stand);
        boolean starts = zone.live == RainFxShape.NONE && live != RainFxShape.NONE;
        zone.live = live;
        if (live != RainFxShape.NONE) {
            zone.shape = live;
        }
        if (!frozen) {
            zone.shown = approach(zone.shown, live == RainFxShape.NONE ? 0.0F : RainFxShape.intensity(action));
        }
        zone.gone = false;
        // the rain still falling and the ground it wet stay where they fell while they fade
        if (live == RainFxShape.NONE && (zone.shown > 0.0F || zone.wet > 0.01F)) {
            zone.xo = zone.x;
            zone.zo = zone.z;
            return;
        }
        zone.xo = starts ? stand.getX() : zone.x;
        zone.zo = starts ? stand.getZ() : zone.z;
        zone.x = stand.getX();
        zone.y = stand.getY();
        zone.z = stand.getZ();
        zone.yaw = stand.getYRot();
        zone.bodyYaw = stand.yBodyRot;
        zone.sink = RainFxShape.sinkSeconds(action);
        zone.size = NovemberRainZones.size(stand);
        zone.body = stand.getScale();
    }

    /** Columns for the weather pass (and the probe and drips), and the field for the own pass. */
    private static void rebuild(ClientLevel level, Zone zone, NovemberRainStandEntity stand) {
        boolean boosted = scope == RainFxScope.STREAKS;
        List<RainColumns.Column> layout = RainColumns.columns(zone.shape, stand.getX(), stand.getZ(), stand.getYRot(), boosted,
                zone.size);
        List<DrawColumn> columns = new ArrayList<>(layout.size());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < layout.size(); i++) {
            RainColumns.Column c = layout.get(i);
            double half = c.width() * 0.5D;
            double top = RainColumnBounds.columnTop(stand, c.x() - half, c.z() - half, c.x() + half, c.z() + half, zone.sink);
            Landing landing = RainColumnBounds.floor(level, c.x(), c.z(), top, stand.getY());
            if (landing == null) {
                continue;
            }
            pos.set(c.x(), landing.y() + 0.01D, c.z());
            columns.add(new DrawColumn(c.x() - stand.getX(), c.z() - stand.getZ(), c.w(), c.wall(), c.tangent(), c.width(),
                    top, landing.y(), landing.kind(), LevelRenderer.getLightColor(level, pos),
                    OwnRainDrops.mix(stand.getId() * 31 + i, 3)));
        }
        zone.columns = columns;
        if (scope == RainFxScope.OWN) {
            zone.field = ZoneRainField.build(level, stand, zone.shape, zone.shown, zone.sink);
        }
    }

    /** The world's rain at the zone, 0 where its biome does not rain (the pack's own wetness takes over there). */
    private static float realRain(ClientLevel level, Zone zone) {
        BlockPos at = BlockPos.containing(zone.x, zone.y, zone.z);
        return level.getBiome(at).value().getPrecipitationAt(at) == Biome.Precipitation.RAIN ? level.getRainLevel(1.0F) : 0.0F;
    }

    /** Ground splashes at random columns, vanilla's rule (smoke on hot ground), and the rain sound. */
    private static void splashes(Minecraft minecraft, ClientLevel level, Zone zone, RandomSource random, Vec3 camera) {
        if (zone.columns.isEmpty() || zone.live == RainFxShape.NONE) {
            return;
        }
        ParticleStatus status = minecraft.options.particles().get();
        int count = status == ParticleStatus.MINIMAL ? 0 : RainColumns.splashCount(zone.shape, zone.size);
        if (status == ParticleStatus.DECREASED) {
            count /= 2;
        }
        boolean particles = ClientRenderCompatibility.shaderWeatherParticles();
        boolean own = scope == RainFxScope.OWN && !drips(level, zone);
        DrawColumn soundAt = null;
        for (int n = 0; n < Math.max(count, 1); n++) {
            DrawColumn c = zone.columns.get(random.nextInt(zone.columns.size()));
            if (c.kind() == Landing.Kind.NONE || c.wall()) {
                continue;
            }
            soundAt = c;
            if (n >= count || !particles) {
                continue;
            }
            double half = c.width() * 0.5D;
            double x = zone.x + c.dx() + (random.nextDouble() - 0.5D) * 2.0D * half;
            double z = zone.z + c.dz() + (random.nextDouble() - 0.5D) * 2.0D * half;
            if (c.kind() == Landing.Kind.HOT) {
                level.addParticle(ParticleTypes.SMOKE, x, c.bottom(), z, 0.0D, 0.0D, 0.0D);
            }
            else if (!own) {
                level.addParticle(ParticleTypes.RAIN, x, c.bottom(), z, 0.0D, 0.0D, 0.0D);
            }
        }
        if (soundAt == null || random.nextInt(3) >= zone.soundCounter++) {
            return;
        }
        zone.soundCounter = 0;
        double sx = zone.x + soundAt.dx();
        double sz = zone.z + soundAt.dz();
        if (camera.distanceToSqr(sx, soundAt.bottom(), sz) > SOUND_RANGE * SOUND_RANGE) {
            return;
        }
        if (soundAt.bottom() > camera.y + 1.0D) {
            level.playLocalSound(sx, soundAt.bottom(), sz, SoundEvents.WEATHER_RAIN_ABOVE, SoundSource.WEATHER, 0.1F, 0.5F,
                    false);
        }
        else {
            level.playLocalSound(sx, soundAt.bottom(), sz, SoundEvents.WEATHER_RAIN, SoundSource.WEATHER,
                    volume(zone.shape), zone.shape == RainFxShape.HEAVY ? 0.85F : 1.0F, false);
        }
    }

    private static float volume(RainFxShape shape) {
        return switch (shape) {
            case HEAVY -> 0.35F;
            case CURTAIN, BURST -> 0.3F;
            default -> 0.2F;
        };
    }

    /** The drip path stands in when the weather hook did not run, or the own pass failed. */
    static boolean drips(ClientLevel level, Zone zone) {
        if (scope == RainFxScope.OWN) {
            return OwnRainPass.failing();
        }
        return ZoneRainRenderer.suppressed(level);
    }

    /** Falling-water drips from the rain's start, with the old emitters' budgets (4.4). */
    private static void dripFallback(Minecraft minecraft, ClientLevel level, Zone zone, RandomSource random) {
        ParticleStatus status = minecraft.options.particles().get();
        if (status == ParticleStatus.MINIMAL || zone.live == RainFxShape.NONE) {
            return;
        }
        int count = switch (zone.shape) {
            case LIGHT -> LightRainAbility.PARTICLES_PER_TICK;
            case SHIELD -> RainShieldAbility.PARTICLES_PER_TICK;
            case HEAVY -> 40;
            case CURTAIN -> 30;
            case BURST -> 20;
            case DROP -> 6;
            case NONE -> 0;
        };
        count = (int) Math.ceil(count * Math.min(zone.size * zone.size, 3.0D));
        if (status == ParticleStatus.DECREASED) {
            count /= 2;
        }
        Entity entity = zone.dropColumn ? null : level.getEntity(zone.id);
        for (int i = 0; i < count; i++) {
            double dx;
            double dz;
            if (zone.dropColumn) {
                double t = random.nextDouble();
                double top = zone.dropBottom + t * (zone.dropTop - zone.dropBottom);
                level.addParticle(ParticleTypes.FALLING_WATER, zone.x + zone.slantX * t, top, zone.z + zone.slantZ * t,
                        0.0D, 0.0D, 0.0D);
                continue;
            }
            if (zone.shape == RainFxShape.SHIELD) {
                double yaw = Math.toRadians(zone.yaw + (random.nextDouble() - 0.5D) * RainShieldAbility.ARC_DEGREES);
                double r = Math.sqrt(random.nextDouble()) * (RainShieldAbility.RAIN_RADIUS - 0.05D);
                dx = -Math.sin(yaw) * r;
                dz = Math.cos(yaw) * r;
            }
            else {
                double core = zone.shape == RainFxShape.HEAVY ? 1.6D : 1.35D;
                double share = switch (zone.shape) {
                    case LIGHT -> 0.5D;
                    case HEAVY -> 0.6D;
                    default -> 0.0D;
                };
                double r;
                if (zone.shape == RainFxShape.CURTAIN) {
                    r = 1.7D + random.nextDouble() * 1.28D;
                    if (random.nextDouble() >= 0.75D) {
                        r = random.nextDouble() * 1.7D;
                    }
                }
                else if (zone.shape == RainFxShape.BURST) {
                    r = Math.sqrt(random.nextDouble());
                }
                else {
                    r = random.nextDouble() < share ? core * Math.sqrt(random.nextDouble())
                            : Math.sqrt(core * core + random.nextDouble() * (8.9D - core * core));
                }
                double angle = random.nextDouble() * Math.PI * 2.0D;
                dx = Math.cos(angle) * r;
                dz = Math.sin(angle) * r;
            }
            double x = zone.x + dx * zone.size;
            double z = zone.z + dz * zone.size;
            double top = entity instanceof NovemberRainStandEntity stand ? RainColumnBounds.top(stand, x, z, zone.sink)
                    : zone.y + NovemberRainZones.UNDERSIDE * zone.body;
            level.addParticle(ParticleTypes.FALLING_WATER, x, top, z, 0.0D, 0.0D, 0.0D);
        }
    }

    private static float approach(float current, float target) {
        if (current < target) {
            return Math.min(target, current + EASE_STEP);
        }
        return Math.max(target, current - EASE_STEP);
    }
}
