package rotp.core.api.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * One contact in the current query. The contact supplies geometry and receives damage. The owner
 * is the body to check for targeting permission, effects, immunity and duplicate hits. For an ordinary
 * entity they are identical. Distance is squared, measured from the query origin to the hit point.
 */
public record TargetContact(Entity contact, Entity owner, Vec3 hitPoint, double distanceSq) {}
