package rotp.core.subsystems.entity_useitem;

import javax.annotation.Nullable;

import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.compat.v1_21_4.missingmethods._Projectile;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.Vec3;

public class StandCallbackWhenShooting {

	/**
	 * @return The new projectile shooting vector, readjusted with the Stand's stats
	 */
	@Nullable
	public static Vec3 onStandShootingItemVanilla(Projectile projectile, double x, double y, double z, float velocity, float inaccuracy) {
		if (projectile.getOwner() instanceof StandEntity stand) {
			EntityActionInstance curAction = stand.getCurStandAction();
			boolean crossbowShot = isShotFromCrossbow(projectile) && noteCrossbowHand(stand);
			boolean posed = crossbowShot || isThrown(projectile, stand);
			if (curAction instanceof VanillaItemUseAsAction.ItemUsingInstance using) {
				using.onProjectileLeft();
			}
			// a shot right after the loading does not wait for the arms to come down
			boolean loadingIsOver = curAction != null && curAction.ability == ModSpecialActions.RMB_USING_ITEM.get() && !stand.isUsingItem();
			if (curAction == null || crossbowShot && loadingIsOver) {
				if (!StandItemUse.itemForRightClick(stand).isEmpty()) {
					LivingComponentAction.getComponent(stand).setAction(new VanillaItemClickAsAction.ItemClickInstance(posed), SyncType.TRACKING_AND_SELF);
				}
			}
			// if the stand is throwing multiple, for example, snowballs because the player is holding RMB, 
			// reset the 10 tick timer of VanillaItemClickAsAction.ItemClickInstance
			else if (curAction instanceof VanillaItemClickAsAction.ItemClickInstance click) {
				click.start(posed);
				click.syncPhaseChanges();
			}
			
			curAction = stand.getCurStandAction();
			// if the stand used an item as a projectile, set the offset to the front of the user
			// and readjust the projectile position/movement before it's added
			if (curAction != null && 
					(curAction.ability == ModSpecialActions.RMB_CLICK_ITEM.get()
					|| curAction.ability == ModSpecialActions.RMB_USING_ITEM.get())) {
				velocity = StandStatFormulas.projectileVelocityScaling(stand.getAttackDamage(), velocity);
				inaccuracy = StandStatFormulas.projectileInaccuracyScaling(stand.getPrecision(), inaccuracy);
				Vec3 newProjectileVec = projectile.getMovementToShoot(x, y, z, velocity, inaccuracy);
				
				if (stand.offsetFromUser.isIdle()) {
					Vec3 standOffset = new Vec3(0, 0, 1.5);
					StandOffsetFromUser.Rotations rotations = StandOffsetFromUser.Rotations.HEAD_XY;
					stand.offsetFromUser.setOffset(standOffset, rotations);
					stand.offsetFromUser.syncToTracking();
	
					stand.updatePosition(stand.getUser());
					projectile.setPos(stand.getX(), stand.getEyeY() - 0.1, stand.getZ());
				}
				
				return newProjectileVec;
			}
		}
		return null;
	}

	private static boolean isShotFromCrossbow(Projectile projectile) {
		ItemStack weapon = projectile.getWeaponItem();
		return weapon != null && weapon.getUseAnimation() == UseAnim.CROSSBOW
				|| projectile instanceof FireworkRocketEntity firework && firework.isShotAtAngle();
	}

	private static boolean isThrown(Projectile projectile, StandEntity stand) {
		return projectile instanceof ThrowableProjectile || stand.getItemInHand(stand.getUsedItemHand()).getItem() instanceof ProjectileItem;
	}

	// the clip follows the used hand, which vanilla sets only when an item starts to be used over time
	private static boolean noteCrossbowHand(StandEntity stand) {
		InteractionHand used = stand.getUsedItemHand();
		InteractionHand other = used == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		for (InteractionHand hand : new InteractionHand[] { used, other }) {
			if (stand.getItemInHand(hand).getUseAnimation() == UseAnim.CROSSBOW) {
				stand.setUsedItemHand(hand);
				return true;
			}
		}
		return false;
	}

	public static <T extends Projectile> T shootProjectileWithStandStats(
			_Projectile.ProjectileFactory<T> factory,
			ServerLevel level,
			ItemStack spawnedFrom,
			LivingEntity owner,
			StandEntity ownerAsStand,
			float z,
			float velocity,
			float inaccuracy) {
		return _Projectile.spawnProjectile(
				factory.create(level, owner, spawnedFrom),
				level,
				spawnedFrom,
				projectile -> {
					final float _velocity;
					final float _inaccuracy;
					if (ownerAsStand != null) {
						_velocity = StandStatFormulas.projectileVelocityScaling(ownerAsStand.getAttackDamage(), velocity);
						_inaccuracy = StandStatFormulas.projectileInaccuracyScaling(ownerAsStand.getPrecision(), inaccuracy);
					}
					else {
						_velocity = velocity;
						_inaccuracy = inaccuracy;
					}
					projectile.shootFromRotation(owner, owner.getXRot(), owner.getYRot(), z, _velocity, _inaccuracy);
				});
	}
	
}
