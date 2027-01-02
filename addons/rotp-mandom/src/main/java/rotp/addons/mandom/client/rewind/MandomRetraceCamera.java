package rotp.addons.mandom.client.rewind;

import rotp.addons.mandom.network.RewindTracePayload;
import rotp.addons.mandom.presentation.RetraceCancelRule;
import rotp.addons.mandom.presentation.RewindPath;
import rotp.addons.mandom.presentation.RewindTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * The user's view retracing his own path for 1.2 s after the instant snap: view only, from the client's own record
 * of his eye positions and view angles over the last seconds. Any attack, use or movement input ends it at once
 * ({@link RetraceCancelRule}); so do hurt, a screen, death, another level and leaving the server. Jumps in the
 * record are cut, and a view that would sit in a block holds its last clear place.
 *
 * <p>{@code client.MandomRetraceCameraMixin} asks {@link #pose} once per frame from the end of Camera.setup.
 */
public final class MandomRetraceCamera {
    private static final int CAPACITY = 256;
    /** How far from the reported origin a recorded sample may be and still count as where the rewind began. */
    private static final int ORIGIN_SEARCH = 10;
    private static final double CORNER = 0.1D;

    private static final double[] XS = new double[CAPACITY];
    private static final double[] YS = new double[CAPACITY];
    private static final double[] ZS = new double[CAPACITY];
    private static final float[] YAWS = new float[CAPACITY];
    private static final float[] PITCHES = new float[CAPACITY];
    private static int newest = -1;
    private static int count;
    private static long recorded;
    private static LocalPlayer recordedPlayer;
    private static ClientLevel recordedLevel;

    private static boolean active;
    private static long originSerial;
    private static float span;
    private static double startTime;
    private static float startYaw;
    private static float startPitch;
    private static int lastHurtTime;
    private static boolean clear;
    private static double clearX;
    private static double clearY;
    private static double clearZ;

    private static double poseX;
    private static double poseY;
    private static double poseZ;
    private static float poseYaw;
    private static float posePitch;

    private static final double[] SAMPLE = new double[5];
    private static final BlockPos.MutableBlockPos PROBE = new BlockPos.MutableBlockPos();

    private MandomRetraceCamera() {}

    /** Once per client tick: where the local player's eye is and where it looks. */
    static void record(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            return;
        }
        if (player != recordedPlayer || level != recordedLevel) {
            count = 0;
            newest = -1;
            recordedPlayer = player;
            recordedLevel = level;
        }
        newest = (newest + 1) % CAPACITY;
        XS[newest] = player.getX();
        YS[newest] = player.getEyeY();
        ZS[newest] = player.getZ();
        YAWS[newest] = player.getYRot();
        PITCHES[newest] = player.getXRot();
        count = Math.min(count + 1, CAPACITY);
        recorded++;
    }

    /** Starts the retrace for the local user's own rewind; false when there is nothing to retrace or he moves. */
    static boolean start(Minecraft minecraft, LocalPlayer player, RewindTracePayload payload, double now) {
        active = false;
        if (player != recordedPlayer || minecraft.level != recordedLevel || count < 2
                || minecraft.screen != null || !player.isAlive() || minecraft.getCameraEntity() != player
                || RetraceCancelRule.ends(heldInput(minecraft, player.input))) {
            return false;
        }
        int origin = originAge(payload, player.getEyeHeight());
        int available = count - 1 - origin;
        int length = Math.min(payload.spanTicks(), available);
        if (length < RewindTimeline.MIN_RETRACE_SPAN) {
            return false;
        }
        originSerial = recorded - 1 - origin;
        span = length;
        startTime = now;
        startYaw = player.getYRot();
        startPitch = player.getXRot();
        lastHurtTime = player.hurtTime;
        clear = false;
        active = true;
        return true;
    }

    /** The newest sample nearest the reported origin: the record may already hold a tick after the snap. */
    private static int originAge(RewindTracePayload payload, float eyeHeight) {
        double originX = payload.landingX() + payload.path()[0];
        double originY = payload.landingY() + payload.path()[1] + eyeHeight;
        double originZ = payload.landingZ() + payload.path()[2];
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int age = 0; age < Math.min(ORIGIN_SEARCH, count); age++) {
            int index = RewindPath.ringIndex(newest, age, CAPACITY);
            double dx = XS[index] - originX;
            double dy = YS[index] - originY;
            double dz = ZS[index] - originZ;
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance < bestDistance - 1.0E-6D) {
                bestDistance = distance;
                best = age;
            }
        }
        return best;
    }

    private static int heldInput(Minecraft minecraft, Input input) {
        if (minecraft.options.keyAttack.isDown() || minecraft.options.keyUse.isDown()) {
            return RetraceCancelRule.PRESS;
        }
        return RetraceCancelRule.movement(
                input.up, input.down, input.left, input.right, input.jumping, input.shiftKeyDown);
    }

    /** Once per client tick, after the player has read his input. */
    static void tick(Minecraft minecraft, double now) {
        if (!active) {
            return;
        }
        LocalPlayer player = minecraft.player;
        int signals = 0;
        if (player == null || player != recordedPlayer || minecraft.level != recordedLevel
                || minecraft.getCameraEntity() != player) {
            signals |= RetraceCancelRule.LEFT;
        }
        else {
            if (minecraft.screen != null) {
                signals |= RetraceCancelRule.SCREEN;
            }
            if (!player.isAlive()) {
                signals |= RetraceCancelRule.DEAD;
            }
            signals |= heldInput(minecraft, player.input);
            signals |= RetraceCancelRule.hurt(lastHurtTime, player.hurtTime);
            lastHurtTime = player.hurtTime;
        }
        if (RetraceCancelRule.ends(signals) || now - startTime >= RewindTimeline.RETRACE_TICKS) {
            end(now);
        }
    }

    /** A key, mouse button or wheel signal from the input events. */
    static void input(int signal, double now) {
        if (active && RetraceCancelRule.ends(signal)) {
            end(now);
        }
    }

    static boolean active() {
        return active;
    }

    private static void end(double now) {
        if (active) {
            active = false;
            MandomRewindClient.landed(now);
        }
    }

    static void reset() {
        active = false;
        count = 0;
        newest = -1;
        recordedPlayer = null;
        recordedLevel = null;
    }

    /**
     * The view for this frame, if it retraces: then {@link #x()} and the rest hold it. Called from Camera.setup for
     * the entity the camera follows, with that entity's own partial tick; the retrace itself runs on with the frames.
     */
    public static boolean pose(Entity entity, float partialTick) {
        if (!active) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (entity != player || player != recordedPlayer) {
            return false;
        }
        double now = MandomRewindClient.time(minecraft.getTimer().getGameTimeDeltaPartialTick(true));
        float elapsed = (float) (now - startTime);
        if (elapsed >= RewindTimeline.RETRACE_TICKS
                || RetraceCancelRule.ends(
                        RetraceCancelRule.turn(startYaw, startPitch, player.getYRot(), player.getXRot()))) {
            end(now);
            return false;
        }
        float age = (float) (recorded - 1 - originSerial) + RewindTimeline.retraceAge(elapsed, span);
        RewindPath.sampleRing(XS, YS, ZS, YAWS, PITCHES, newest, count, CAPACITY, age, SAMPLE);
        float live = RewindTimeline.landingBlend(elapsed);
        double eyeX = Mth.lerp(partialTick, player.xo, player.getX());
        double eyeY = Mth.lerp(partialTick, player.yo, player.getY()) + player.getEyeHeight();
        double eyeZ = Mth.lerp(partialTick, player.zo, player.getZ());
        float position = RewindPath.segmentBlend(SAMPLE[0], SAMPLE[1], SAMPLE[2], eyeX, eyeY, eyeZ, live);
        poseX = SAMPLE[0] + (eyeX - SAMPLE[0]) * position;
        poseY = SAMPLE[1] + (eyeY - SAMPLE[1]) * position;
        poseZ = SAMPLE[2] + (eyeZ - SAMPLE[2]) * position;
        poseYaw = RewindPath.lerpDegrees((float) SAMPLE[3], player.getViewYRot(partialTick), live);
        posePitch = (float) SAMPLE[4] + (player.getViewXRot(partialTick) - (float) SAMPLE[4]) * live;
        if (inBlock(player.level(), poseX, poseY, poseZ)) {
            if (clear && !inBlock(player.level(), clearX, clearY, clearZ)) {
                poseX = clearX;
                poseY = clearY;
                poseZ = clearZ;
            }
            else {
                clear = false;
                poseX = eyeX;
                poseY = eyeY;
                poseZ = eyeZ;
            }
        }
        else {
            clear = true;
            clearX = poseX;
            clearY = poseY;
            clearZ = poseZ;
        }
        return true;
    }

    private static boolean inBlock(Level level, double x, double y, double z) {
        for (int corner = 0; corner < 8; corner++) {
            PROBE.set(
                    Mth.floor(x + ((corner & 1) == 0 ? -CORNER : CORNER)),
                    Mth.floor(y + ((corner & 2) == 0 ? -CORNER : CORNER)),
                    Mth.floor(z + ((corner & 4) == 0 ? -CORNER : CORNER)));
            if (level.getBlockState(PROBE).isViewBlocking(level, PROBE)) {
                return true;
            }
        }
        return false;
    }

    public static double x() {
        return poseX;
    }

    public static double y() {
        return poseY;
    }

    public static double z() {
        return poseZ;
    }

    public static float yaw() {
        return poseYaw;
    }

    public static float pitch() {
        return posePitch;
    }
}
