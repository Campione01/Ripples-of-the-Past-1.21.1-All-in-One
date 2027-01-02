package rotp.addons.killerqueen.client.btd;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.core.client.util.functions.ClientUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * What Bites the Dust shows on this client right now (DESIGN-btd.md section 4): the rewind sequence of the one who
 * remembers, the cue on a target, the host's HUD, and Killer Queen shrinking into a host. The server's payloads start
 * these through the client sink; the preview command starts them by hand. Time is counted in client ticks of its own,
 * since a rewind moves the level's clock.
 */
@OnlyIn(Dist.CLIENT)
public final class BtdLook {
    public enum SequenceKind {
        /** Role A of 4.5: the user's own activation (the lodge, method 2's press). */
        ACTIVATION,
        /** Role B: a player host after a detonation. */
        DETONATION_HOST,
        /** Role D: the target the blast killed, up to the cut. */
        DEATH_PICTURE
    }

    public enum FlightKind {
        /** 4.2: Killer Queen shrinks into the host, 30 ticks. */
        LODGE,
        /** 4.2's quick form for method 2, 8 ticks. */
        PRESS_ENTER
    }

    record Sequence(SequenceKind kind, long start, int ticksToRewind, long fromDayTime, long toDayTime,
            BtdClientConfig.Cinematic cinematic) {}

    record Flight(FlightKind kind, int standId, int hostId, long start, int ticks) {}

    private static final int IDENTITY_TICKS = 100;
    // this client's T is an estimate from the sequence payload, so a ledger phantom may arrive a little before it
    private static final float PHANTOM_BEFORE_T_TICKS = 5.0F;

    private static long ticks;
    @Nullable
    private static Sequence sequence;
    private static boolean sequenceSoundDone;
    private static long targetCueStart = Long.MIN_VALUE;
    private static int targetCueTicks;
    private static boolean hostLodged;
    private static float hostGaze;
    private static float hostStay;
    @Nullable
    private static String identityName;
    private static long identityStart = Long.MIN_VALUE;
    private static final Int2ObjectMap<Flight> FLIGHTS = new Int2ObjectOpenHashMap<>();

    private BtdLook() {}

    public static void startSequence(SequenceKind kind, int ticksToRewind, long fromDayTime, long toDayTime) {
        sequence = new Sequence(kind, ticks, Math.max(ticksToRewind, 0), fromDayTime, toDayTime,
                BtdClientConfig.cinematic());
        // a detonation's reversal and voices are played in the world by the server; only an activation's is ours
        sequenceSoundDone = kind != SequenceKind.ACTIVATION;
    }

    /**
     * A phantom moment has entered the level (the fate ledger's gold moments, DESIGN 13): no sequence may cover it, so
     * the running one ends now, before the first frame that draws the phantom. The ledger counts from the landing, so
     * a phantom that appears well before this client's T is one of the loop the rewind undoes, and is left alone.
     */
    static void phantomAppeared() {
        if (sequence != null && sequenceTime(sequence, 0.0F) >= -PHANTOM_BEFORE_T_TICKS) {
            sequence = null;
        }
    }

    public static void startTargetCue(int cueTicks) {
        targetCueStart = ticks;
        targetCueTicks = Math.max(cueTicks, 1);
    }

    public static void hostHud(boolean lodged, float gaze, float stay, @Nullable String identity) {
        hostLodged = lodged;
        hostGaze = Mth.clamp(gaze, 0.0F, 1.0F);
        hostStay = Mth.clamp(stay, 0.0F, 1.0F);
        if (identity != null && !identity.isEmpty()) {
            identityName = identity;
            identityStart = ticks;
        }
        if (!lodged) {
            hostGaze = 0.0F;
            hostStay = 0.0F;
        }
    }

    public static void startFlight(FlightKind kind, int standId, int hostId, int flightTicks) {
        FLIGHTS.put(standId, new Flight(kind, standId, hostId, ticks, Math.max(flightTicks, 1)));
    }

    /** An interrupted lodge (3.2): Killer Queen is drawn at full size again at once. */
    public static void endFlight(int standId) {
        FLIGHTS.remove(standId);
    }

    static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            reset();
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        ticks++;
        if (sequence != null && !sequenceSoundDone
                && sequenceTime(sequence, 0.0F) >= BtdSequenceLayer.reversalSoundAt(sequence)) {
            sequenceSoundDone = true;
            minecraft.getSoundManager().play(
                    SimpleSoundInstance.forUI(KillerQueenAddon.BITES_THE_DUST.get(), 1.0F, 1.0F));
        }
        if (sequence != null && sequenceTime(sequence, 0.0F) > BtdSequenceLayer.endOf(sequence)) {
            sequence = null;
        }
        // a finished lodge stays drawn at nothing until the server's unsummon arrives, so it never pops back first
        FLIGHTS.values().removeIf(flight -> ticks - flight.start() > flight.ticks() + 40L);
        for (Flight flight : FLIGHTS.values()) {
            long age = ticks - flight.start();
            if (age == diveTick(flight)) {
                ripple(minecraft.level, flight);
            }
        }
        BtdWorldFx.tick(minecraft.level);
        BtdCracks.tick(ticks);
    }

    static long ticks() {
        return ticks;
    }

    static void reset() {
        BtdWorldFx.reset();
        BtdCracks.reset();
        sequence = null;
        targetCueStart = Long.MIN_VALUE;
        hostLodged = false;
        hostGaze = 0.0F;
        hostStay = 0.0F;
        identityName = null;
        identityStart = Long.MIN_VALUE;
        FLIGHTS.clear();
    }

    static float now(float partialTick) {
        return ticks + partialTick;
    }

    @Nullable
    static Sequence sequence() {
        return sequence;
    }

    /** Ticks relative to the rewind: negative before it, 0 at it. */
    static float sequenceTime(Sequence running, float partialTick) {
        return now(partialTick) - running.start() - running.ticksToRewind();
    }

    /** The cue's progress 0..1, or a negative value when none runs. */
    static float targetCueProgress(float partialTick) {
        if (targetCueStart == Long.MIN_VALUE) {
            return -1.0F;
        }
        float progress = (now(partialTick) - targetCueStart) / targetCueTicks;
        return progress <= 1.0F ? progress : -1.0F;
    }

    static boolean hostLodged() {
        return hostLodged;
    }

    static float hostProgress() {
        return Math.max(hostGaze, hostStay);
    }

    @Nullable
    static String identityName() {
        return identityName;
    }

    /** The identity title's age 0..1, or a negative value once it has gone. */
    static float identityAge(float partialTick) {
        if (identityStart == Long.MIN_VALUE) {
            return -1.0F;
        }
        float age = (now(partialTick) - identityStart) / IDENTITY_TICKS;
        return age <= 1.0F ? age : -1.0F;
    }

    /** The scale Killer Queen is drawn at while it enters a host (1 when no flight runs). */
    public static float standScale(int standId, float partialTick) {
        Flight flight = FLIGHTS.get(standId);
        if (flight == null) {
            return 1.0F;
        }
        float t = (now(partialTick) - flight.start()) / flight.ticks();
        float shrinkEnd = 2.0F / 3.0F;
        if (t <= shrinkEnd) {
            float s = t / shrinkEnd;
            return 1.0F - 0.82F * s * s;
        }
        return Mth.lerp(Mth.clamp((t - shrinkEnd) / (1.0F - shrinkEnd), 0.0F, 1.0F), 0.18F, 0.0F);
    }

    /** The alpha Killer Queen is drawn at while it enters a host (1 when no flight runs). */
    public static float standAlpha(int standId, float partialTick) {
        Flight flight = FLIGHTS.get(standId);
        if (flight == null) {
            return 1.0F;
        }
        float t = (now(partialTick) - flight.start()) / flight.ticks();
        float shrinkEnd = 2.0F / 3.0F;
        if (t <= shrinkEnd) {
            return Mth.lerp(t / shrinkEnd, 1.0F, 0.35F);
        }
        return Mth.lerp(Mth.clamp((t - shrinkEnd) / (1.0F - shrinkEnd), 0.0F, 1.0F), 0.35F, 0.0F);
    }

    /**
     * How far Killer Queen is drawn from where it stands while it enters a host (4.2): its middle moves to the host's
     * chest over the shrink, and stays there for the dive. Null when no flight runs or the host is not in view.
     */
    @Nullable
    public static Vec3 standOffset(Entity stand, float partialTick) {
        Flight flight = FLIGHTS.get(stand.getId());
        if (flight == null) {
            return null;
        }
        Entity host = stand.level().getEntity(flight.hostId());
        if (host == null || host == stand) {
            return null;
        }
        float t = Mth.clamp((now(partialTick) - flight.start()) / flight.ticks() * 1.5F, 0.0F, 1.0F);
        float eased = t * t * (3.0F - 2.0F * t);
        Vec3 middle = stand.getPosition(partialTick).add(0.0D, stand.getBbHeight() * 0.5D, 0.0D);
        Vec3 chest = host.getPosition(ClientUtil.partialTick(host)).add(0.0D, host.getBbHeight() * 0.6D, 0.0D);
        return chest.subtract(middle).scale(eased);
    }

    private static long diveTick(Flight flight) {
        return Math.round(flight.ticks() * 2.0D / 3.0D);
    }

    // 4.2: the dive leaves a violet ring and a few motes at the host's chest.
    private static void ripple(ClientLevel level, Flight flight) {
        Entity host = level.getEntity(flight.hostId());
        Entity at = host != null ? host : level.getEntity(flight.standId());
        if (at != null) {
            BtdWorldFx.ring(level, at);
        }
    }
}
