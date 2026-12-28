package rotp.core.gametest;

import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands.starplatinum.SPStarFingerEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MultipartCooldownGameTests {
	private static final String BATCH = "multipart_cooldown";

	private MultipartCooldownGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartStarFingerSharesDragonCooldownAcrossParts(GameTestHelper helper) {
		withDragon(helper, (stand, power, dragon) -> {
			var finger = new SPStarFingerEntity(stand, helper.getLevel());
			Vec3 contact = finger.getOriginPoint(1.0F).add(0, -0.5, 0.75);
			dragon.head.setPos(contact);
			EnderDragonPart tail = dragon.getSubEntities()[3];
			int[] tailContacts = { 0 };
			Consumer<ProjectileImpactEvent> observe = event -> {
				if (event.getProjectile() == finger && event.getRayTraceResult() instanceof EntityHitResult hit
						&& hit.getEntity() == tail) {
					tailContacts[0]++;
				}
			};
			NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ProjectileImpactEvent.class, observe);
			try {
				helper.assertTrue(helper.getLevel().addFreshEntity(finger), "Could not add Star Finger");
				float initial = dragon.getHealth();
				for (int tick = 0; tick < 4 && dragon.partsHit == 0; tick++) {
					finger.tickCount++;
					finger.tick();
				}
				float first = dragon.getHealth();
				helper.assertTrue(initial - first == 4.5F && dragon.lastHurt == 4.5F && dragon.invulnerableTime == 20
						&& dragon.partsHit == 1 && dragon.lastPart == dragon.head, "Star Finger missed the dragon head");

				// Head then tail: every contact reaches the dragon, but the lower tail damage adds nothing until tick ten.
				dragon.head.setPos(dragon.position());
				tail.setPos(contact);
				for (int elapsed = 1; elapsed <= 10; elapsed++) {
					dragon.baseTick();
					finger.tickCount++;
					finger.tick();
					helper.assertTrue(tailContacts[0] == elapsed, "Star Finger lost tail contact at tick " + elapsed);
					if (elapsed < 10) {
						helper.assertTrue(dragon.getHealth() == first && dragon.invulnerableTime == 20 - elapsed
								&& dragon.lastHurt == 4.5F, "Tail bypassed the head's cooldown at tick " + elapsed
										+ ", health " + first + " -> " + dragon.getHealth());
					}
				}
				float afterTail = dragon.getHealth();
				helper.assertTrue(dragon.lastPart == tail && first - afterTail == 2.125F
						&& dragon.invulnerableTime == 20 && dragon.lastHurt == 2.125F,
						"Star Finger tail must store 4.5 / 4 + 1 = 2.125 on tick ten, loss " + (first - afterTail)
								+ ", lastHurt " + dragon.lastHurt);

				// Tail then head: the stronger part adds only the excess without refreshing the cooldown.
				tail.setPos(dragon.position());
				dragon.head.setPos(contact);
				dragon.baseTick();
				finger.tickCount++;
				finger.tick();
				helper.assertTrue(dragon.lastPart == dragon.head && afterTail - dragon.getHealth() == 2.375F
						&& dragon.lastHurt == 4.5F && dragon.invulnerableTime == 19 && dragon.partsHit == 12,
						"Star Finger head must add 4.5 - 2.125 = 2.375, loss " + (afterTail - dragon.getHealth())
								+ ", lastHurt " + dragon.lastHurt + ", cooldown " + dragon.invulnerableTime
								+ ", part calls " + dragon.partsHit);

				// A hit on the weaker part must still arrive with the original projectile, position and Stand metadata.
				DamageSource original = new DamageSource(dragon.lastSource.typeHolder(), finger, stand, contact);
				DamageSourceModified modified = (DamageSourceModified) original;
				modified.jojo_ripples$setStandPower(power);
				modified.jojo_ripples$modifyKnockback(0.25F, 0.75F);
				modified.jojo_ripples$setCounteredTarget(stand);
				float before = dragon.getHealth();
				DamageUtil.hurtRespectingCooldown(tail, original, 4.5F);
				DamageSource received = dragon.lastSource;
				DamageSourceModified copied = (DamageSourceModified) received;
				helper.assertTrue(dragon.partsHit == 13 && dragon.lastPart == tail && dragon.getHealth() == before
						&& original.is(DamageTypeTags.BYPASSES_COOLDOWN) && !received.is(DamageTypeTags.BYPASSES_COOLDOWN)
						&& received.typeHolder() == original.typeHolder() && received.getDirectEntity() == finger
						&& received.getEntity() == stand && contact.equals(received.sourcePositionRaw())
						&& copied.jojo_ripples$standPower() == power && copied.jojo_ripples$addKnockback() == 0.25F
						&& copied.jojo_ripples$knockbackMultiplier() == 0.75F && copied.jojo_ripples$isCounteredOn(stand),
						"The weaker part was skipped, dealt extra damage or lost the projectile's source data");
			}
			finally {
				NeoForge.EVENT_BUS.unregister(observe);
				finger.discard();
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartBarrageRestoresDragonCooldownAfterEveryHit(GameTestHelper helper) {
		withDragon(helper, (stand, power, dragon) -> {
			var user = stand.getUser();
			dragon.head.setPos(user.getEyePosition().add(0, -0.5, 3));
			dragon.invulnerableTime = 17;
			dragon.lastHurt = 37.0F;
			var slot = LivingComponentAction.getComponent(stand);
			var ability = (EntityActionType) power.getAbility("barrage");
			var action = ability.initActionOnAbilityUse(helper.getLevel(), user, stand, null);
			slot.setAction(action, user, SyncType.NO_SYNC);
			try {
				helper.assertTrue(StandEntityBarrageAbility.isDirectionalBarrage(stand, action), "Expected directional barrage");
				for (int tick = 0; tick < 16 && dragon.partsHit < 3; tick++) {
					float before = dragon.getHealth();
					int hits = dragon.partsHit;
					stand.tickCount++;
					slot.tick();
					// Barrage combines the punches of a single tick into one damage call.
					if (stand.barrageHits > 0) {
						helper.assertTrue(dragon.partsHit == hits + 1 && dragon.lastPart == dragon.head
								&& dragon.getHealth() < before, "Barrage failed to damage the head on tick " + tick);
					}
					helper.assertTrue(dragon.invulnerableTime == 17 && dragon.lastHurt == 37.0F,
							"Barrage changed the dragon's cooldown to " + dragon.invulnerableTime
									+ " or its last hit to " + dragon.lastHurt);
					power.tick();
				}
				helper.assertTrue(dragon.partsHit >= 3, "Expected three barrage hits through the same cooldown");
			}
			finally {
				slot.setAction(null, user, SyncType.NO_SYNC);
			}
		});
	}

	private interface Strike {
		void run(StandEntity stand, StandPower power, ObservedDragon dragon);
	}

	private static void withDragon(GameTestHelper helper, Strike strike) {
		var level = helper.getLevel();
		Vec3 feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
		new GameTestChunkTickets(helper).hold(feet, feet.add(0, 0, 16));
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var power = PowerClass.STAND.attachGet(user);
		var type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		var dragon = new ObservedDragon(level);
		try {
			user.moveTo(feet.x, feet.y, feet.z, 0, 0);
			user.setYHeadRot(0);
			helper.assertTrue(level.addFreshEntity(user), "Could not add the Stand user");
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
			power.setResolveLevel(4);
			helper.assertTrue(type.summon(user, power), "Could not summon Star Platinum");
			var stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			stand.moveTo(feet.x, feet.y, feet.z + 1.1, 0, 0);
			stand.setYHeadRot(0);
			stand.yBodyRot = 0;
			power.setStamina(power.getMaxStamina());
			dragon.setPos(feet.add(0, 0, 16));
			helper.assertTrue(level.addFreshEntity(dragon), "Could not add the dragon");
			for (var part : dragon.getSubEntities()) {
				part.setPos(dragon.position());
			}
			strike.run(stand, power, dragon);
		}
		finally {
			dragon.discard();
			GameTestPlayers.discardAfterFailedSetup(user);
		}
		helper.succeed();
	}

	private static final class ObservedDragon extends EnderDragon {
		private int partsHit;
		private EnderDragonPart lastPart;
		private DamageSource lastSource;

		ObservedDragon(Level level) {
			super(EntityType.ENDER_DRAGON, level);
		}

		@Override
		public boolean hurt(EnderDragonPart part, DamageSource source, float damage) {
			partsHit++;
			lastPart = part;
			lastSource = source;
			return super.hurt(part, source, damage);
		}
	}
}
