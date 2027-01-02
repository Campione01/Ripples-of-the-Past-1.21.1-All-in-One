package rotp.addons.kingcrimson.epitaph.human;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.ItemSteerable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.mixin.epitaph.LivingStateAccessor;

/**
 * A player who steers and what he rides go on in a room as one mover (the owner, 2026-12-31): the way he steered last, and
 * as that mount itself moves under a rider. For each tick of the mount his input of the press is put into his hands and the
 * mount is told that its rider's client is here, so it runs the code of its own that a client runs: the pace of a horse and
 * its steps, a pig's, a boat's water, the flight of what flies, a mod's mount its own. Only what his own client told the server
 * is used: his keys, his look, how far the mount went in the last tick.
 *
 * <p>He looks where he rides. Before a wall, lava or a drop deeper than a rider takes he turns by the least that is clear, and
 * is back on his way when that is; with no way round he pulls up. While he runs from a blast (PhantomAvoidHarmGoal) the
 * reins are his mind's, and so they are once the ride has come to its end. A rider who stood at the press has no course.</p>
 */
public final class SaddleCourse {
    /** The mount whose tick runs now with its rider on his course; null at any other time. The hooks of the game compare themselves with it. */
    @Nullable
    public static Entity driven;

    /** Less than this in a tick, in blocks, is standing. */
    private static final double STANDING = 0.02D;
    /** So many ticks of standing with nothing more to come, and the ride is over. */
    private static final int REST_TICKS = 10;
    /** He looks as far ahead as he goes in so many ticks, and at least and at most this far. */
    private static final double LOOK_TICKS = 12.0D;
    private static final double LOOK_LEAST_BLOCKS = 2.0D;
    private static final double LOOK_MOST_BLOCKS = 8.0D;
    private static final double LOOK_STEP_BLOCKS = 0.5D;
    /** A drop no rider minds; what falls deeper is an edge. */
    private static final double DROP_BLOCKS = 3.0D;
    /** The turns he thinks of, one after the other to either side, and how fast he makes one. */
    private static final float WAY_ROUND_DEGREES = 15.0F;
    private static final int WAYS_ROUND = 7;
    private static final float TURN_DEGREES_A_TICK = 15.0F;
    /** With no ground this far under it at the press, a mod's mount that is not falling flies. */
    private static final double ALOFT_BLOCKS = 4.0D;
    private static final double FALLING_SPEED = 0.35D;

    private final EpitaphPlayerPhantom driver;
    private final Entity mount;
    private final float xxa;
    private final float zza;
    private final boolean jumping;
    private final boolean sprinting;
    private final float pitch;
    /** Where he was heading at the press, and where he heads now. */
    private final float heading;
    private float yaw;
    /** The way he goes, seen from where he heads: to a side, or backwards. */
    private final float aside;
    private final Vec3 gait;
    private final boolean flies;
    private double pace;
    private int rested;
    /** No way round is clear; and whether he holds the mount in now, for that or in the middle of a turn. */
    private boolean noWay;
    private boolean pulledUp;
    private boolean over;
    /** Of the tick that runs: where the mount stood before it, and where its rider looked. */
    private Vec3 from = Vec3.ZERO;
    private float lookYaw;
    private float lookPitch;

    private SaddleCourse(ServerPlayer real, Entity ridden, EpitaphPlayerPhantom driver, Entity mount, Vec3 gait) {
        this.driver = driver;
        this.mount = mount;
        this.gait = gait;
        this.xxa = real.xxa;
        this.zza = real.zza;
        this.jumping = ((LivingStateAccessor) real).kingCrimson$jumping();
        this.sprinting = real.isSprinting();
        this.pitch = real.getXRot();
        // a boat has a heading of its own; anything with a head goes where its rider looks
        this.heading = mount instanceof LivingEntity ? real.getYRot() : ridden.getYRot();
        this.yaw = heading;
        this.pace = gait.horizontalDistance();
        this.aside = aside();
        this.flies = flies(mount, gait);
    }

    private float aside() {
        if (mount instanceof ItemSteerable) {
            return 0.0F;
        }
        if (mount instanceof Boat && zza != 0.0F) {
            return zza > 0.0F ? 0.0F : 180.0F;
        }
        if (xxa != 0.0F || zza != 0.0F) {
            // a ridden creature goes half as fast to a side and a quarter as fast backwards (AbstractHorse.getRiddenInput)
            return (float) Math.toDegrees(Math.atan2(-0.5D * xxa, zza > 0.0F ? zza : 0.25D * zza));
        }
        return pace > STANDING ? Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(gait.z, gait.x)) - 90.0F - heading) : 0.0F;
    }

    /**
     * Gives this copy of a rider his course, from what the real one does at the press: none for one who stands and holds no
     * key, and none for a mount that does not answer to him.
     */
    public static void set(ServerPlayer real, Entity ridden, EpitaphPlayerPhantom driver, Entity mount) {
        Vec3 gait = ridden.getKnownMovement();
        if (gait.horizontalDistance() <= STANDING && Math.abs(gait.y) <= STANDING && real.xxa == 0.0F && real.zza == 0.0F) {
            return;
        }
        driver.course(new SaddleCourse(real, ridden, driver, mount, gait));
        // The server's own mount has none: it is moved by its rider's client. On the ground what is left of a stride goes on.
        mount.setDeltaMovement(mount instanceof LivingEntity && mount.onGround()
                ? gait.multiply(groundGrip(mount), 1.0D, groundGrip(mount)) : gait);
    }

    private static double groundGrip(Entity mount) {
        BlockPos under = mount.getOnPos();
        return mount.level().getBlockState(under).getFriction(mount.level(), under, mount) * 0.91D;
    }

    private static boolean flies(Entity mount, Vec3 gait) {
        if (mount.isNoGravity() || mount instanceof FlyingAnimal || mount instanceof FlyingMob) {
            return true;
        }
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(mount.getType());
        return !type.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) && !mount.onGround() && !mount.isInWater()
                && Math.abs(gait.y) < FALLING_SPEED && fall(mount, mount.getBoundingBox(), ALOFT_BLOCKS) >= ALOFT_BLOCKS;
    }

    /** Before the tick of an entity of a room: its rider takes the reins, if he is on his course. Null when nobody does. */
    @Nullable
    public static SaddleCourse take(Entity mount) {
        if (!(mount.getControllingPassenger() instanceof EpitaphPlayerPhantom driver) || driver.course() == null
                || !driver.course().holds(mount)) {
            return null;
        }
        SaddleCourse course = driver.course();
        course.steer();
        if (course.pulledUp && mount instanceof ItemSteerable) {
            // it runs as long as it has a rider who may steer it: pulled up, it is given none
            course.went(0.0D);
            return null;
        }
        course.from = mount.position();
        course.lookYaw = driver.getYRot();
        course.lookPitch = driver.getXRot();
        driver.setYRot(course.yaw);
        driver.setXRot(course.pitch);
        driver.xxa = course.pulledUp ? 0.0F : course.xxa;
        driver.zza = course.pulledUp ? 0.0F : course.zza;
        driver.setJumping(course.jumping && !course.pulledUp);
        driver.setSprinting(course.sprinting && !course.pulledUp);
        if (mount instanceof Boat boat) {
            boat.setYRot(course.yaw);
            boat.setInput(false, false, driver.zza > 0.0F, driver.zza < 0.0F);
        }
        driven = mount;
        return course;
    }

    /** After that tick, however it ended: he looks where he looked, and holds no key of his own. */
    public void letGo() {
        driven = null;
        driver.setYRot(lookYaw);
        driver.setXRot(lookPitch);
        driver.xxa = 0.0F;
        driver.zza = 0.0F;
        driver.setJumping(false);
        driver.setSprinting(false);
        if (mount.isRemoved()) {
            return;
        }
        Vec3 went = mount.position().subtract(from);
        if (!pulledUp && !mount.horizontalCollision && stalls(went)) {
            // its flight, or its drive, is made of what only its rider's client knows: it goes on as it went
            mount.move(MoverType.SELF, gait.yRot((heading - yaw) * Mth.DEG_TO_RAD).subtract(went));
            went = mount.position().subtract(from);
        }
        went(went.horizontalDistance());
    }

    private void went(double blocks) {
        pace = blocks;
        rested = pace > STANDING ? 0 : rested + 1;
        over = rested >= REST_TICKS && (noWay || xxa == 0.0F && zza == 0.0F);
    }

    // A mount of a mod that went by itself less than half as far as at the press, though it flies or is ridden on.
    private boolean stalls(Vec3 went) {
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(mount.getType());
        return gait.horizontalDistance() > STANDING && (flies || zza > 0.0F)
                && !type.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)
                && went.horizontalDistance() < gait.horizontalDistance() * 0.5D;
    }

    /** Whether this mount goes by this course in the coming tick, and not by what its rider's mind wants. */
    boolean holds(Entity ridden) {
        return !over && ridden == mount && driver.mount() == mount && driver.isAlive()
                && (driver.mind() == null || !driver.mind().runsFromHarm());
    }

    /** Where he heads now. */
    float yaw() {
        return yaw;
    }

    private void steer() {
        if (mount instanceof Boat && zza == 0.0F) {
            // it glides: nothing turns it
            return;
        }
        double ahead = Mth.clamp(pace * LOOK_TICKS, LOOK_LEAST_BLOCKS, LOOK_MOST_BLOCKS);
        float to = heading;
        boolean clear = clear(to, ahead);
        // to the side he is on already first, so that he does not waver before a wall
        float side = Mth.wrapDegrees(yaw - heading) < 0.0F ? -1.0F : 1.0F;
        for (int way = 1; way <= WAYS_ROUND && !clear; way++) {
            to = heading + side * way * WAY_ROUND_DEGREES;
            clear = clear(to, ahead);
            if (!clear) {
                to = heading - side * way * WAY_ROUND_DEGREES;
                clear = clear(to, ahead);
            }
        }
        noWay = !clear;
        if (clear) {
            yaw = Mth.approachDegrees(yaw, to, TURN_DEGREES_A_TICK);
        }
        // turning there he may look at the wall or the edge for a moment: he reins in until he is past it
        pulledUp = noWay || yaw != to && !clear(yaw, LOOK_LEAST_BLOCKS);
    }

    // Whether he could ride on that way so far: up what the mount steps up, down what a rider rides down.
    private boolean clear(float towards, double reach) {
        boolean onLand = mount instanceof LivingEntity && !flies && !mount.isInWater();
        if (onLand && !mount.onGround()) {
            // in a leap or a fall nobody turns
            return true;
        }
        Level level = mount.level();
        Vec3 step = Vec3.directionFromRotation(0.0F, towards + aside).scale(LOOK_STEP_BLOCKS);
        double up = mount instanceof LivingEntity && !flies ? mount.maxUpStep() : 0.0D;
        AABB box = mount.getBoundingBox().deflate(0.05D, 0.0D, 0.05D);
        for (double gone = LOOK_STEP_BLOCKS; gone <= reach; gone += LOOK_STEP_BLOCKS) {
            AABB next = box.move(step.x, 0.0D, step.z);
            double rise = 0.0D;
            while (!level.noCollision(mount, next.move(0.0D, rise, 0.0D))) {
                rise += LOOK_STEP_BLOCKS;
                if (rise > up) {
                    return false;
                }
            }
            next = next.move(0.0D, rise, 0.0D);
            if (onLand) {
                double drop = fall(mount, next, DROP_BLOCKS + LOOK_STEP_BLOCKS);
                boolean water = level.getFluidState(BlockPos.containing(next.getCenter().x, next.minY - drop, next.getCenter().z)).is(FluidTags.WATER);
                if (drop > DROP_BLOCKS && !water) {
                    return false;
                }
                next = next.move(0.0D, -drop, 0.0D);
                if (!mount.fireImmune() && level.getFluidState(BlockPos.containing(next.getCenter().x, next.minY, next.getCenter().z)).is(FluidTags.LAVA)) {
                    return false;
                }
            }
            box = next;
        }
        return true;
    }

    // how far a body in this box falls before it stands, at most so far
    private static double fall(Entity mount, AABB box, double most) {
        return -Entity.collideBoundingBox(mount, new Vec3(0.0D, -most, 0.0D), box, mount.level(), List.of()).y;
    }
}
