package rotp.addons.stickyfingers;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.world.StandingPlaces;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;

import rotp.addons.stickyfingers.ability.StickyFingersHideInMobAbility;
import rotp.addons.stickyfingers.block.StickyFingersZipperBlock;
import rotp.addons.stickyfingers.state.ZipperCloseReason;
import rotp.addons.stickyfingers.state.ZipperCombatCloseReason;
import rotp.addons.stickyfingers.state.ZipperCombatData;
import rotp.addons.stickyfingers.state.ZipperInGround;
import rotp.addons.stickyfingers.state.ZipperLeaseData;
import rotp.addons.stickyfingers.state.ZipperLeaseRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Sticky Fingers' rows of the Disabler table, on the core's Stand nullification (Gold Experience Requiem's Disabler).
 * <ul>
 * <li>SF1: the zippers of other users whose block is in range close as the loss of their Stand closes them, the original
 * blocks coming back; a creature inside an open zipper is moved out first.</li>
 * <li>SF2: the wounds other users zipped shut on creatures in range open again, and the Zipper and Zip Wounds effects
 * leave the creatures that are not players (the players' go in the core's clear).</li>
 * <li>SF3: the body parts other users took off creatures in range go back on, and their entities are discarded.</li>
 * <li>SF4: a user hidden in a mob in range comes out in his own game mode, standing beside the mob (evidence row 55). The
 * core's release of a possession leaves him where he was hidden, at the mob's very position, and nothing pushes two
 * entities apart whose positions are the same: he stayed in the mob, its model filling his view.</li>
 * </ul>
 */
@EventBusSubscriber(modid = StickyFingersAddon.MOD_ID)
public final class StickyFingersNullification {
    private StickyFingersNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        letOutHiders(event, level);
        closeZippers(event, level);
        closeCombat(event, level);
        removeEffects(event, level);
    }

    // Before the core's own release (after this phase), which would find the hide already over.
    private static void letOutHiders(StandNullificationEvent event, ServerLevel level) {
        List<LivingEntity> hiders = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof LivingEntity living && !living.isRemoved() && !event.isCastersOwn(living)
                    && LivingComponentPossession.getEntityPossessedBy(living) instanceof LivingEntity host
                    && event.isInRange(host) && StickyFingersHideInMobAbility.POSSESSION_TYPE.equals(
                            living.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get()).possessionType)) {
                hiders.add(living);
            }
        }
        for (LivingEntity hider : hiders) {
            Entity host = LivingComponentPossession.getEntityPossessedBy(hider);
            hider.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get()).stopPossession();
            Vec3 beside = host != null ? besideHost(level, hider, host) : null;
            if (beside != null) {
                hider.teleportTo(beside.x, beside.y, beside.z);
            }
            hider.fallDistance = 0.0F;
            event.protectLanding(hider);
        }
    }

    // In front of the mob first, where its eyes and so the hider's looked; a hider no free side fits stays in it.
    private static Vec3 besideHost(ServerLevel level, LivingEntity hider, Entity host) {
        double step = (host.getBbWidth() + hider.getBbWidth()) / 2.0D + 0.1D;
        Direction front = Direction.fromYRot(host.getYRot());
        List<Vec3> exits = new ArrayList<>();
        for (double up : new double[] {0.0D, 1.0D}) {
            for (Direction side : List.of(front, front.getClockWise(), front.getCounterClockWise(), front.getOpposite())) {
                exits.add(host.position().add(side.getStepX() * step, up, side.getStepZ() * step));
            }
        }
        return firstExit(level, hider, exits, host.getBoundingBox());
    }

    private static void closeZippers(StandNullificationEvent event, ServerLevel level) {
        ZipperLeaseData leases = ZipperLeaseData.get(level);
        for (ZipperLeaseRecord lease : leases.activeLeases()) {
            if (lease.isPendingRestore() || !lease.dimension().equals(level.dimension().location())
                    || event.isCaster(lease.ownerId()) || !event.isInRange(lease.position())) {
                continue;
            }
            AABB closing = new AABB(lease.position());
            if (lease.linkedPosition() != null) {
                closing = closing.minmax(new AABB(lease.linkedPosition()));
            }
            leaveZipper(level, lease.position(), closing);
            if (lease.linkedPosition() != null) {
                leaveZipper(level, lease.linkedPosition(), closing);
            }
            leases.closeLease(level, lease, ZipperCloseReason.ABILITY_LOST);
        }
    }

    // The block comes back as it was: whoever stands in the hollow would be inside it.
    private static void leaveZipper(ServerLevel level, BlockPos zipper, AABB closing) {
        BlockState state = level.getBlockState(zipper);
        if (!ZipperInGround.isOpenZipper(state)) {
            return;
        }
        Direction facing = state.getValue(StickyFingersZipperBlock.FACING);
        List<Vec3> exits = new ArrayList<>();
        exits.add(Vec3.atBottomCenterOf(zipper.relative(facing)));
        if (state.getValue(StickyFingersZipperBlock.THROUGH)) {
            exits.add(Vec3.atBottomCenterOf(zipper.relative(facing.getOpposite())));
        }
        for (Direction side : Direction.values()) {
            if (side.getAxis() != facing.getAxis()) {
                exits.add(Vec3.atBottomCenterOf(zipper.relative(side)));
            }
        }
        for (LivingEntity inside : level.getEntitiesOfClass(LivingEntity.class, new AABB(zipper),
                creature -> !creature.isSpectator())) {
            Vec3 at = firstExit(level, inside, exits, closing);
            if (at != null) {
                inside.teleportTo(at.x, at.y, at.z);
                inside.fallDistance = 0.0F;
            }
        }
    }

    private static Vec3 firstExit(ServerLevel level, LivingEntity body, List<Vec3> exits, AABB occupied) {
        EntityDimensions size = body.getDimensions(body.getPose());
        Vec3 firstFree = null;
        for (Vec3 at : exits) {
            AABB box = size.makeBoundingBox(at);
            if (box.intersects(occupied)) {
                continue;
            }
            if (StandingPlaces.canStand(level, body, size, at, body.getY())) {
                return at;
            }
            if (firstFree == null && StandingPlaces.withinBounds(level, box, body.getY())
                    && level.noCollision(body, box)) {
                firstFree = at;
            }
        }
        return firstFree;
    }

    private static void closeCombat(StandNullificationEvent event, ServerLevel level) {
        ZipperCombatData.get(level).closeMatching(level,
                wound -> !event.isCaster(wound.ownerId()) && event.isInRange(level.getEntity(wound.targetId())),
                part -> !event.isCaster(part.ownerId())
                        && (event.isInRange(level.getEntity(part.targetId()))
                                || event.isInRange(level.getEntity(part.entityId()))),
                ZipperCombatCloseReason.ABILITY_LOST);
    }

    private static void removeEffects(StandNullificationEvent event, ServerLevel level) {
        ZipperCombatData combat = ZipperCombatData.get(level);
        // The core clears no players in target mode, so a target who is a player is freed here too.
        for (LivingEntity creature : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living == event.getTarget()
                        || !(living instanceof Player) && !event.isCastersOwn(living))) {
            creature.removeEffect(StickyFingersAddon.ZIPPER_EFFECT);
            if (!event.isCaster(combat.woundOwner(creature.getUUID()))) {
                creature.removeEffect(StickyFingersAddon.ZIP_WOUNDS_EFFECT);
            }
        }
    }
}
