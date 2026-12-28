package rotp.addons.anubis.client.render;

import java.util.IdentityHashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.client.render.SwordAlone.Attitude;
import rotp.addons.anubis.client.render.SwordAlone.Rest;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.ground.LooseBlade;

/**
 * Every sword out of a hand that this client sees, from tick to tick: how it comes down, and what it shows when it is there. In
 * stopped time it has no ticks, and stays as it is. Render thread only.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class LooseWatch {
    /** So long the game shows one flying to whoever has taken it. */
    private static final int SEEN_AFTER_ITS_END_TICKS = 3;
    /** What lies there when somebody comes into the world has done so for long. */
    private static final int WORLD_IS_NEW_TICKS = 40;
    private static final double GOES_ON_WITHIN_BLOCKS = 1.5;

    /** By identity: one that comes back out of another world is another thing with the same number. */
    private static final Map<Entity, LooseWatch> ALL = new IdentityHashMap<>();

    /** A {@link LooseBlade} or a {@link FlyingBlade}. */
    private final Entity sword;
    private final Tumble tumble;
    private final Waiting waiting;
    private float yaw;
    private float yawBefore;
    private int endedForTicks;

    private LooseWatch(Entity sword) {
        this.sword = sword;
        Tumble before = sword instanceof LooseBlade ? ofOneThatFlewHere(sword) : null;
        tumble = before != null ? before : begins();
        waiting = new Waiting(sword.getId());
        yaw = pointYaw();
        yawBefore = yaw;
    }

    static LooseWatch of(LooseBlade blade) {
        return ALL.computeIfAbsent(blade, LooseWatch::new);
    }

    static LooseWatch of(FlyingBlade blade) {
        return ALL.computeIfAbsent(blade, LooseWatch::new);
    }

    /** After it has moved. The game's own server runs through here as well, on a thread of its own. */
    @SubscribeEvent
    static void onEntityTick(EntityTickEvent.Post event) {
        Entity sword = event.getEntity();
        if ((sword instanceof LooseBlade || sword instanceof FlyingBlade) && sword.level().isClientSide()) {
            LooseWatch known = ALL.get(sword);
            if (known == null) {
                ALL.put(sword, new LooseWatch(sword));
            } else {
                known.tick();
            }
        }
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (!ALL.isEmpty()) {
            ALL.values().removeIf(watch -> watch.sword.level() != Minecraft.getInstance().level
                    || watch.sword.isRemoved() && watch.endedForTicks++ >= SEEN_AFTER_ITS_END_TICKS);
        }
    }

    /** What a sword that flew has come to where it hit something, until the server says so. Null for one that comes from anywhere else. */
    @Nullable
    private static Tumble ofOneThatFlewHere(Entity blade) {
        for (LooseWatch watch : ALL.values()) {
            if (watch.sword instanceof FlyingBlade && watch.sword.isRemoved() && watch.sword.closerThan(blade, GOES_ON_WITHIN_BLOCKS)) {
                return watch.tumble;
            }
        }
        return null;
    }

    private Tumble begins() {
        if (sword instanceof FlyingBlade flying) {
            return flying.isAimed() ? Tumble.pointFirst(-flying.getXRot()) : Tumble.inTheAir(Landing.inTicks(flying), restsAt());
        }
        LooseBlade blade = (LooseBlade) sword;
        int landsInTicks = blade.onGround() ? 0 : Landing.inTicks(blade);
        if (landsInTicks > 1) {
            return Tumble.inTheAir(landsInTicks, restsAt());
        }
        // One that is only just put down falls by a hair in its first tick.
        LocalPlayer player = Minecraft.getInstance().player;
        return Tumble.atRest(restsAt(), player != null && player.tickCount > WORLD_IS_NEW_TICKS);
    }

    private void tick() {
        yawBefore = yaw;
        if (sword instanceof LooseBlade blade) {
            yaw = pointYaw();
            if (blade.onGround()) {
                tumble.rests(restsAt());
            } else if (Landing.isAfloat(blade)) {
                tumble.sinks(Landing.inTicks(blade), restsAt());
            } else {
                tumble.falls(Landing.inTicks(blade), restsAt());
            }
            waiting.tick(blade, tumble.isAtRest(), attitude(1));
        } else if (sword instanceof FlyingBlade flying) {
            int landsInTicks = Landing.inTicks(flying);
            Vec3 way = flying.getDeltaMovement();
            boolean hasHit = way.horizontalDistanceSqr() == 0;
            if (!hasHit) {
                // The game turns whatever has no way to go to the south.
                yaw = pointYaw();
            }
            if (hasHit && way.y >= -flying.getGravity() && landsInTicks == 1) {
                // It is in the ground already, and this client only waits to be told.
                tumble.rests(restsAt());
            } else if (flying.isAimed() && !hasHit) {
                tumble.flies(-flying.getXRot());
            } else if (Landing.isAfloat(flying)) {
                tumble.sinks(landsInTicks, restsAt());
            } else {
                tumble.falls(landsInTicks, restsAt());
            }
        }
    }

    /** Which way its point goes. */
    private float pointYaw() {
        // What is thrown turns the other way round than every other thing; and one on the ground knows where its hilt leans to.
        return sword instanceof FlyingBlade ? -sword.getYRot() : sword.getYRot() + 180;
    }

    /** How far it will have turned over when it comes down. */
    private float restsAt() {
        return sword instanceof LooseBlade blade ? (blade.isBare() ? Rest.STANDS : Rest.LIES).turnDegrees(blade.sword())
                : Rest.STANDS.turnDegrees(((FlyingBlade) sword).getItem());
    }

    Attitude attitude(float partialTick) {
        Rest rest = !(sword instanceof LooseBlade blade) || blade.isBare() ? Rest.STANDS
                // Where it falls from there is nothing any more to lean on.
                : blade.isUpright() && tumble.isAtRest() ? Rest.LEANS : Rest.LIES;
        return new Attitude(rest, Mth.rotLerp(partialTick, yawBefore, yaw),
                tumble.turn(partialTick) + (rest == Rest.STANDS ? tumble.quivers(partialTick) : 0), tumble.settled(partialTick));
    }

    Waiting waiting() {
        return waiting;
    }
}
