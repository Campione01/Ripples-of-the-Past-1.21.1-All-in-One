package rotp.addons.kingcrimson.client.epitaph;

import javax.annotation.Nullable;

import org.joml.Quaterniond;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.KingCrimsonClientConfig;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView;
import rotp.addons.kingcrimson.mixin.epitaph.GuiOverlayAccessor;
import rotp.addons.kingcrimson.mixin.epitaph.ParticleMotionAccessor;
import rotp.addons.kingcrimson.network.EpitaphClipPayload;
import rotp.addons.kingcrimson.network.EpitaphPhantomFramePayload;

/**
 * The clip of Epitaph's manga form on the caster's client. BEGIN opens a clip session (EpitaphClientSession), the
 * opening brings its phantoms to the clip's first tick at once, and its frames play one a tick, at the pace of the game,
 * which the server slows meanwhile; the last frame is shown for its whole tick (EpitaphClipView.played). The clip is seen
 * from the caster's own eye as it will be then (EpitaphClipOverlay), under a crimson filter (EpitaphClipFilter); after it
 * the countdown (EpitaphClipCountdown) and the hint run until its moment has passed. END stops all of it at once, the
 * hint it left on the action bar too.
 */
@OnlyIn(Dist.CLIENT)
public final class EpitaphClipClient {
    /** The eye of the future at one moment. */
    public record Eye(Vec3 position, float yaw, float pitch) {
        Quaterniond orientation() {
            return EpitaphClipView.orientation(yaw, pitch);
        }
    }

    private static final class Clip {
        private final int session;
        private final int length;
        private final int dueIn;
        private int age;
        private boolean played;
        private Eye lastEye;
        /** The phantoms the blocks hide from the eye of the future, as of the last clip tick. */
        private final IntSet hidden = new IntOpenHashSet();
        /** The hint this clip last put on the action bar: only it is taken off again. */
        @Nullable
        private Component hint;

        private Clip(EpitaphClipPayload begin, Eye now) {
            this.session = begin.session();
            this.length = Math.max(1, begin.lengthTicks());
            this.dueIn = Math.max(0, begin.dueInTicks());
            this.lastEye = now;
        }
    }

    @Nullable
    private static Clip clip;

    private EpitaphClipClient() {}

    /** From the network handler, on the client thread. */
    public static void accept(EpitaphClipPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (payload.kind() == EpitaphClipPayload.Kind.BEGIN) {
            stop();
            if (minecraft.level == null || minecraft.player == null) {
                return;
            }
            EpitaphClientSession.beginClip(payload);
            clip = new Clip(payload, realEye(minecraft));
            return;
        }
        Clip running = clip;
        if (running != null && running.session == payload.session()) {
            stop();
        }
    }

    /** A frame of a clip is taken here; any other goes on to the prediction it belongs to. */
    public static boolean acceptFrame(EpitaphPhantomFramePayload frame) {
        Clip running = clip;
        if (running == null || running.session != frame.session()) {
            return false;
        }
        EpitaphClientSession session = EpitaphClientSession.clip(frame.session());
        if (session != null) {
            if (frame.tick() == EpitaphPhantomFramePayload.OPENING) {
                session.frames().applyOpening(frame);
            } else {
                session.frames().enqueue(frame);
            }
        }
        return true;
    }

    /** Once a client tick, after the session has applied its frame. */
    public static void tick() {
        Clip running = clip;
        if (running == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            stop();
            return;
        }
        Eye eye = futureEye(1.0F);
        if (eye != null) {
            running.lastEye = eye;
        }
        running.age++;
        if (!running.played && EpitaphClipView.played(running.age, running.length)) {
            running.played = true;
            endSession(running);
            EpitaphClipOverlay.close();
        }
        if (running.age >= running.dueIn + running.length) {
            stop();
            return;
        }
        if (!running.played) {
            findHidden(running);
        }
        if ((running.age - 1) % EpitaphClipView.HINT_PERIOD_TICKS == 0) {
            running.hint = Component.translatable("rotp_kingcrimson.message.epitaph_clip_hint");
            minecraft.gui.setOverlayMessage(running.hint, false);
        }
    }

    // Once a clip tick, not once a frame: the rays from the eye of the future to every phantom.
    private static void findHidden(Clip running) {
        running.hidden.clear();
        EpitaphClientSession session = EpitaphClientSession.clip(running.session);
        if (session == null) {
            return;
        }
        Vec3 from = running.lastEye.position();
        Entity self = self();
        for (Entity puppet : session.world().puppets()) {
            if (puppet != self && !EpitaphClipView.seen(session.world().level(), from, puppet.getBoundingBox())) {
                running.hidden.add(puppet.getId());
            }
        }
    }

    /** Whether the blocks hide this phantom from the eye of the future (as of the last clip tick). */
    static boolean hidden(Entity puppet) {
        Clip running = clip;
        return running != null && running.hidden.contains(puppet.getId());
    }

    /** The player left: nothing of a clip stays. */
    public static void clear() {
        stop();
    }

    private static void stop() {
        Clip running = clip;
        clip = null;
        if (running != null) {
            endSession(running);
            withdrawHint(running);
        }
        EpitaphClipOverlay.close();
    }

    // The clip's own hint leaves the action bar; a message anybody else put there since stays.
    private static void withdrawHint(Clip running) {
        if (running.hint == null) {
            return;
        }
        GuiOverlayAccessor gui = (GuiOverlayAccessor) Minecraft.getInstance().gui;
        if (gui.kingCrimson$overlayMessage() == running.hint) {
            gui.kingCrimson$setOverlayMessageTime(0);
        }
    }

    private static void endSession(Clip running) {
        if (EpitaphClientSession.clip(running.session) != null) {
            EpitaphClientSession.end();
        }
    }

    /** Whether a clip plays now: its phantoms are shown. */
    public static boolean playing() {
        Clip running = clip;
        return running != null && !running.played && EpitaphClientSession.clip(running.session) != null;
    }

    // The time of the clip being shown, from its first frame (EpitaphClipView.playbackTime).
    private static float shownAt(Clip running, float partialTick) {
        return EpitaphClipView.playbackTime(running.age, partialTick);
    }

    /** The overlay's opacity now: the client's setting with the clip's fade. */
    public static float overlayAlpha(float partialTick) {
        Clip running = clip;
        return playing() ? EpitaphClipView.overlayAlpha(KingCrimsonClientConfig.epitaphClipOpacity(), shownAt(running, partialTick),
                running.length) : 0.0F;
    }

    /** The crimson filter's strength now. */
    public static float filterAlpha(float partialTick) {
        Clip running = clip;
        return playing() ? EpitaphClipView.filterAlpha(shownAt(running, partialTick), running.length) : 0.0F;
    }

    /** The seconds to the clip's moment, null when no clip is pending or it would read 0.0. */
    @Nullable
    public static String countdown(float partialTick) {
        Clip running = clip;
        return running == null ? null : EpitaphClipView.countdown(running.dueIn, running.age + partialTick);
    }

    /** Where the caster's eye will be at this point of the clip: his own phantom's, else the last one known. */
    @Nullable
    static Eye eye(float partialTick) {
        Clip running = clip;
        if (running == null) {
            return null;
        }
        Eye eye = futureEye(partialTick);
        return eye != null ? eye : running.lastEye;
    }

    @Nullable
    private static Eye futureEye(float partialTick) {
        Entity self = self();
        if (self == null || self.isRemoved()) {
            return null;
        }
        return new Eye(self.getEyePosition(partialTick), self.getViewYRot(partialTick), self.getViewXRot(partialTick));
    }

    /** The caster's own phantom: it carries his id. */
    @Nullable
    static Entity self() {
        Clip running = clip;
        Minecraft minecraft = Minecraft.getInstance();
        EpitaphClientSession session = running == null ? null : EpitaphClientSession.clip(running.session);
        return session == null || minecraft.player == null ? null : session.world().get(minecraft.player.getId());
    }

    private static Eye realEye(Minecraft minecraft) {
        Camera camera = minecraft.gameRenderer.getMainCamera();
        return camera.isInitialized() ? new Eye(camera.getPosition(), camera.getYRot(), camera.getXRot())
                : new Eye(minecraft.player.getEyePosition(), minecraft.player.getYRot(), minecraft.player.getXRot());
    }

    /** Where a point the eye of the future sees stands for the eye of now: a sound or a particle of the clip. */
    public static Vec3 remap(Vec3 point) {
        Eye future = eye(1.0F);
        if (future == null) {
            return point;
        }
        Eye now = realEye(Minecraft.getInstance());
        return EpitaphClipView.remap(point, future.position(), future.orientation(), now.position(), now.orientation());
    }

    /**
     * A particle of the clip, turned the way the eye of now sees the view of the future; moved there too unless it was made
     * there already (LevelRendererPhantomMixin, before the game's distance limit).
     */
    public static void remap(Particle particle, boolean placed) {
        Eye future = eye(1.0F);
        if (future == null) {
            return;
        }
        Eye now = realEye(Minecraft.getInstance());
        Quaterniond from = future.orientation();
        Quaterniond to = now.orientation();
        ParticleMotionAccessor motion = (ParticleMotionAccessor) (Object) particle;
        Vec3 speed = EpitaphClipView.turn(new Vec3(motion.kingCrimson$xd(), motion.kingCrimson$yd(), motion.kingCrimson$zd()), from, to);
        particle.setParticleSpeed(speed.x, speed.y, speed.z);
        if (!placed) {
            Vec3 at = EpitaphClipView.remap(particle.getPos(), future.position(), from, now.position(), to);
            particle.setPos(at.x, at.y, at.z);
            motion.kingCrimson$setXo(at.x);
            motion.kingCrimson$setYo(at.y);
            motion.kingCrimson$setZo(at.z);
        }
    }
}
