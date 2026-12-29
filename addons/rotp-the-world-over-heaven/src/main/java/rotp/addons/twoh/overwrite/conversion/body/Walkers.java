package rotp.addons.twoh.overwrite.conversion.body;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.conversion.ConversionSettling;

/**
 * The beings of one level that are loaded and walk about as a block other than a portal. Whatever a block does to those around it
 * asks here first, so that a world without them pays for nothing. Its level's own thread.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class Walkers {
    /** Replaced and never changed: a body may end while they are gone through. */
    private List<WalkingBody> bodies = List.of();
    /** Whose block is doing something at its own place right now, or null. */
    @Nullable BodyCell acting;
    /** What lets out right now what lies in a being: the block's code looks for it at that place. Else null. */
    @Nullable BlockEntity emptied;

    public static Walkers of(Level level) {
        return ((WalkedLevel) level).twoh$walkers();
    }

    public static List<WalkingBody> in(Level level) {
        return of(level).bodies;
    }

    /** What this entity is to those around it while it walks about as a block other than a portal, else null. */
    @Nullable
    public static WalkingBody bodyOf(Entity entity) {
        var bodies = in(entity.level());
        if (bodies.isEmpty()) return null;
        for (WalkingBody body : bodies) {
            if (body.being == entity) return body;
        }
        return null;
    }

    /** The being whose settled block stands in this cell, or null. Both sides. */
    @Nullable
    public static LivingEntity settledAt(Level level, BlockPos pos) {
        for (WalkingBody body : in(level)) {
            if (body.isSettledIn(pos)) return body.being;
        }
        return null;
    }

    /** Whether in this cell the block has settled that this entity is itself or has come out of. Both sides. */
    public static boolean isOwnCell(Entity entity, BlockPos pos) {
        WalkingBody body = settledAround(entity);
        return body != null && body.isSettledIn(pos);
    }

    /** The settled block out of which this entity sees, reaches and shoots: its own, or that of the being that has sent it. Else null. */
    @Nullable
    public static WalkingBody settledAround(Entity entity) {
        var bodies = in(entity.level());
        if (bodies.isEmpty()) return null;
        for (WalkingBody body : bodies) {
            if (body.settled() != null && (body.being == entity || BodyTouch.isSentBy(body.being, entity))) return body;
        }
        return null;
    }

    /** The store that lets out at this place what lay in a being, or null. */
    @Nullable
    public static BlockEntity emptiedAt(Level level, BlockPos pos) {
        BlockEntity store = of(level).emptied;
        return store != null && store.getBlockPos().equals(pos) ? store : null;
    }

    /**
     * What a picture shows of this being. One that is only made for a screen is in no level. Client side.
     *
     * @return null when it is no walking block other than a portal
     */
    @Nullable
    public static WalkingBody shown(LivingEntity being) {
        // Its form may have come while its time stands still.
        if (being.isAddedToLevel()) of(being.level()).see(being);
        WalkingBody known = bodyOf(being);
        if (known != null) return known;
        WalkingForm form = WalkingForms.of(being);
        return form == null || form.isPortal() ? null : new WalkingBody(being, form);
    }

    /** Takes note that a being is a block now, another one, or none any more, and gives it the size of that. */
    void see(LivingEntity being) {
        WalkingBody known = bodyOf(being);
        WalkingForm form = WalkingForms.of(being);
        if (form != null && (form.isPortal() || being.isRemoved())) form = null;
        if (known == null ? form == null : known.form().equals(form)) return;
        if (known != null && known.form().isLike(form)) known.take(form);
        else {
            List<WalkingBody> now = new ArrayList<>(bodies);
            now.remove(known);
            if (form != null) now.add(new WalkingBody(being, form));
            bodies = List.copyOf(now);
        }
        // A settled one stays as large as it came, whatever its block does there.
        if (known == null || form == null || form.settled() == null) being.refreshDimensions();
    }

    /** From the disk, or from another level. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity being && WalkingForms.of(being) != null) of(event.getLevel()).see(being);
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        Walkers walkers = of(event.getLevel());
        WalkingBody body = walkers.bodies.isEmpty() ? null : bodyOf(event.getEntity());
        if (body != null) walkers.bodies = walkers.bodies.stream().filter(other -> other != body).toList();
    }

    @SubscribeEvent
    public static void onTick(LevelTickEvent.Post event) {
        Walkers walkers = of(event.getLevel());
        if (walkers.bodies.isEmpty()) return;
        // The end of a form comes to a client without a word.
        walkers.bodies.forEach(body -> walkers.see(body.being));
        boolean server = !event.getLevel().isClientSide;
        for (WalkingBody body : walkers.bodies) {
            if (server && body.form().settled() != null && (body.settled() == null || !body.isThere())) ConversionSettling.liftOff(body.being);
        }
        for (WalkingBody body : walkers.bodies) {
            BodyFooting.takeAlong(body);
            body.remember();
        }
        for (WalkingBody body : walkers.bodies) {
            BodyFooting.pushAside(body);
            if (server) BodyMining.goOn(body);
            body.rest.goOn(body);
        }
    }
}
