package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.explosion.CustomExplosion;
import rotp.core.impl.stands.silverchariot.SilverChariotSweepingAttackAbility.SweepingStrike;
import rotp.core.impl.stands.theworld.TheWorldKickAbility.TheWorldKick;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MultipartAreaGameTests {
	private static final String BATCH = "multipart_area";

	private MultipartAreaGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartExplosionHitsDragonOnce(GameTestHelper helper) {
		var level = helper.getLevel();
		Vec3 feet = origin(helper);
		Vec3 center = feet.add(0, 1, 0);
		var dragon = new ObservedDragon(level, false);
		try {
			dragon.spawn(helper, feet, new AABB(center, center).inflate(4));
			float before = dragon.getHealth();
			CustomExplosion blast = new CustomExplosion(level, null, null, center.x, center.y, center.z,
					2.0F, false, Explosion.BlockInteraction.KEEP) {
				@Override
				public ResourceLocation getExplosionType() {
					return null;
				}
			};
			helper.assertTrue(CustomExplosion.explode(blast), "Explosion was cancelled");
			dragon.assertHitOnce(helper, before);
		}
		finally {
			dragon.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartChariotSweepHitsDragonOnce(GameTestHelper helper) {
		sweep(helper, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartWorldKickSweepHitsDragonOnce(GameTestHelper helper) {
		sweep(helper, true);
	}

	private static Vec3 origin(GameTestHelper helper) {
		Vec3 feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
		new GameTestChunkTickets(helper).hold(feet.add(-14, 0, -14), feet.add(14, 0, 14));
		return feet;
	}

	private static void sweep(GameTestHelper helper, boolean kick) {
		var level = helper.getLevel();
		Vec3 feet = origin(helper);
		String standId = kick ? "the_world" : "silver_chariot";
		var type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(standId));
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var power = PowerClass.STAND.attachGet(user);
		var primary = EntityType.ZOMBIE.create(level);
		var dragon = new ObservedDragon(level, false);
		// A refused hit never sets Stand invulnerability. A second attempt on a sibling stays observable.
		var refusing = new ObservedDragon(level, true);
		try {
			user.moveTo(feet.x, feet.y, feet.z - 1, 0, 0);
			user.setYHeadRot(0);
			helper.assertTrue(level.addFreshEntity(user), "Could not add the Stand user");
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = true;
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant " + standId);
			power.setResolveLevel(power.getMaxResolveLevel());
			helper.assertTrue(type.summon(user, power), "Could not summon " + standId);
			var stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			stand.moveTo(feet.x, feet.y, feet.z, 0, 0);
			stand.setYHeadRot(0);
			stand.setFinisherMeter(1.0F);
			power.setStamina(power.getMaxStamina());
			var slot = LivingComponentAction.getComponent(stand);
			AABB area;
			if (kick) {
				primary.setPos(feet.add(0, 0, 2));
				helper.assertTrue(level.addFreshEntity(primary), "Could not add the kick's primary target");
				slot.entityAim.setTarget(new ActionTarget(primary));
				LivingComponentAction.getComponent(user).entityAim.setTarget(new ActionTarget(primary));
				area = primary.getBoundingBox().inflate(0.5, 0, 0.5);
			}
			else {
				double reach = stand.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
				area = stand.getBoundingBox().inflate(reach, 0, reach);
			}
			dragon.spawn(helper, feet, area);
			refusing.spawn(helper, feet, area);
			var ability = (EntityActionType) power.getAbility(kick ? "kick" : "sweeping_attack");
			var action = ability.initActionOnAbilityUse(level, user, stand, null);
			helper.assertTrue(kick ? action instanceof TheWorldKick : action instanceof SweepingStrike,
					"Unexpected registered action for " + standId);
			slot.setAction(action, user, SyncType.NO_SYNC);
			helper.assertTrue(slot.getAction() == action, "Could not start the sweep");
			float before = dragon.getHealth();
			float refusedBefore = refusing.getHealth();
			float primaryBefore = primary.getHealth();
			action.actionPerformStart();
			helper.assertTrue(!kick || primary.getHealth() < primaryBefore, "The kick missed its primary target");
			dragon.assertHitOnce(helper, before);
			refusing.assertHitOnce(helper, refusedBefore);
		}
		finally {
			dragon.discard();
			refusing.discard();
			primary.discard();
			if (power.isSummoned()) {
				LivingComponentAction.getComponent(power.getSummonedStandEntity()).setAction(null, user, SyncType.NO_SYNC);
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
		helper.succeed();
	}

	private static final class ObservedDragon extends EnderDragon {
		private final boolean refuse;
		private int ownerCalls;
		private int partCalls;
		private EnderDragonPart lastPart;

		ObservedDragon(Level level, boolean refuse) {
			super(EntityType.ENDER_DRAGON, level);
			this.refuse = refuse;
		}

		void spawn(GameTestHelper helper, Vec3 feet, AABB area) {
			int side = refuse ? -1 : 1;
			setPos(feet.add(side * 14, 0, 0));
			helper.assertTrue(level().addFreshEntity(this), "Could not add the dragon");
			for (EnderDragonPart part : getSubEntities()) {
				part.setPos(position());
			}
			EnderDragonPart tail = getSubEntities()[3];
			head.setPos(feet.add(side, 0.5, 1.8));
			tail.setPos(feet.add(side * 1.65, 0.5, 2.65));
			helper.assertTrue(!area.intersects(getBoundingBox()) && area.intersects(head.getBoundingBox())
					&& area.intersects(tail.getBoundingBox()) && head.getBoundingBox().intersects(tail.getBoundingBox()),
					"The attack must reach both overlapping parts and miss their parent box");
		}

		@Override
		public boolean hurt(EnderDragonPart part, DamageSource source, float damage) {
			partCalls++;
			lastPart = part;
			return !refuse && super.hurt(part, source, damage);
		}

		@Override
		public boolean hurt(DamageSource source, float damage) {
			ownerCalls++;
			return super.hurt(source, damage);
		}

		void assertHitOnce(GameTestHelper helper, float before) {
			helper.assertTrue(partCalls == 1 && lastPart == head && ownerCalls == 0,
					"Expected one hit on the nearer head, got " + partCalls + " part and " + ownerCalls
							+ " direct owner calls, last part " + lastPart + ", refused " + refuse);
			helper.assertTrue(refuse ? getHealth() == before : getHealth() < before,
					"Unexpected dragon health change from " + before + " to " + getHealth() + ", refused " + refuse);
		}
	}
}
