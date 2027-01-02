package rotp.addons.oasis.ground;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.hamon.HamonFooting;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Ground that is soft now: the round a wearer carries with him, the one his fist leaves for a moment, his domain, or the
 * liquefied blocks he has laid. Server only.
 */
final class SoftField {
    private static final int LOOKS_EVERY_TICKS = 2;
    /** Nobody falls out of it for a hair. */
    static final double RIM_BLOCKS = 0.5;
    private static final double TOUCH_BLOCKS = 0.05;

    private interface Area {
        /** What it lies in, for whoever looks for those on it. */
        List<AABB> boxes();

        boolean holds(AABB body, double slackBlocks);
    }

    final OasisControllerEntity stand;
    final LivingEntity wearer;
    final HardLand land;
    @Nullable final Domain domain;
    private final Area area;
    private final BooleanSupplier lasts;
    private boolean ended;

    private SoftField(OasisControllerEntity stand, LivingEntity wearer, HardLand land, @Nullable Domain domain, Area area,
            BooleanSupplier lasts) {
        this.stand = stand;
        this.wearer = wearer;
        this.land = land;
        this.domain = domain;
        this.area = area;
        this.lasts = lasts;
    }

    static SoftField ball(OasisControllerEntity stand, LivingEntity wearer, HardLand land, Supplier<Vec3> center, double radius,
            BooleanSupplier lasts) {
        return new SoftField(stand, wearer, land, null, new Area() {
            @Override
            public List<AABB> boxes() {
                return List.of(AABB.ofSize(center.get(), radius * 2, radius * 2, radius * 2));
            }

            @Override
            public boolean holds(AABB body, double slackBlocks) {
                return body.getBottomCenter().distanceToSqr(center.get()) <= (radius + slackBlocks) * (radius + slackBlocks);
            }
        }, lasts);
    }

    static SoftField square(Domain domain, BooleanSupplier lasts) {
        AABB box = domain.box();
        return new SoftField(domain.stand(), domain.wearer(), domain.land(), domain, new Area() {
            @Override
            public List<AABB> boxes() {
                return List.of(box);
            }

            @Override
            public boolean holds(AABB body, double slackBlocks) {
                return box.inflate(slackBlocks).contains(body.getBottomCenter());
            }
        }, lasts);
    }

    static SoftField laidBlocks(OasisControllerEntity stand, LivingEntity wearer, BooleanSupplier lasts) {
        ServerLevel level = (ServerLevel) wearer.level();
        UUID maker = wearer.getUUID();
        HardLand land = HardLand.allButLaidBy(level, maker);
        return new SoftField(stand, wearer, land, null, new Area() {
            @Override
            public List<AABB> boxes() {
                return SoftBlocks.boxes(level, maker);
            }

            @Override
            public boolean holds(AABB body, double slackBlocks) {
                return SoftGround.touches(level, body.expandTowards(0, -TOUCH_BLOCKS, 0), land);
            }
        }, lasts);
    }

    boolean isLaidBlocks() {
        return land.isAllButLaid();
    }

    /** Whether its wearer can dive in it where he is; in his domain he may go as deep as he likes. */
    boolean carriesWearer() {
        return !isLaidBlocks() && (domain == null || domain.isOver(wearer.position(), RIM_BLOCKS));
    }

    boolean lasts(ServerLevel level) {
        return !ended && lasts.getAsBoolean() && wearer.level() == level;
    }

    /** Hardens it from outside; the round a wearer carries is switched off with it, and so is his domain. */
    void end() {
        ended = true;
        if (domain != null) {
            stand.closeDomain();
        }
        else if (Sunken.find(wearer) instanceof Sunken sunken && sunken.land == land) {
            stand.harden();
        }
    }

    List<AABB> boxes() {
        return area.boxes();
    }

    boolean holds(AABB body, double slackBlocks) {
        return area.holds(body, slackBlocks);
    }

    /** Takes in whoever and whatever has come to be on it; nobody while a stop of time holds its wearer. */
    void look(ServerLevel level) {
        if (level.getGameTime() % LOOKS_EVERY_TICKS != 0 || TimeStopState.shouldFreezeOnServer(wearer)) {
            return;
        }
        for (AABB box : boxes()) {
            for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, box,
                    body -> !body.hasData(OasisAddon.SUNKEN) && body.onGround() && depthFor(body) != null)) {
                if (!Double.isNaN(SoftGround.surface(level, body.getBoundingBox(), Sunken.Depth.WAIST.blocks(body), land))) {
                    SunkenBodies.sink(body, this);
                }
            }
        }
        SunkenItems.look(level, this);
    }

    /** How deep it takes this body where that is now, or null if it is as hard to it as any ground. */
    @Nullable
    Sunken.Depth depthFor(LivingEntity body) {
        if (!holds(body.getBoundingBox(), body.hasData(OasisAddon.SUNKEN) ? RIM_BLOCKS : 0) || !givesWay(wearer, body)
                || PowerEffectImmunity.isProof(body, wearer, PowerEffectImmunity.Kind.DISPLACEMENT)) {
            return null;
        }
        boolean foe = isFoe(stand, wearer, body);
        if (domain != null) {
            return foe ? Sunken.Depth.OVER_HEAD : Sunken.Depth.OWN_SIDE;
        }
        return foe ? Sunken.Depth.WAIST : null;
    }

    static boolean takes(OasisControllerEntity stand, LivingEntity wearer, LivingEntity body) {
        return givesWay(wearer, body) && isFoe(stand, wearer, body)
                && !PowerEffectImmunity.isImmune(body, wearer, PowerEffectImmunity.Kind.DISPLACEMENT);
    }

    // Whether there is a body that stands on ground at all and that Oasis could take, unless they are proof against it.
    private static boolean givesWay(LivingEntity wearer, LivingEntity body) {
        if (body == wearer || !body.isAlive() || body instanceof StandEntity || body instanceof ArmorStand
                || body.isPassenger() || body.isNoGravity() || body instanceof FlyingMob || body instanceof FlyingAnimal
                || BossLikeEntities.is(body) || HamonFooting.standsOnTop(body)
                || body instanceof Player player && (player.isCreative() || player.isSpectator() || player.getAbilities().flying)) {
            return false;
        }
        return !body.isPassengerOfSameVehicle(wearer)
                && !body.hasIndirectPassenger(wearer)
                && DirectionalGravityApi.getDirection(body) == Direction.DOWN
                && !TimeStopState.shouldFreezeOnServer(body);
    }

    private static boolean isFoe(OasisControllerEntity stand, LivingEntity wearer, LivingEntity body) {
        // The core's own question spares his tamed wolf and not his tamed horse.
        return stand.canAttack(body)
                && !CreatureBonds.isBondedTo(body, wearer.getUUID())
                && !(body instanceof Player player && wearer instanceof ServerPlayer own && !own.canHarmPlayer(player));
    }
}
