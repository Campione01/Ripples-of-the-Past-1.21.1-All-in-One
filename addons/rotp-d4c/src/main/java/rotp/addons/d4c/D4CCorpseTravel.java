package rotp.addons.d4c;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;

/** What the left leg does on the way: no terrain slows its holder, and what they ride is faster. */
public final class D4CCorpseTravel {
    static final ResourceLocation EFFICIENCY_ID = D4CAddon.id("corpse/left_leg_movement_efficiency");
    private static final ResourceLocation FROST = ResourceLocation.withDefaultNamespace("powder_snow");
    private static final AttributeModifier RIDDEN_SPEED = new AttributeModifier(
            D4CAddon.id("corpse/left_leg_mount_speed"), 0.15D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    private D4CCorpseTravel() {}

    // The exact synced modifier also covers absorbed parts and companions on the client.
    public static boolean ignoresBlockDrag(Entity entity) {
        return entity instanceof LivingEntity living
                && living.getAttributes().hasModifier(Attributes.MOVEMENT_EFFICIENCY, EFFICIENCY_ID);
    }

    static void refreshRider(LivingEntity holder, boolean leftLeg) {
        if (leftLeg) {
            var speed = holder.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) speed.removeModifier(FROST);
        }
        if (holder.getVehicle() instanceof AbstractHorse mount) {
            refreshMount(mount, holder, leftLeg);
        }
    }

    public static void passengersChanged(Entity vehicle) {
        if (vehicle instanceof AbstractHorse mount) {
            refreshMount(mount, null, false);
        }
    }

    private static void refreshMount(AbstractHorse mount, @Nullable LivingEntity holder, boolean leftLeg) {
        var type = mount.getType();
        if (mount.level().isClientSide || (type != EntityType.HORSE && type != EntityType.DONKEY
                && type != EntityType.MULE && type != EntityType.CAMEL)) {
            return;
        }
        // Both camel seats share a single modifier. Re-evaluate after a successful passenger change.
        boolean boosted = mount.hasPassenger(rider -> rider instanceof LivingEntity living && living.isAlive()
                && (living == holder ? leftLeg : D4CCorpseService.holdsPart(living, D4CAddon.SAINT_CORPSE_LEFT_LEG.get())));
        var speed = mount.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || speed.hasModifier(RIDDEN_SPEED.id()) == boosted) return;
        if (boosted) {
            speed.addTransientModifier(RIDDEN_SPEED);
        } else {
            speed.removeModifier(RIDDEN_SPEED.id());
        }
    }
}
