package rotp.core.subsystems.powerimmunity;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerAbilityScope.Scope;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * The writes of a foreign ability to a protected entity, each with what it would take from them. Only a write that takes
 * something is asked about: one that gives, gives back or changes nothing goes through, unpaid and unanswered. Whoever is
 * killed, removed, moved elsewhere or given a status effect is always asked ({@link PowerAbilityGuards}).
 *
 * <p>Every method says whether the write is refused; false on a client, outside an ability and for the unprotected.</p>
 */
public final class GuardedWrites {

    private GuardedWrites() {}

    public static boolean refusesPosition(Entity target, double x, double y, double z, String sink) {
        return PowerAbilityGuards.isGuarded(target) && isElsewhere(target, x, y, z)
                && PowerAbilityGuards.deny(target, Kind.DISPLACEMENT, sink);
    }

    public static boolean refusesPlacement(Entity target, double x, double y, double z, float yRot, float xRot, String sink) {
        return PowerAbilityGuards.isGuarded(target)
                && (isElsewhere(target, x, y, z) || yRot != target.getYRot() || xRot != target.getXRot())
                && PowerAbilityGuards.deny(target, Kind.DISPLACEMENT, sink);
    }

    public static boolean refusesArrival(Entity target, ServerLevel level, double x, double y, double z, float yRot, float xRot,
            String sink) {
        return level == target.level() ? refusesPlacement(target, x, y, z, yRot, xRot, sink)
                : PowerAbilityGuards.deny(target, Kind.DISPLACEMENT, sink);
    }

    public static boolean refusesArrival(Entity target, DimensionTransition transition, String sink) {
        Vec3 to = transition.pos();
        return refusesArrival(target, transition.newLevel(), to.x, to.y, to.z, transition.yRot(), transition.xRot(), sink);
    }

    private static boolean isElsewhere(Entity target, double x, double y, double z) {
        return x != target.getX() || y != target.getY() || z != target.getZ();
    }

    public static boolean refusesMotion(Entity target, Vec3 motion, String sink) {
        return PowerAbilityGuards.isGuarded(target) && !target.getDeltaMovement().equals(motion)
                && PowerAbilityGuards.deny(target, Kind.DISPLACEMENT, sink);
    }

    public static boolean refusesPush(Entity target, double x, double y, double z, String sink) {
        return PowerAbilityGuards.isGuarded(target) && (x != 0 || y != 0 || z != 0)
                && PowerAbilityGuards.deny(target, Kind.DISPLACEMENT, sink);
    }

    /** Two bodies in each other's way; the game moves neither where one of them passes through others. */
    public static boolean refusesCollision(Entity target, Entity other, String sink) {
        return PowerAbilityGuards.isGuarded(target) && !target.noPhysics && !other.noPhysics
                && !target.isPassengerOfSameVehicle(other) && PowerAbilityGuards.deny(target, Kind.DISPLACEMENT, sink);
    }

    public static boolean refusesKnockback(LivingEntity target, double strength, String sink) {
        return !(strength <= 0) && PowerAbilityGuards.denyKnockback(target, sink);
    }

    public static boolean refusesMount(Entity target, Entity vehicle, String sink) {
        return PowerAbilityGuards.isGuarded(target) && vehicle != target.getVehicle()
                && PowerAbilityGuards.deny(target, Kind.DISPLACEMENT, sink);
    }

    /** Whoever carries somebody by an ability may let them down, and nobody stays on what is gone. */
    public static boolean refusesDismount(Entity target, String sink) {
        if (!PowerAbilityGuards.isGuarded(target)) {
            return false;
        }
        Entity vehicle = target.getVehicle();
        return vehicle != null && !vehicle.isRemoved() && !target.isRemoved() && !isCarrier(vehicle, PowerAbilityScope.current())
                && PowerAbilityGuards.deny(target, Kind.DISPLACEMENT, sink);
    }

    private static boolean isCarrier(Entity vehicle, @Nullable Scope scope) {
        return scope != null && (vehicle == scope.direct() || StandNullificationEvent.standUserOf(vehicle) == scope.user());
    }

    public static boolean refusesIgnition(Entity target, float seconds, String sink) {
        return refusesFire(target, Mth.floor(seconds * 20.0F), sink);
    }

    /** Putting out a fire, shortening it or setting it back to what it was is no harm. */
    public static boolean refusesFire(Entity target, int fireTicks, String sink) {
        return PowerAbilityGuards.isGuarded(target) && fireTicks > 0 && fireTicks > target.getRemainingFireTicks()
                && PowerAbilityGuards.deny(target, Kind.STATE, sink);
    }

    public static boolean refusesFrost(Entity target, int frozenTicks, String sink) {
        return PowerAbilityGuards.isGuarded(target) && frozenTicks > target.getTicksFrozen()
                && PowerAbilityGuards.deny(target, Kind.STATE, sink);
    }

    public static boolean refusesWeightlessness(Entity target, boolean noGravity, String sink) {
        return noGravity && PowerAbilityGuards.isGuarded(target) && !target.isNoGravity()
                && PowerAbilityGuards.deny(target, Kind.STATE, sink);
    }

    public static boolean refusesInvisibility(Entity target, boolean invisible, String sink) {
        return invisible && PowerAbilityGuards.isGuarded(target) && !target.isInvisible()
                && PowerAbilityGuards.deny(target, Kind.STATE, sink);
    }

    public static boolean refusesMindlessness(Mob target, boolean noAi, String sink) {
        return noAi && PowerAbilityGuards.isGuarded(target) && !target.isNoAi()
                && PowerAbilityGuards.deny(target, Kind.CONTROL, sink);
    }

    /** A target taken from a creature is a hold on its will as much as one given to it. */
    public static boolean refusesTarget(Mob mob, @Nullable LivingEntity prey, String sink) {
        return PowerAbilityGuards.isGuarded(mob) && prey != mob.getTarget()
                && PowerAbilityGuards.deny(mob, Kind.CONTROL, sink);
    }

    public static boolean refusesStoppedUse(LivingEntity target, String sink) {
        return PowerAbilityGuards.isGuarded(target) && target.isUsingItem()
                && PowerAbilityGuards.deny(target, Kind.CONTROL, sink);
    }

    public static boolean refusesHealth(LivingEntity target, float health, String sink) {
        return PowerAbilityGuards.isGuarded(target) && !(health >= target.getHealth())
                && PowerAbilityGuards.deny(target, Kind.VITALS, sink);
    }

    public static boolean refusesEquipment(LivingEntity target, EquipmentSlot slot, ItemStack written, String sink) {
        return PowerAbilityGuards.isGuarded(target) && losesItem(target.getItemBySlot(slot), written)
                && PowerAbilityGuards.deny(target, Kind.INVENTORY, sink);
    }

    public static boolean refusesItem(Inventory inventory, int slot, ItemStack written, String sink) {
        return PowerAbilityGuards.isGuarded(inventory.player) && losesItem(inventory.getItem(slot), written)
                && PowerAbilityGuards.deny(inventory.player, Kind.INVENTORY, sink);
    }

    /** A gift into an empty slot, and more of what lies there, takes nothing. */
    private static boolean losesItem(ItemStack held, ItemStack written) {
        return !held.isEmpty() && held != written
                && !(ItemStack.isSameItemSameComponents(held, written) && written.getCount() >= held.getCount());
    }

    public static boolean refusesRemoval(Inventory inventory, int slot, String sink) {
        return PowerAbilityGuards.isGuarded(inventory.player) && !inventory.getItem(slot).isEmpty()
                && PowerAbilityGuards.deny(inventory.player, Kind.INVENTORY, sink);
    }

    public static boolean refusesRemoval(Inventory inventory, ItemStack stack, String sink) {
        return PowerAbilityGuards.isGuarded(inventory.player) && liesIn(inventory, stack)
                && PowerAbilityGuards.deny(inventory.player, Kind.INVENTORY, sink);
    }

    public static boolean refusesClearing(Inventory inventory, String sink) {
        return PowerAbilityGuards.isGuarded(inventory.player) && !inventory.isEmpty()
                && PowerAbilityGuards.deny(inventory.player, Kind.INVENTORY, sink);
    }

    /** A stack that is not in the bag is a gift the bag had no room for: refused, it would be gone. */
    public static boolean refusesDrop(Player player, ItemStack stack, String sink) {
        return PowerAbilityGuards.isGuarded(player) && liesIn(player.getInventory(), stack)
                && PowerAbilityGuards.deny(player, Kind.INVENTORY, sink);
    }

    public static boolean refusesDropFromHand(ServerPlayer player, String sink) {
        return PowerAbilityGuards.isGuarded(player) && !player.getInventory().getSelected().isEmpty()
                && PowerAbilityGuards.deny(player, Kind.INVENTORY, sink);
    }

    private static boolean liesIn(Inventory inventory, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot) == stack) {
                return true;
            }
        }
        return false;
    }
}
