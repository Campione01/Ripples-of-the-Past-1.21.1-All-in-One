package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.compat.RequiemCompat;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.data.CheapTrickData.Chase;
import com.cheaptrick.addon.data.CheapTrickData.Loose;
import com.cheaptrick.addon.data.CheapTrickData.Place;
import com.cheaptrick.addon.entity.BackSeat;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.core.api.time.event.TimeEraseRunningEvent;
import rotp.core.subsystems.target.HitResultUtil;

/**
 * Cheap Trick off every back. It is after one being only: whoever saw the back it was on, or the host it was torn from by
 * force. All of it runs in the ticks of its own body, so that whatever stops, slows or quickens the time of a creature does
 * so to it.
 */
@EventBusSubscriber(modid = CheapTrickAddon.MOD_ID)
public final class CheapTrickHunt {
    /** 10 blocks a second, straight, through whatever is in the way. */
    static final double BLOCKS_PER_TICK = 0.5;
    /** How far it looks for its prey, which it has to see. */
    static final double SIGHT_BLOCKS = 48;
    /** How much farther away than at the beginning its prey may get before it is shaken off. */
    static final double LEAD_BLOCKS = 24;
    /** The peace of a host it was torn from. */
    static final int TORN_OFF_TICKS = 100;
    /** The peace of whoever has shaken it off. */
    static final int SHAKEN_OFF_TICKS = 600;
    /** How long Requiem holds it where it is, each time it locks on somebody who has her. */
    static final int ZEROED_TICKS = 100;
    /** As in {@code Mob.checkDespawn}: idle for longer than that, a creature is gone in one of so many ticks. */
    static final int IDLE_TICKS = 600;
    private static final int GONE_IN_ONE_OF = 800;
    private static final int LOOK_TICKS = 20;
    /** The server's tick in which a time erase last ran in the level. */
    private static final Map<ServerLevel, Integer> ERASED = new WeakHashMap<>();

    private CheapTrickHunt() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onErase(TimeEraseRunningEvent event) {
        ERASED.put(event.getLevel(), event.getLevel().getServer().getTickCount());
    }

    /** Whether time is being erased in the level: nothing Cheap Trick does then has happened. */
    static boolean isErased(ServerLevel level) {
        Integer last = ERASED.get(level);
        // The eraser may tick before the body or after it.
        return last != null && level.getServer().getTickCount() - last <= 1;
    }

    /** It leaves this place for the one who saw the back it was on. */
    static Loose lockedOn(Place from, LivingEntity observer, long now) {
        return new Loose(from, CheapTrickEntity.MAX_HEALTH, observer.getUUID(),
                new Chase(true, BackSeat.on(observer).distanceTo(from.at())), null, now);
    }

    /** It was torn from this host; {@code goal} is where it flies first, null: nowhere. */
    static Loose tornFrom(Place at, LivingEntity host, @Nullable Place goal, long now) {
        return new Loose(at, CheapTrickEntity.MAX_HEALTH, host.getUUID(), null, goal, now + TORN_OFF_TICKS);
    }

    /** One tick of the loose body. */
    static void tick(ServerLevel level, CheapTrickEntity body) {
        CheapTrickData data = CheapTrickData.get(level.getServer());
        if (data.loose() == null) {
            return;
        }
        if (CheapTrickGrip.isHeld(body)) {
            body.setNoActionTime(0);
            return;
        }
        if (body.tickCount % LOOK_TICKS == 0 && data.loose().goal() == null) {
            look(level, data, data.loose());
        }
        advance(level, data, data.loose());
        Loose loose = data.loose();
        if (loose == null) {
            return;
        }
        Vec3 way = loose.place().at().subtract(body.position());
        if (way.horizontalDistanceSqr() > 1.0E-6) {
            body.face((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        }
        if (isForgotten(level, body, loose.hangs())) {
            CheapTrickManager.assign(level.getServer(), null);
        }
    }

    /** A tick without a body, where the ground is not loaded: it flies on through it, and hangs there as it was. */
    static void passUnloaded(ServerLevel level, CheapTrickData data) {
        advance(level, data, data.loose());
    }

    /** By the game's rule for hostile creatures, but on Peaceful too: far from every player, or idle for long. */
    private static boolean isForgotten(ServerLevel level, CheapTrickEntity body, boolean idle) {
        body.setNoActionTime(idle ? body.getNoActionTime() + 1 : 0);
        Player nearest = level.getNearestPlayer(body, -1);
        if (nearest == null) {
            return false;
        }
        double distanceSqr = nearest.distanceToSqr(body);
        if (distanceSqr < Mth.square(MobCategory.MONSTER.getNoDespawnDistance())) {
            body.setNoActionTime(0);
        }
        return distanceSqr > Mth.square(MobCategory.MONSTER.getDespawnDistance())
                || body.getNoActionTime() > IDLE_TICKS && body.getRandom().nextInt(GONE_IN_ONE_OF) == 0;
    }

    private static void advance(ServerLevel level, CheapTrickData data, Loose loose) {
        MinecraftServer server = level.getServer();
        long now = CheapTrickManager.now(server);
        Vec3 at = loose.place().at();
        if (loose.goal() != null) {
            Vec3 next = step(at, loose.goal().at());
            Loose there = loose.at(next);
            data.setLoose(next.equals(loose.goal().at()) ? there.hanging(loose.calmUntil()) : there);
        }
        else if (loose.chase() != null) {
            LivingEntity prey = preyIn(level, loose);
            if (prey == null || BackSeat.on(prey).distanceTo(at) > loose.chase().from() + LEAD_BLOCKS) {
                data.setLoose(loose.hanging(now + SHAKEN_OFF_TICKS));
                return;
            }
            if (RequiemCompat.zeroes(prey)) {
                data.setLoose(loose.hanging(now + ZEROED_TICKS));
                data.hold(now + ZEROED_TICKS);
                CheapTrickBodies.showZero(server);
                return;
            }
            Vec3 seat = BackSeat.on(prey);
            Vec3 next = step(at, seat);
            AABB body = CheapTrickAddon.BODY.get().getDimensions().makeBoundingBox(next);
            if (next.equals(seat) || body.intersects(prey.getBoundingBox())) {
                CheapTrickManager.touch(server, prey, loose.chase().looked());
            }
            else {
                data.setLoose(loose.at(next));
            }
        }
    }

    private static Vec3 step(Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from);
        double distance = way.length();
        return distance <= BLOCKS_PER_TICK ? to : from.add(way.scale(BLOCKS_PER_TICK / distance));
    }

    /**
     * Once a second. Its prey in sight begins a chase; one behind a wall that has come farther away ends it, unless they saw
     * the back: at those it flies whether it sees them or not.
     */
    private static void look(ServerLevel level, CheapTrickData data, Loose loose) {
        LivingEntity prey = preyIn(level, loose);
        if (prey == null) {
            return;
        }
        long now = CheapTrickManager.now(level.getServer());
        double distance = BackSeat.on(prey).distanceTo(loose.place().at());
        if (loose.chase() == null) {
            if (now >= loose.calmUntil() && distance <= SIGHT_BLOCKS && sees(level, loose, prey)) {
                data.setLoose(loose.after(new Chase(false, distance)));
            }
        }
        else if (!loose.chase().looked() && distance > loose.chase().from() && !sees(level, loose, prey)) {
            data.setLoose(loose.hanging(now + SHAKEN_OFF_TICKS));
        }
    }

    @Nullable
    private static LivingEntity preyIn(ServerLevel level, Loose loose) {
        return level.getEntity(loose.prey()) instanceof LivingEntity prey && BackGazeDetector.canCarry(prey) ? prey : null;
    }

    /** All round, from its middle to their eyes; blocks one can see through hide nobody. */
    private static boolean sees(ServerLevel level, Loose loose, LivingEntity prey) {
        Vec3 eye = loose.place().at().add(0, BackSeat.HEIGHT / 2, 0);
        return HitResultUtil.clipBlocks(new ClipContext(eye, prey.getEyePosition(), ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, CollisionContext.empty()), level).getType() == HitResult.Type.MISS;
    }
}
