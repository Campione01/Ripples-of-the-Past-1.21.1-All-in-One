package rotp.addons.neo_stand.client;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import rotp.core.api.client.time.ClientRegionalTimeDilationQuery;
import rotp.core.api.client.time.ClientRegionalTimeDilationSurface;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.client.ClientTimeStopHandler;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.Placement;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.addons.neo_stand.NeoStandAddon;
import rotp.addons.neo_stand.ability.BulletTimeService;
import rotp.addons.neo_stand.network.BulletTimeSyncPayload;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

public final class BulletTimeHud implements LayeredDraw.Layer {
    public static final String ID = "neojojostand:bullet_time";
    static final Component LABEL = Component.translatable("hud.neojojostand.bullet_time");
    static final String SAMPLE_TIME = "2.5s";
    // dilation() also answers for sounds, whose PlaySoundEvent can come off the client thread.
    private static final Map<UUID, ClientField> FIELDS =
            new ConcurrentHashMap<>();
    // Weakly: it is only reset when the next level is asked about, so a strong one would hold the old client world.
    private static volatile WeakReference<ClientLevel> trackedLevel = new WeakReference<>(null);

    public static void accept(BulletTimeSyncPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        resetForLevel(minecraft.level);
        if (!payload.active()) {
            FIELDS.remove(payload.owner());
            return;
        }
        if (minecraft.level == null
                || !minecraft.level.dimension().location().equals(
                        payload.dimension())) {
            return;
        }
        FIELDS.put(
                payload.owner(),
                new ClientField(
                        payload.dimension(),
                        Vec3.atCenterOf(payload.center()),
                        payload.radiusBlocks(),
                        payload.remainingTicks(),
                        payload.dilationFactor(),
                        minecraft.level.getGameTime()));
    }

    public static float dilationAt(Vec3 position) {
        Minecraft minecraft = Minecraft.getInstance();
        refresh(minecraft);
        ClientLevel level = minecraft.level;
        if (level == null) {
            return 1.0F;
        }
        float factor = 1.0F;
        for (ClientField field : FIELDS.values()) {
            if (isCentreTimeStopped(field)
                    || !field.dimension().equals(
                            level.dimension().location())
                    || horizontalDistanceSqr(
                                    field.center(), position)
                            > (double) field.radiusBlocks()
                                    * field.radiusBlocks()) {
                continue;
            }
            factor = Math.min(factor, field.dilationFactor());
        }
        return factor;
    }

    public static float dilation(
            ClientRegionalTimeDilationQuery query) {
        refresh(Minecraft.getInstance());
        if (ClientTimeStopHandler.isTimeStoppedStatic()
                || !isFinite(query.position())) {
            return 1.0F;
        }
        if (query.surface()
                        != ClientRegionalTimeDilationSurface.TIMER
                && query.localPlayer() != null
                && isOwnerActive(
                        query.localPlayer().getUUID())
                && query.position().distanceToSqr(
                        query.localPlayer().position())
                        <= 36.0D) {
            return 1.0F;
        }
        // The timer is how a player inside another's field is slowed: it
        // follows the being rule of BulletTimeService (an exempt player, or
        // one another source holds back more slowly, keeps his own time)
        if (query.surface() == ClientRegionalTimeDilationSurface.TIMER
                && query.localPlayer() != null
                && !FIELDS.isEmpty()
                && !isOwnerActive(query.localPlayer().getUUID())
                && !EntityTimeRates.governs(
                        EntityTimeRates.Channel.BEING,
                        query.localPlayer(),
                        BulletTimeService.TIME_RATE_OWNER)) {
            return 1.0F;
        }
        return dilationAt(query.position());
    }

    /**
     * The client's answer for BulletTimeService.dilationFor: the slowest
     * synced field around the entity, leaving out the field owners and
     * their Stands and whatever a field's owner cannot perceive.
     */
    public static double fieldDilationFor(Entity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        refresh(minecraft);
        ClientLevel level = minecraft.level;
        if (level == null
                || FIELDS.isEmpty()
                || entity.level() != level) {
            return 1.0D;
        }
        LivingEntity standUser = entity instanceof StandEntity stand
                ? stand.getUser()
                : null;
        if (FIELDS.containsKey(entity.getUUID())
                || standUser != null
                        && FIELDS.containsKey(standUser.getUUID())) {
            return 1.0D;
        }
        Vec3 position = entity.position();
        double factor = 1.0D;
        for (Map.Entry<UUID, ClientField> entry : FIELDS.entrySet()) {
            ClientField field = entry.getValue();
            if (isCentreTimeStopped(field)
                    || !field.dimension().equals(
                            level.dimension().location())
                    || horizontalDistanceSqr(field.center(), position)
                            > (double) field.radiusBlocks()
                                    * field.radiusBlocks()
                    || PerceptionBlockers.isBlocked(
                            level.getPlayerByUUID(entry.getKey()),
                            entity)) {
                continue;
            }
            factor = Math.min(factor, field.dilationFactor());
        }
        return factor;
    }

    public static boolean isOwnerActive(UUID owner) {
        Minecraft minecraft = Minecraft.getInstance();
        refresh(minecraft);
        if (minecraft.level == null) {
            return false;
        }
        return FIELDS.containsKey(owner);
    }

    @Override
    public void render(
            GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        resetForLevel(minecraft.level);
        if (minecraft.options.hideGui
                || minecraft.player == null
                || minecraft.level == null) {
            return;
        }
        long gameTime = minecraft.level.getGameTime();
        advanceFields(gameTime);
        ClientField field =
                FIELDS.get(minecraft.player.getUUID());
        if (field == null) {
            return;
        }
        long ticks = Math.max(0L, field.remainingTicks());
        String time = String.format(
                Locale.ROOT,
                "%d.%ds",
                ticks / 20L,
                ticks % 20L / 2L);
        int y = graphics.guiHeight() - 30;
        try (Placement p = HudLayout.place(graphics, ID,
                box(y, minecraft.font.width(LABEL), minecraft.font.width(time)))) {
            if (p.shown()) {
                draw(graphics, time, y);
            }
        }
    }

    /** The label and, 15 under it, the countdown. */
    public static HudBox box(int y, int labelWidth, int timeWidth) {
        return new HudBox(10, y, Math.max(labelWidth, timeWidth), 24);
    }

    static void draw(GuiGraphics graphics, String time, int y) {
        Minecraft minecraft = Minecraft.getInstance();
        graphics.drawString(
                minecraft.font,
                LABEL,
                10,
                y,
                0xFFFFFF,
                true);
        graphics.drawString(
                minecraft.font,
                time,
                10,
                // 1.16 put the countdown at screen height - 15, fifteen pixels under the label
                y + 15,
                0xFFFFFF,
                true);
    }

    static boolean shown() {
        Minecraft minecraft = Minecraft.getInstance();
        return !minecraft.options.hideGui
                && minecraft.player != null
                && minecraft.level != null
                && isOwnerActive(minecraft.player.getUUID());
    }

    static boolean starPlatinumUser() {
        Minecraft minecraft = Minecraft.getInstance();
        StandPower power = minecraft.player != null ? StandPower.get(minecraft.player) : null;
        StandInstance stand = power != null ? power.getStandInstance().orElse(null) : null;
        return stand != null && NeoStandAddon.STAR_PLATINUM.equals(stand.getStandId());
    }

    // Only the client thread moves the fields on and drops the spent ones. The other askers (AsyncParticles' workers,
    // once per particle, and the sound thread) read the fields as they stand, taking no field's lock.
    private static void refresh(Minecraft minecraft) {
        if (minecraft.isSameThread()) {
            ClientLevel level = minecraft.level;
            resetForLevel(level);
            if (level != null) {
                advanceFields(level.getGameTime());
            }
        }
    }

    private static void resetForLevel(ClientLevel level) {
        if (trackedLevel.get() != level) {
            FIELDS.clear();
            trackedLevel = new WeakReference<>(level);
        }
    }

    private static void advanceFields(long gameTime) {
        Iterator<ClientField> iterator =
                FIELDS.values().iterator();
        while (iterator.hasNext()) {
            ClientField field = iterator.next();
            field.advance(gameTime, isCentreTimeStopped(field));
            if (field.remainingTicks() <= 0L) {
                iterator.remove();
            }
        }
    }

    private static boolean isCentreTimeStopped(ClientField field) {
        return TimeStopState.getClientDisplayInstance(
                        new ChunkPos(BlockPos.containing(field.center())))
                .isPresent();
    }

    private static double horizontalDistanceSqr(
            Vec3 first, Vec3 second) {
        double x = first.x - second.x;
        double z = first.z - second.z;
        return x * x + z * z;
    }

    private static boolean isFinite(Vec3 position) {
        return Double.isFinite(position.x)
                && Double.isFinite(position.y)
                && Double.isFinite(position.z);
    }

    private static final class ClientField {
        private final ResourceLocation dimension;
        private final Vec3 center;
        private final int radiusBlocks;
        private final float dilationFactor;
        private long remainingTicks;
        private long lastGameTime;

        private ClientField(
                ResourceLocation dimension,
                Vec3 center,
                int radiusBlocks,
                long remainingTicks,
                float dilationFactor,
                long lastGameTime) {
            this.dimension = dimension;
            this.center = center;
            this.radiusBlocks = radiusBlocks;
            this.remainingTicks = remainingTicks;
            this.dilationFactor = dilationFactor;
            this.lastGameTime = lastGameTime;
        }

        private ResourceLocation dimension() {
            return dimension;
        }

        private Vec3 center() {
            return center;
        }

        private int radiusBlocks() {
            return radiusBlocks;
        }

        private synchronized long remainingTicks() {
            return remainingTicks;
        }

        private float dilationFactor() {
            return dilationFactor;
        }

        private synchronized void advance(
                long gameTime, boolean timeStopped) {
            long elapsed = Math.max(
                    0L, gameTime - lastGameTime);
            lastGameTime = gameTime;
            if (!timeStopped) {
                remainingTicks -= elapsed;
            }
        }
    }
}
