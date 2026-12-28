package rotp.addons.twoh.client.selfoverwrite;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteMoment;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteRun;

/**
 * The acts of overwriting oneself that this client sees, one per user. {@link #begin} and {@link #breakOff} are all that
 * is needed to show one: the user's pose, their arm in first person, the Stand's blow and the light read the run from
 * here, each at the frame's own moment. Client thread only; entity ids belong to one client level.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class SelfOverwriteShows {
    /** One user's act on this client, with what the frame being drawn has found out about it. */
    static final class Show {
        private static final float EASE_TICKS = 3.0F;

        private final int userId;
        private SelfOverwriteRun run;
        private SelfOverwriteMoment moment;
        /** The game time the pose is eased in from: an act may be heard of in its middle, or the user's own action end during it. */
        private long easedFrom;
        private float eased;
        private boolean busy;
        /** Where the chest is in this frame, from the drawn body; null until that has been drawn. */
        @Nullable SelfOverwriteLight.Place chest;
        /** The user's clip was laid over their body in this frame; the hand before their own eyes was drawn in it. */
        boolean posed;
        boolean handDrawn;
        /** Something else hides the user's hand on that side, as of when Minecraft last came to draw it. */
        boolean handHidden;
        /** Where the write happened, from the user's feet: what it threw out stays there. */
        @Nullable private SelfOverwriteLight.Place written;

        private Show(int userId, SelfOverwriteRun run, long gameTime) {
            this.userId = userId;
            this.run = run;
            this.easedFrom = gameTime - 1L;
            this.moment = run.at(gameTime, 0.0F);
        }

        SelfOverwriteRun run() {
            return run;
        }

        SelfOverwriteMoment moment() {
            return moment;
        }

        int userId() {
            return userId;
        }

        long seed() {
            return run.startGameTime() * 31L + userId;
        }

        /** As of the frame before, the user does something of their own that has a pose: the act then shows none. */
        boolean busy() {
            return busy;
        }

        /** The share of the user's clip. */
        float pose() {
            return Math.min(moment.pose(), eased);
        }

        /** How far the arm the user sees themself has come up, eased in the same way. */
        float hand() {
            return Math.min(moment.fade(), eased);
        }

        /** What the write leaves behind goes along with its user, turned as it was at the write. */
        SelfOverwriteLight.Place written(Vec3 userFeet, SelfOverwriteLight.Place now) {
            if (written == null) {
                written = now.movedTo(now.palm().subtract(userFeet));
            }
            return written.movedTo(userFeet.add(written.palm()));
        }

        private void frame(@Nullable Entity user, long gameTime, float partialTick) {
            if (pose() > 0.0F && user instanceof LivingEntity living) {
                busy = !SelfOverwritePoses.carried(living);
            }
            if (busy) {
                easedFrom = gameTime;
            }
            moment = run.at(gameTime, partialTick);
            eased = SelfOverwriteMoment.smooth((gameTime - easedFrom + partialTick) / EASE_TICKS);
            chest = null;
            posed = false;
            handDrawn = false;
        }
    }

    private static final Int2ObjectMap<Show> SHOWS = new Int2ObjectLinkedOpenHashMap<>();
    private static WeakReference<ClientLevel> level = new WeakReference<>(null);

    private SelfOverwriteShows() {}

    /**
     * Shows this act of the user with that entity id, in place of one still shown for them. The run may have begun
     * earlier (a viewer who comes along later): it is shown from where it is.
     *
     * @return false when nothing changed: no world, the same run again, or a run that is over
     */
    public static boolean begin(int userEntityId, SelfOverwriteRun run) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc)) {
            return false;
        }
        long now = mc.level.getGameTime();
        Show current = SHOWS.get(userEntityId);
        if (current != null && current.run.equals(run) || run.at(now, 0.0F).over()) {
            return false;
        }
        SHOWS.put(userEntityId, new Show(userEntityId, run, now));
        return true;
    }

    /**
     * The user's act ends without a write at that game time of the server, even if it was refused in the tick of the
     * write: hand, Stand and light let go. Not for an act that did write: that one ends by itself.
     *
     * @return false when nothing changed: no act is shown, or it was broken off already
     */
    public static boolean breakOff(int userEntityId, long gameTime) {
        Show show = ready(Minecraft.getInstance()) ? SHOWS.get(userEntityId) : null;
        if (show == null || show.run.brokenOff()) {
            return false;
        }
        show.run = show.run.breakOff(gameTime);
        return true;
    }

    /** The act of this entity that is being shown, or null. */
    @Nullable
    static Show of(@Nullable Entity user) {
        return user == null || SHOWS.isEmpty() || user.level() != level.get() ? null : SHOWS.get(user.getId());
    }

    /**
     * How strongly the light on this entity's own hand flares at its write in this frame, 0 to 1; 0 without an act or a
     * write. What the write brings takes over from it. Client thread.
     */
    public static float flare(@Nullable Entity user) {
        Show show = of(user);
        return show == null || show.moment().sinceWrite() < 0.0F ? 0.0F : show.moment().flare();
    }

    /**
     * Someone who overwrites themself, in one frame. Nothing else tells a client of such a charge.
     *
     * @param userId   their entity's id
     * @param level    0 to 1: how far the charge is, 1 at the write; once it has ended, how far it was
     * @param sinceEnd ticks since the write, or since the act was broken off; negative while it charges
     */
    public record Acting(int userId, float level, float sinceEnd) {}

    /** Every act shown now; one stays for some ticks after its end. Client thread. */
    public static List<Acting> acting(float partialTick) {
        List<Acting> out = new ArrayList<>();
        for (Show show : all()) {
            long now = Minecraft.getInstance().level.getGameTime();
            out.add(new Acting(show.userId, show.run.charged(now, partialTick), show.run.sinceChargeEnd(now, partialTick)));
        }
        return out;
    }

    static Collection<Show> all() {
        return ready(Minecraft.getInstance()) && any() ? new ArrayList<>(SHOWS.values()) : List.of();
    }

    static boolean any() {
        return !SHOWS.isEmpty();
    }

    /** There is a world to show the acts in, the one they began in; while it is being left, frames go on without all of it. */
    private static boolean ready(Minecraft mc) {
        if (mc.gameMode == null || mc.level == null || mc.player == null) {
            SHOWS.clear();
            return false;
        }
        if (mc.level != level.get()) {
            SHOWS.clear();
            level = new WeakReference<>(mc.level);
        }
        return true;
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc) || SHOWS.isEmpty()) {
            return;
        }
        long now = mc.level.getGameTime();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Show show : SHOWS.values()) {
            show.frame(mc.level.getEntity(show.userId), now, partialTick);
        }
        SHOWS.values().removeIf(show -> show.moment.over());
    }

    @SubscribeEvent
    public static void clone(ClientPlayerNetworkEvent.Clone event) {
        if (event.getOldPlayer().level() != event.getNewPlayer().level()) {
            SHOWS.clear();
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            SHOWS.clear();
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SHOWS.clear();
        level = new WeakReference<>(null);
    }
}
