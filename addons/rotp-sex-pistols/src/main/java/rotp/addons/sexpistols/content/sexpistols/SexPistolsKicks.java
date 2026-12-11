package rotp.addons.sexpistols.content.sexpistols;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.projectile.Projectile;

public final class SexPistolsKicks {
    private static final String KICKED = "rotp_mwp:sex_pistols_kicked";
    private static final float SPEED_BOOST = 1.15F;

    private SexPistolsKicks() {}

    public static boolean isFlyingArrow(AbstractArrow arrow) {
        return arrow.isAlive() && !arrow.inGround && !arrow.isNoPhysics()
                && !(arrow instanceof ThrownTrident) && arrow.getDeltaMovement().lengthSqr() > 1.0E-7D;
    }

    public static boolean redirect(LivingEntity owner, Projectile shot, LivingEntity target) {
        if (!(owner.level() instanceof ServerLevel level) || shot.level() != level || target.level() != level
                || !owner.isAlive() || !target.isAlive() || target == owner
                || !(shot instanceof AbstractArrow arrow) || arrow.getOwner() != owner || !isFlyingArrow(arrow)) {
            return false;
        }
        var data = arrow.getPersistentData();
        if (data.getBoolean(KICKED)) {
            return false;
        }
        Vec3 direction = target.getBoundingBox().getCenter().subtract(arrow.position());
        if (direction.lengthSqr() <= 1.0E-7D) {
            return false;
        }
        arrow.shoot(direction.x, direction.y, direction.z, (float) arrow.getDeltaMovement().length() * SPEED_BOOST, 0.0F);
        data.putBoolean(KICKED, true);
        return true;
    }
}
