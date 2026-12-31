package rotp.core.gametest;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Supplier;

import com.mojang.authlib.GameProfile;

import rotp.core.ServerSavedData;
import rotp.core.api.stand.BlinkLanding;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.StandEntityHeavyPunch;
import rotp.core.impl.stands.boyiiman.BoyIIManMatches;
import rotp.core.impl.stands.crazydiamond.CrazyDBloodCutterEntity;
import rotp.core.impl.stands.crazydiamond.CrazyDMisshapingPunchInput;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GEItemMarkEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceExtractGeneAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceHealOtherAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceMarkItemAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceRevertLifeformAbility;
import rotp.core.impl.stands.hierophant.HGBarrierEntity;
import rotp.core.impl.stands.hierophant.HGGrappleEntity;
import rotp.core.impl.stands.hierophant.HGStringEntity;
import rotp.core.impl.stands.hierophant.HierophantGreenEntity;
import rotp.core.impl.stands.magiciansred.MRCrossfireHurricaneEntity;
import rotp.core.impl.stands.magiciansred.MRDetectorEntity;
import rotp.core.impl.stands.magiciansred.MRRedBindEntity;
import rotp.core.impl.stands.silverchariot.SCRapierEntity;
import rotp.core.impl.stands.silverchariot.SilverChariotDashAttackAbility.DashStrike;
import rotp.core.impl.stands.starplatinum.SPStarFingerEntity;
import rotp.core.impl.stands.starplatinum.StarFingerAbility.StarFingerInstance;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.itemtracking.ItemTracker;
import rotp.core.subsystems.itemtracking.ItemTracking;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTarget.TargetType;
import rotp.core.subsystems.target.ActionTargetRange;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * How far the nine Stands' own skills go and how hard they hit for a user of the natural size, of half and of double of
 * it. The factors are written out, so the natural size is held to the numbers the skills always had. Every quantity of a
 * test is measured before it fails.
 */
@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class StandSkillBodySizeGameTests {
	private static final String BATCH = "rotp_stand_skill_body_size";
	private static final String TOO_FAR = "target_too_far";
	private static final double EDGE = 0.05;
	private static final double COW_HALF_WIDTH = 0.45;
	private static final double COW_HALF_HEIGHT = 0.7;

	// reach: touch, dashes, areas and parts of the Stand's body; range: aims, leashes and areas past the Stand's own reach;
	// stat: the strength of the Stand's blows
	private record Size(double body, double reach, double range, double stat) {}

	private static final List<Size> SIZES = List.of(
			new Size(1, 1, 1, 1),
			new Size(0.5, 0.59460356, 0.70710677, 0.5),
			new Size(2, 1.6817928, 1.4142135, 1.8528482));

	private StandSkillBodySizeGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void starInhalePullsWithinTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "star_platinum", scene -> {
			StandEntity stand = scene.stand;
			Cow cow = scene.cow(stand.position().add(0, 0, 3 * scene.size.reach()));
			EntityActionInstance inhale = scene.perform("inhale");
			double pull = 0.5 * stand.getStandEfficiency();
			double edge = stand.getBoundingBox().maxZ + 12 * scene.size.reach() + COW_HALF_WIDTH;
			// from two of the Stand's own blocks on the pull fades with the distance; nearer, the prey is held
			Map<Double, Double> pulls = new LinkedHashMap<>();
			pulls.put(5 * scene.size.reach(), pull / 5);
			pulls.put(2.1 * scene.size.reach(), pull / 2.1);
			pulls.put(1.5 * scene.size.reach(), pull * 0.5);
			pulls.put(edge - EDGE - stand.getZ(), pull * scene.size.reach() / (edge - EDGE - stand.getZ()));
			pulls.put(edge + EDGE - stand.getZ(), 0.0);
			pulls.forEach((distance, expected) -> {
				cow.setPos(stand.position().add(0, 0, distance));
				cow.setDeltaMovement(Vec3.ZERO);
				scene.tick(1);
				scene.near(cow.getDeltaMovement().length(), expected, "Inhale's pull at " + distance + " blocks");
			});
			scene.check(inhale.getPhase() == ActionPhase.PERFORM, "Inhale ended before it was measured");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void starFingerReachesByTheUsersSize(GameTestHelper helper) {
		double[] natural = new double[1];
		atEverySize(helper, "star_platinum", scene -> {
			scene.look(-90);
			StarFingerInstance action = (StarFingerInstance) scene.perform("star_finger");
			SPStarFingerEntity finger = scene.parts(SPStarFingerEntity.class).getFirst();
			scene.tick(1);
			float before = action.extendableOBB().getLength();
			scene.tick(1);
			scene.check(action.extendableOBB().isMovingForward(), "The drawn Star Finger already turned back");
			scene.near(action.extendableOBB().getLength() - before, 0.3 * 5.5 * finger.getSpeedFactor(), 0.01,
					"The drawn Star Finger's growth");
			scene.reaches(finger, scene.size.reach(), 60, natural, "Star Finger");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theWorldsTimeStopPunchStandsOffByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "the_world", scene -> {
			Cow cow = scene.cow(scene.user.position());
			cow.setPos(scene.user.getX(), scene.user.getEyeY() - cow.getEyeHeight(), scene.user.getZ() + 5);
			EntityActionInstance punch = scene.begin("ts_punch");
			scene.check(punch.standRotationTarget != null && punch.standRotationTarget.getEntity() == cow,
					"The time stop punch did not go for the cow");
			scene.near(cow.getZ() - scene.stand.getZ(),
					0.5 * scene.size.reach() + scene.stand.getBbWidth() + COW_HALF_WIDTH, "The time stop punch's distance to its target");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theWorldsKickSweepsByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "the_world", scene -> {
			for (double off : new double[] { -EDGE, EDGE }) {
				Vec3 ahead = scene.user.position().add(0, 0, 1.5);
				Cow primary = scene.cow(ahead);
				Cow beside = scene.cow(ahead.add(2 * COW_HALF_WIDTH + 0.5 * scene.size.reach() + off, 0, 0));
				scene.stand.setPos(scene.user.position());
				scene.aim(new ActionTarget(primary));
				EntityActionInstance kick = scene.begin("kick");
				for (int tick = 0; tick < 40 && !kick.isOver() && primary.getHealth() == primary.getMaxHealth(); tick++) {
					scene.tick(1);
				}
				scene.check(primary.getHealth() < primary.getMaxHealth(), "The kick missed its target");
				scene.check((beside.getHealth() < beside.getMaxHealth()) == off < 0, "The kick's sweep took " + beside.getHealth()
						+ " of " + beside.getMaxHealth() + " health " + off + " blocks from its edge");
				primary.discard();
				beside.discard();
				scene.endAction();
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void lifeDetectorFlameSearchesAndFloatsByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "magicians_red", scene -> {
			MRDetectorEntity flame = new MRDetectorEntity(scene.user, scene.level);
			scene.add(flame);
			flame.tick();
			Vec3 offset = flame.position().subtract(scene.user.getEyePosition());
			scene.near(offset.distanceTo(new Vec3(-0.5, -0.5, 1.5).scale(scene.size.body())), 0,
					"The flame's place before its user, off by");
			scene.near(flame.getBbWidth(), ModEntityTypes.MR_DETECTOR.get().getWidth() * scene.size.reach(), "The flame's width");
			Cow cow = scene.cow(flame.position().add(0, 15 * scene.size.range() - EDGE, 0));
			flame.tick();
			scene.check(flame.isEntityDetected(), "The flame did not find a cow within its range");
			cow.setPos(cow.position().add(0, 2 * EDGE, 0));
			flame.tick();
			scene.check(!flame.isEntityDetected(), "The flame found a cow past its range");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void redBindReachesAndHoldsByTheUsersSize(GameTestHelper helper) {
		double[] natural = new double[1];
		atEverySize(helper, "magicians_red", scene -> {
			scene.look(-90);
			scene.perform("red_bind");
			scene.reaches(scene.parts(MRRedBindEntity.class).getFirst(), scene.size.reach(), 12, natural, "Red Bind");
			scene.endAction();
			scene.look(0);

			StandEntity stand = scene.stand;
			Cow cow = scene.cow(new Vec3(stand.getX(), stand.getEyeY() - 0.9, stand.getZ() + 1.5));
			scene.perform("red_bind");
			MRRedBindEntity bind = scene.parts(MRRedBindEntity.class).getFirst();
			for (int tick = 0; tick < 7 && !bind.isAttachedToAnEntity(); tick++) {
				bind.tick();
			}
			scene.check(bind.isAttachedToAnEntity(), "Red Bind did not take the cow before it");
			// the bind's hold sets every motion to 0: its pull moves the cow outright
			DoubleUnaryOperator drawnIn = distance -> {
				cow.setPos(stand.position().add(0, 0, distance));
				cow.setDeltaMovement(Vec3.ZERO);
				bind.tick();
				return distance - (cow.getZ() - stand.getZ());
			};
			scene.near(drawnIn.applyAsDouble(2 * scene.size.reach() - EDGE), 0, "Red Bind's pull on one it already has close");
			scene.near(drawnIn.applyAsDouble(2 * scene.size.reach() + EDGE), 0.2, "Red Bind's pull on one still away");
			drawnIn.applyAsDouble(10 * scene.size.range() - EDGE);
			scene.check(bind.isAlive(), "Red Bind let go of one within its range");
			drawnIn.applyAsDouble(10 * scene.size.range() + EDGE);
			scene.check(!bind.isAlive(), "Red Bind held one past its range");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void magiciansRedsKickSlidesByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "magicians_red", scene -> {
			EntityActionInstance kick = scene.begin("kick");
			double slide = 0;
			for (int tick = 0; tick < 40 && !kick.isOver(); tick++) {
				scene.tick(1);
				slide = Math.max(slide, scene.stand.getDeltaMovement().length());
			}
			scene.near(slide, 3 * scene.size.reach(), "The kick's slide");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void crossfireHurricaneBurstsByTheUsersSize(GameTestHelper helper) {
		List<Float> bursts = new ArrayList<>();
		Consumer<ExplosionEvent.Start> burst = event -> {
			if (event.getExplosion().getDirectSourceEntity() instanceof MRCrossfireHurricaneEntity) {
				bursts.add(event.getExplosion().radius());
				event.setCanceled(true);
			}
		};
		NeoForge.EVENT_BUS.addListener(ExplosionEvent.Start.class, burst);
		try {
			atEverySize(helper, "magicians_red", scene -> {
				bursts.clear();
				EntityActionInstance action = scene.begin("crossfire_hurricane");
				action.actionPerformStart();
				MRCrossfireHurricaneEntity shot = scene.owned(MRCrossfireHurricaneEntity.class).getFirst();
				BlockPos wall = BlockPos.containing(shot.position().add(0, 0, 5));
				for (BlockPos pos : BlockPos.betweenClosed(wall.offset(-1, -1, 0), wall.offset(1, 2, 0))) {
					scene.put(pos.immutable(), Blocks.STONE.defaultBlockState());
				}
				for (int tick = 0; tick < 20 && bursts.isEmpty() && shot.isAlive(); tick++) {
					shot.tick();
				}
				scene.check(bursts.size() == 1, "Crossfire Hurricane burst " + bursts.size() + " times at the wall");
				scene.near(bursts.isEmpty() ? 0 : bursts.getFirst(), 3 * shot.getScale() * scene.size.reach(), "Crossfire Hurricane's burst");
			});
		}
		finally {
			NeoForge.EVENT_BUS.unregister(burst);
		}
	}

	// the flame itself strikes with the Stand's strength, its burst has the size once: through its radius
	@GameTest(template = "empty", batch = BATCH)
	public static void crossfireHurricaneStrikesByTheUsersSizeOnce(GameTestHelper helper) {
		boolean[] bursts = new boolean[1];
		Consumer<ExplosionEvent.Start> start = event -> {
			if (event.getExplosion().getDirectSourceEntity() instanceof MRCrossfireHurricaneEntity && !bursts[0]) {
				event.setCanceled(true);
			}
		};
		// a burst that leaves no fire in the test's air
		Consumer<ExplosionEvent.Detonate> detonate = event -> {
			if (event.getExplosion().getDirectSourceEntity() instanceof MRCrossfireHurricaneEntity) {
				event.getExplosion().clearToBlow();
			}
		};
		NeoForge.EVENT_BUS.addListener(ExplosionEvent.Start.class, start);
		NeoForge.EVENT_BUS.addListener(ExplosionEvent.Detonate.class, detonate);
		try {
			atEverySize(helper, "magicians_red", scene -> {
				for (boolean special : new boolean[] { false, true }) {
					String what = special ? "The special Crossfire Hurricane's " : "Crossfire Hurricane's ";
					scene.begin(special ? "crossfire_hurricane_special" : "crossfire_hurricane").actionPerformStart();
					List<MRCrossfireHurricaneEntity> shots = scene.owned(MRCrossfireHurricaneEntity.class);
					MRCrossfireHurricaneEntity shot = shots.getFirst();
					shots.stream().skip(1).forEach(Entity::discard);
					double strength = shot.getScale();
					bursts[0] = false;
					scene.near(scene.lossTo(shot), (special ? 2 : 6) * strength * scene.size.stat(), what + "hit");

					bursts[0] = true;
					double radius = (special ? 1 : 3) * strength * scene.size.reach();
					// well away from the user, whom the burst would hurt too
					shot.setPos(shot.position().add(0, 30, 0));
					Cow cow = scene.cow(shot.position().add(0, 0, radius));
					scene.call(shot, MRCrossfireHurricaneEntity.class, "explode", new Class<?>[0]);
					// half of the way to the end of its area: vanilla's (0.5 * 0.5 + 0.5) / 2 * 7 * 2 per block of radius, and 1
					scene.near(cow.getMaxHealth() - cow.getHealth(), 5.25 * radius + 1, what + "burst");
					cow.discard();
					scene.endAction();
				}
			});
		}
		finally {
			NeoForge.EVENT_BUS.unregister(start);
			NeoForge.EVENT_BUS.unregister(detonate);
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void specialCrossfireHurricaneAimsByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "magicians_red", scene -> {
			scene.look(-90);
			scene.aimAssist(false);
			scene.stand.setPos(scene.user.position());
			double eyes = Math.max(scene.user.getEyeY(), scene.stand.getEyeY());
			Cow cow = scene.cow(scene.user.position());
			for (double off : new double[] { -EDGE, EDGE }) {
				cow.setPos(scene.user.getX(), eyes + 64 * scene.size.range() + off, scene.user.getZ());
				EntityActionInstance action = scene.begin("crossfire_hurricane_special");
				action.actionPerformStart();
				List<MRCrossfireHurricaneEntity> shots = scene.owned(MRCrossfireHurricaneEntity.class);
				boolean aimed = !shots.isEmpty() && scene.field(shots.getFirst(), MRCrossfireHurricaneEntity.class, "targetPos") != null;
				scene.check(!shots.isEmpty() && aimed == off < 0, shots.size() + " shots of the special Crossfire Hurricane, aimed "
						+ aimed + ", with a cow " + off + " blocks from the end of its aim");
				shots.forEach(Entity::discard);
				scene.endAction();
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void hierophantGreensPartsReachByTheUsersSize(GameTestHelper helper) {
		double[] attack = new double[1];
		double[] bind = new double[1];
		double[] grapple = new double[1];
		atEverySize(helper, "hierophant_green", scene -> {
			scene.look(-90);
			scene.perform("string_attack");
			scene.reaches(scene.parts(HGStringEntity.class).getLast(), scene.size.reach(), 30, attack, "String Attack");
			scene.endAction();
			scene.perform("string_bind");
			scene.reaches(scene.parts(HGStringEntity.class).getLast(), scene.size.reach(), 40, bind, "Binding strings");
			scene.endAction();
			scene.perform("grapple");
			scene.reaches(scene.parts(HGGrappleEntity.class).getFirst(), scene.size.range(), 5, grapple, "Grapple");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void hierophantsBarrierCutsByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "hierophant_green", scene -> {
			HierophantGreenEntity stand = (HierophantGreenEntity) scene.stand;
			BlockPos above = scene.user.blockPosition().above(6);
			stand.attachBarrier(above.west(4));
			stand.attachBarrier(above.east(4));
			HGBarrierEntity barrier = scene.owned(HGBarrierEntity.class).stream().filter(HGBarrierEntity::isAttachedToBlock)
					.findFirst().orElseThrow();
			Cow cow = scene.cow(Vec3.atCenterOf(above).subtract(0, COW_HALF_HEIGHT, 0));
			barrier.tick();
			scene.check(barrier.wasRipped(), "The barrier did not meet the cow in it");
			scene.near(cow.getMaxHealth() - cow.getHealth(), 2 * scene.size.stat(), "The barrier's cut");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void silverChariotsDashFollowsTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "silver_chariot", scene -> {
			StandEntity stand = scene.stand;
			scene.standAttribute(ModEntityAttributes.STAND_SPEED, 12);
			scene.standAttribute(ModEntityAttributes.STAND_PRECISION, 0);
			scene.check(stand.getAttackSpeed() < 24 && stand.getPrecision() == 0, "setup: a fast or precise Silver Chariot");
			EntityActionInstance dash = scene.perform("dash_attack");
			scene.near(stand.position().subtract(scene.user.position()).horizontalDistance(), scene.size.body(),
					"The dash's start before its user");
			double ticks = Math.max(dash.phasesLength.getFloat(ActionPhase.PERFORM), 1);
			if (stand.getDeltaMovement().lengthSqr() == 0) {
				scene.tick(1);
			}
			scene.near(stand.getDeltaMovement().length() * ticks, 10 * scene.size.reach(), "The dash's length");
			scene.endAction();

			dash = scene.begin("dash_attack");
			scene.look(0);
			scene.user.setXRot(-90);
			for (double off : new double[] { -EDGE, EDGE }) {
				Cow cow = scene.cow(new Vec3(stand.getX() + COW_HALF_WIDTH + 0.25 * scene.size.reach() + off,
						stand.getEyeY() - 0.7, stand.getZ() + 2 * scene.size.reach()));
				scene.call(dash, DashStrike.class, "hitDashTargets", new Class<?>[] { Level.class, StandEntity.class }, scene.level, stand);
				scene.check((cow.getHealth() < cow.getMaxHealth()) == off < 0,
						"The dash left a cow " + off + " blocks from its side at " + cow.getHealth() + " health");
				cow.discard();
				stand.setYRot(0);
				stand.setXRot(0);
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void rapierRicochetsAtTargetsByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "silver_chariot", scene -> {
			SCRapierEntity rapier = new SCRapierEntity(scene.stand, scene.level);
			rapier.setPos(scene.user.position().add(4, 0, 0));
			scene.add(rapier);
			Cow cow = scene.cow(rapier.position());
			for (double off : new double[] { -EDGE, EDGE }) {
				rapier.setDeltaMovement(0, -1, 0);
				cow.setPos(rapier.position().add(0, 16 * scene.size.range() + 1 + off, 0));
				boolean back = (boolean) scene.call(rapier, SCRapierEntity.class, "ricochet", new Class<?>[] { Direction.class }, Direction.UP);
				scene.check(back == off < 0, "The rapier ricocheted " + back + " at a cow " + off + " blocks from the end of its search");
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void silverChariotsThrownRapierStrikesByTheUsersSize(GameTestHelper helper) {
		double[] power = new double[1];
		atEverySize(helper, "silver_chariot", scene -> {
			if (scene.size.body() == 1) {
				power[0] = scene.stand.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
			}
			scene.begin("rapier_launch").actionPerformStart();
			scene.near(scene.lossTo(scene.owned(SCRapierEntity.class).getFirst()), power[0] * 1.5 * scene.size.stat(),
					"The thrown rapier's hit");
		});
	}

	// as every shot that takes its Stand's strength with it: the size is in that strength already
	@GameTest(template = "empty", batch = BATCH)
	public static void crazyDiamondsBloodCutterStrikesByTheUsersSizeOnce(GameTestHelper helper) {
		double[] strength = new double[1];
		atEverySize(helper, "crazy_diamond", scene -> {
			if (scene.size.body() == 1) {
				strength[0] = scene.stand.getAttackDamage() / 8;
			}
			scene.begin("blood_cutter").actionPerformStart();
			scene.near(scene.lossTo(scene.owned(CrazyDBloodCutterEntity.class).getFirst()), 4 * strength[0] * scene.size.stat(),
					"The blood cutter's hit");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void crazyDiamondsTouchFollowsTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "crazy_diamond", scene -> {
			double reach = scene.size.reach();
			Cow cow = scene.cow(scene.user.position().add(0, 0, 3));
			cow.setHealth(4);
			scene.refusesPast("heal", new ActionTarget(cow), cow.getBoundingBox(), 8 * reach, TOO_FAR);
			SnowGolem golem = scene.mob(EntityType.SNOW_GOLEM, scene.user.position().add(0, 0, 3));
			// past its reach Revert drops the entity and asks for an item
			scene.refusesPast("revert_state", new ActionTarget(golem), golem.getBoundingBox(), 8 * reach, "item_offhand");
			scene.standAt(3, golem.getBoundingBox());
			EntityActionInstance revert = scene.begin("revert_state");
			scene.keeps("Revert's hold on its entity", golem.getBoundingBox(), 8 * reach, () -> (boolean) scene.call(revert,
					revert.getClass(), "keepsEntityTarget", new Class<?>[] { ActionTarget.class, Level.class }, new ActionTarget(golem), scene.level));
			scene.endAction();

			BlockPos stone = scene.put(scene.user.blockPosition().offset(0, 1, 5), Blocks.STONE.defaultBlockState());
			golem.discard();
			scene.refusesPast("block_anchor_make", new ActionTarget(stone, Direction.NORTH), new AABB(stone), 10 * reach, TOO_FAR);

			scene.standAt(2, cow.getBoundingBox());
			scene.aim(new ActionTarget(cow));
			EntityActionInstance finisher = scene.begin("finisher");
			scene.keeps("The misshaping follow-up's hold on its victim", cow.getBoundingBox(), 8 * reach,
					() -> (boolean) scene.call(null, CrazyDMisshapingPunchInput.class, "takesTaskTarget",
							new Class<?>[] { StandEntityHeavyPunch.class, LivingEntity.class }, finisher, scene.user));
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void crazyDiamondRestoresAndSplashesByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "crazy_diamond", scene -> {
			long blocks = Math.round(12 * scene.size.reach());
			for (boolean resolve : new boolean[] { false, true }) {
				int reach = CrazyDRestoreTerrainAbility.restorationDistManhattan(scene.user, resolve);
				scene.check(reach == blocks, "Restore Terrain reaches " + reach + " blocks, not " + blocks);
			}
			for (double off : new double[] { -EDGE, EDGE }) {
				CrazyDBloodCutterEntity cutter = new CrazyDBloodCutterEntity(scene.user, scene.level);
				cutter.setPos(scene.user.position().add(3, 0, 0));
				scene.add(cutter);
				Vec3 center = cutter.getBoundingBox().getCenter();
				Cow cow = scene.cow(center.add(0, 4 * scene.size.reach() + off, 0));
				scene.call(cutter, CrazyDBloodCutterEntity.class, "breakProjectile", new Class<?>[] { TargetType.class, HitResult.class },
						TargetType.BLOCK, new BlockHitResult(center, Direction.UP, BlockPos.containing(center), false));
				boolean splashed = scene.power.userStandEffects.getEffectsOfType(ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get())
						.anyMatch(effect -> effect.getTarget() == cow);
				scene.check(splashed == off < 0, "The blood cutter splashed " + splashed + " a cow " + off + " blocks from its edge");
				cow.discard();
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void goldExperiencesTouchFollowsTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "gold_experience", scene -> {
			double reach = scene.size.reach();
			// the client picked nothing: the ray from the user's own eyes has to find every target
			scene.aim(ActionTarget.EMPTY);
			Cow cow = scene.ahead(scene.cow(scene.user.position()), 2 * reach);
			cow.setHealth(4);
			scene.user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_INGOT, 8));
			scene.refusesPast("lifeshot", ActionTarget.EMPTY, cow.getBoundingBox(), 8 * reach, TOO_FAR);
			scene.refusesPast("heal_other", ActionTarget.EMPTY, cow.getBoundingBox(), 8 * reach, TOO_FAR);
			scene.keeps("Extract Gene's aim", cow.getBoundingBox(), 8 * reach, () -> scene.call(null, GoldExperienceExtractGeneAbility.class,
					"aimed", new Class<?>[] { LivingEntity.class }, scene.user) == cow);
			cow.setAge(-24000);
			scene.ahead(cow, 2 * reach);
			scene.refusesPast("bone_meal", ActionTarget.EMPTY, cow.getBoundingBox(), 8 * reach, TOO_FAR);
			cow.discard();

			Boat boat = EntityType.BOAT.create(scene.level);
			boat.setNoGravity(true);
			scene.ahead(boat, 2 * reach);
			scene.add(boat);
			scene.keeps("Create Lifeform's aim at a boat", boat.getBoundingBox(), 8 * reach, () -> scene.lifeformSource().getEntity() == boat);
			boat.discard();

			BlockPos moss = scene.put(BlockPos.containing(scene.user.getEyePosition().add(0, 0, 2)), Blocks.MOSS_BLOCK.defaultBlockState());
			scene.put(moss.above(), Blocks.STONE.defaultBlockState());
			scene.refusesPast("bone_meal", ActionTarget.EMPTY, new AABB(moss), 10 * reach, TOO_FAR);
			scene.keeps("Create Lifeform's aim at a block", new AABB(moss), 10 * reach,
					() -> scene.lifeformSource().getType() == TargetType.BLOCK);
			scene.clearBlocks();

			// the end of that ray
			scene.standAttribute(ModEntityAttributes.STAND_PRECISION, 0);
			scene.stand.setPos(scene.user.position());
			for (boolean assist : new boolean[] { false, true }) {
				scene.aimAssist(assist);
				for (double off : new double[] { -EDGE, EDGE }) {
					Cow patient = scene.ahead(scene.cow(scene.user.position()), 5 * reach + off);
					scene.check((scene.call(null, GoldExperienceHealOtherAbility.class, "findLookTarget",
							new Class<?>[] { LivingEntity.class, Level.class }, scene.user, scene.level) != null) == off < 0,
							"Heal Other, aim assist " + assist + ", with a cow " + off + " blocks from the end of its aim");
					patient.discard();
				}
			}

			// the item entities on the look ray, with nothing under the crosshair
			ItemEntity item = new ItemEntity(scene.level, 0, 0, 0, new ItemStack(Items.IRON_INGOT), 0, 0, 0);
			item.setNoGravity(true);
			scene.add(item);
			Vec3 eyes = scene.user.getEyePosition();
			for (double off : new double[] { -EDGE, EDGE }) {
				item.setPos(eyes.x, eyes.y - 0.125, eyes.z + 10 * reach + item.getBbWidth() / 2 + off);
				scene.stand.setPos(item.position().add(0, 0, -2));
				scene.check((scene.lifeformSource().getEntity() == item) == off < 0,
						"Create Lifeform took " + scene.lifeformSource() + " with an item " + off + " blocks from the end of its ray");
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void goldExperienceAimsAgainByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "gold_experience", scene -> {
			scene.look(-90);
			scene.stand.setPos(scene.user.position());
			// the assist widens its targets by the Stand's precision
			scene.standAttribute(ModEntityAttributes.STAND_PRECISION, 0);
			for (boolean assist : new boolean[] { false, true }) {
				scene.aimAssist(assist);
				// with the assist the Stand's own ray follows the user's
				double eyes = assist ? Math.max(scene.user.getEyeY(), scene.stand.getEyeY()) : scene.user.getEyeY();
				for (double off : new double[] { -EDGE, EDGE }) {
					Cow calf = scene.cow(scene.user.position());
					calf.setAge(-24000);
					calf.setPos(scene.user.getX(), eyes + 64 * scene.size.range() + off, scene.user.getZ());
					EntityActionInstance action = scene.begin("bone_meal");
					action.actionPerformStart();
					scene.check((calf.getAge() > -24000) == off < 0, "Bone Meal, aim assist " + assist + ", left a calf " + off
							+ " blocks from the end of its aim at age " + calf.getAge());
					calf.discard();
					scene.endAction();
				}
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void goldExperiencesBondsReachByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "gold_experience", scene -> {
			scene.look(-90);
			double range = 128 * scene.size.range();
			Vec3 feet = scene.user.position();

			ItemStack marked = new ItemStack(Items.IRON_INGOT);
			ItemTracker tracker = ItemTracking.getItemTracking(scene.level).startTracking(marked, scene.level);
			try {
				GEItemMarkEffect mark = ModStandAbilities.EFFECT_GE_ITEM_MARK.get().create(scene.level);
				mark.withItemTracker(tracker);
				scene.power.userStandEffects.addEffect(mark);
				ItemEntity item = new ItemEntity(scene.level, feet.x, feet.y + 3, feet.z, marked, 0, 0, 0);
				item.setNoGravity(true);
				scene.add(item);
				for (double off : new double[] { -0.5, 0.5 }) {
					item.setPos(feet.add(0, range + off, 0));
					boolean found = GoldExperienceMarkItemAbility.getTargetedMarkedItem(scene.power, scene.user) == tracker;
					scene.check(found == off < 0, "A marked item " + off + " blocks from the end of the mark's range was pointed at: " + found);
				}
				item.discard();
			}
			finally {
				ItemTracking.getItemTracking(scene.level).stopTracking(tracker.trackerId, scene.level);
			}

			Cow cow = scene.cow(feet.add(0, 3, 0));
			GECreatedLifeformEffect lifeform = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(scene.level);
			lifeform.setSourceItem(new ItemStack(Items.STICK));
			lifeform.withTarget(cow);
			scene.power.userStandEffects.addEffect(lifeform);
			scene.power.userStandEffects.tick();
			for (double off : new double[] { -EDGE, EDGE }) {
				cow.setPos(feet.add(0, range + off, 0));
				boolean found = GoldExperienceRevertLifeformAbility.findAimedLifeform(scene.power, scene.user).isPresent();
				scene.check(found == off < 0, "Revert Lifeform found " + found + " a lifeform " + off + " blocks from the end of its range");
				scene.power.setStamina(scene.power.getMaxStamina());
				scene.power.userStandEffects.tick();
				scene.check(lifeform.isStopped() == off > 0, "A lifeform " + off + " blocks from the end of its leash turned back: "
						+ lifeform.isStopped());
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void standTasksKeepTheirTargetsByTheUsersSize(GameTestHelper helper) {
		atEverySize(helper, "hierophant_green", scene -> {
			Cow cow = scene.cow(scene.user.position().add(0, 0, 3));
			StandEntityAbility strings = (StandEntityAbility) scene.ability("string_attack");
			scene.keeps("A task's hold on an entity", cow.getBoundingBox(), 8 * scene.size.reach(),
					() -> strings.keepsTaskTarget(scene.stand, new ActionTarget(cow)));
			// looking up, so that only the aim itself can give the blink its target
			scene.look(-90);
			scene.aim(new ActionTarget(cow));
			scene.keeps("A blink's aim", cow.getBoundingBox(), 8 * scene.size.reach(),
					() -> BlinkLanding.target(scene.user, scene.power, 1, true).getEntity() == cow);
			scene.look(0);
			cow.discard();
			BlockPos stone = scene.put(scene.user.blockPosition().offset(0, 1, 5), Blocks.STONE.defaultBlockState());
			ActionTarget block = new ActionTarget(stone, Direction.NORTH);
			scene.keeps("A task's hold on a block", new AABB(stone), 10 * scene.size.reach(),
					() -> strings.keepsTaskTarget(scene.stand, block));
			scene.refusesPast("barrier", block, new AABB(stone), 10 * scene.size.reach(), TOO_FAR);
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void boyIIManAndMrPresidentReachByTheUsersSize(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		for (Size size : SIZES) {
			withStandless(helper, ModStands.BOY_II_MAN.get(), size, (user, cow) -> {
				for (double off : new double[] { -EDGE, EDGE }) {
					cow.setPos(user.position().add(0, 0, 8 * size.reach() + off));
					Object refusal = invoke(null, BoyIIManMatches.class, "challengeRefusal",
							new Class<?>[] { ServerSavedData.class, ServerPlayer.class, LivingEntity.class },
							ServerSavedData.get(helper.getLevel().getServer()), user, cow);
					if ("too_far".equals(refusal) != off > 0) {
						wrong.add("size " + size.body() + ": a challenge " + off + " blocks from the end of its range: " + refusal);
					}
				}
				// a small user keeps vanilla's 3 blocks
				StandPower power = StandPower.get(user);
				for (double off : new double[] { -EDGE, EDGE }) {
					cow.setPos(user.position().add(0, user.getEyeHeight() - COW_HALF_HEIGHT,
							3 * Math.max(1, size.reach()) + off + COW_HALF_WIDTH));
					aimAt(user, cow);
					String answer = answer(power.getAbility("rps_challenge").checkSpecificConditions(power));
					if (!(off < 0 ? "accepted" : "none").equals(answer)) {
						wrong.add("size " + size.body() + ": a challenge " + off + " blocks from the end of its aim: " + answer);
					}
				}
			});
			withStandless(helper, ModStands.MR_PRESIDENT.get(), size, (user, cow) -> {
				StandPower power = StandPower.get(user);
				power.setStamina(power.getMaxStamina());
				// Creative's reach, as Survival's ends before the kidnap's own range
				user.getAttribute(Attributes.ENTITY_INTERACTION_RANGE).setBaseValue(5);
				for (double off : new double[] { -EDGE, EDGE }) {
					cow.setPos(user.position().add(0, 0, 4 * size.reach() + off));
					aimAt(user, cow);
					String answer = answer(power.getAbility("mr_president_kidnap").checkSpecificConditions(power));
					if (!(off < 0 ? "accepted" : TOO_FAR).equals(answer)) {
						wrong.add("size " + size.body() + ": a kidnap " + off + " blocks from the end of its range: " + answer);
					}
				}
			});
		}
		report(helper, wrong);
	}

	// where the client picked nothing: the 5 blocks of a Stand that is out; steered, its own 2.5 or a big user's longer pick
	@GameTest(template = "empty", batch = BATCH)
	public static void aSummonedBoyIIManChallengesWithItsOwnAim(GameTestHelper helper) {
		atEverySize(helper, "boy_ii_man", scene -> {
			double reach = scene.size.reach();
			Supplier<String> challenge = () -> answer(scene.ability("rps_challenge").checkSpecificConditions(scene.power));
			scene.aim(ActionTarget.EMPTY);
			scene.standAttribute(ModEntityAttributes.STAND_PRECISION, 0);
			scene.stand.setPos(scene.user.position().add(8, 0, 0));
			Cow cow = scene.cow(scene.user.position());
			for (double off : new double[] { EDGE, -EDGE }) {
				scene.ahead(cow, 5 * reach + off);
				scene.check((off < 0 ? "accepted" : "none").equals(challenge.get()),
						"The challenge " + off + " blocks from the end of the Stand's aim: " + challenge.get());
			}
			scene.stand.setManuallyControlled(true);
			scene.check("none".equals(challenge.get()), "A steered Stand challenged the cow before its user: " + challenge.get());
			for (double off : new double[] { EDGE, -EDGE }) {
				scene.ahead(scene.stand, cow, (reach > 1 ? 3 : 2.5) * reach + off);
				scene.check((off < 0 ? "accepted" : "none").equals(challenge.get()),
						"The challenge " + off + " blocks from the end of the steered Stand's aim: " + challenge.get());
			}
			scene.stand.setManuallyControlled(false);
		});
	}

	// the crosshair on the cow and what a client sends of it: vanilla's pick, which knows nothing of the user's size
	private static void aimAt(Player user, Cow cow) {
		user.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter());
		LivingComponentAction.getComponent(user).entityAim.setTarget(
				user.canInteractWithEntity(cow, 0) ? new ActionTarget(cow) : ActionTarget.EMPTY);
	}

	private interface UserAndTarget {
		void check(FakePlayer user, Cow target);
	}

	private static void withStandless(GameTestHelper helper, StandType type, Size size, UserAndTarget check) {
		ServerLevel level = helper.getLevel();
		FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "StandSkillSize"));
		Cow cow = EntityType.COW.create(level);
		try {
			Vec3 pos = helper.absoluteVec(new Vec3(2.5, 72, 2.5));
			user.setNoGravity(true);
			user.moveTo(pos.x, pos.y, pos.z, 0, 0);
			helper.assertTrue(level.addFreshEntity(user), "Could not add the user of " + type.getId());
			helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(user), new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant " + type.getId());
			user.getAttribute(Attributes.SCALE).setBaseValue(size.body());
			user.refreshDimensions();
			cow.setNoAi(true);
			cow.setNoGravity(true);
			cow.setPos(pos.add(0, 0, 2));
			helper.assertTrue(level.addFreshEntity(cow), "Could not add the target of " + type.getId());
			check.check(user, cow);
		}
		finally {
			cow.discard();
			user.discard();
		}
	}

	private static void atEverySize(GameTestHelper helper, String stand, Consumer<Sized> test) {
		List<String> wrong = new ArrayList<>();
		for (Size size : SIZES) {
			StandTaskTargetOffsetGameTests.withStand(helper, stand, scene -> {
				Sized sized = new Sized(scene, size, wrong);
				try {
					test.accept(sized);
				}
				finally {
					sized.close();
				}
			});
		}
		report(helper, wrong);
	}

	private static void report(GameTestHelper helper, List<String> wrong) {
		helper.assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + String.join("; ", wrong));
		helper.succeed();
	}

	// the last part of the message key a press is refused with
	private static String answer(ConditionCheck check) {
		if (check.isPositive()) {
			return "accepted";
		}
		if (check.getWarning() == null) {
			return "none";
		}
		String key = check.getWarning().getContents() instanceof TranslatableContents contents ? contents.getKey() : "";
		return key.substring(key.lastIndexOf('.') + 1);
	}

	private static Object invoke(Object on, Class<?> type, String name, Class<?>[] parameters, Object... arguments) {
		for (Class<?> owner = type; owner != null; owner = owner.getSuperclass()) {
			try {
				Method method = owner.getDeclaredMethod(name, parameters);
				method.setAccessible(true);
				return method.invoke(on, arguments);
			}
			catch (NoSuchMethodException e) {
				// declared further up
			}
			catch (InvocationTargetException e) {
				throw new IllegalStateException(name + " failed", e.getCause());
			}
			catch (IllegalAccessException e) {
				throw new IllegalStateException("setup: " + name + " cannot be called", e);
			}
		}
		throw new IllegalStateException("setup: " + type + " has no " + name);
	}

	private interface Kept {
		boolean now();
	}

	private static final class Sized {
		final ServerLevel level;
		final Player user;
		final StandPower power;
		final StandEntity stand;
		final Size size;
		private final StandTaskTargetOffsetGameTests.Scene scene;
		private final List<String> wrong;
		private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

		Sized(StandTaskTargetOffsetGameTests.Scene scene, Size size, List<String> wrong) {
			this.scene = scene;
			this.size = size;
			this.wrong = wrong;
			level = scene.helper().getLevel();
			user = scene.user();
			power = scene.power();
			stand = scene.stand();
			// far above whatever else lives near the test's own cell
			user.setPos(user.position().add(0, 60, 0));
			power.skipProgression();
			user.getAttribute(Attributes.SCALE).setBaseValue(size.body());
			user.refreshDimensions();
			power.setStamina(power.getMaxStamina());
			stand.setPos(user.position());
			// a lock counted in this tick would hold back the first tick of the action
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			stand.tick();
			look(0);
			near(user.getBbHeight(), 1.8 * size.body(), "Body height");
		}

		void close() {
			endAction();
			clearBlocks();
			level.getEntities((Entity) null, new AABB(user.position(), user.position()).inflate(40, 10, 40).expandTowards(0, 200, 0),
					entity -> !(entity instanceof Player) && entity != stand).forEach(Entity::discard);
		}

		void look(float pitch) {
			for (LivingEntity body : List.of(user, stand)) {
				body.setYRot(0);
				body.setYHeadRot(0);
				body.setYBodyRot(0);
				body.setXRot(pitch);
				body.yRotO = 0;
				body.xRotO = pitch;
			}
		}

		void aim(ActionTarget target) {
			LivingComponentAction.getComponent(user).entityAim.setTarget(target);
			LivingComponentAction.getComponent(stand).entityAim.setTarget(target);
		}

		// the entity on the user's line of sight, its near side so far from the user's eyes
		<T extends Entity> T ahead(T entity, double distance) {
			return ahead(user, entity, distance);
		}

		<T extends Entity> T ahead(LivingEntity aiming, T entity, double distance) {
			Vec3 eyes = aiming.getEyePosition();
			entity.setPos(eyes.x, eyes.y - entity.getBbHeight() / 2, eyes.z + distance + entity.getBbWidth() / 2);
			return entity;
		}

		void aimAssist(boolean on) {
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAimAssist = on;
		}

		void standAttribute(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
			user.getAttribute(attribute).setBaseValue(value);
			StandEntity.updateStandStatAttributes(stand, user);
		}

		Ability ability(String name) {
			Ability ability = power.getAbility(name);
			scene.helper().assertTrue(ability != null, "Missing registered " + name);
			return ability;
		}

		// the action as its press sets it on the Stand
		EntityActionInstance begin(String name) {
			power.setStamina(power.getMaxStamina());
			EntityActionInstance action = ((EntityActionAbility) ability(name)).initActionOnAbilityUse(level, user, stand, null);
			LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);
			scene.helper().assertTrue(stand.getCurStandAction() == action, "setup: the " + name + " is not the Stand's action");
			return action;
		}

		EntityActionInstance perform(String name) {
			EntityActionInstance action = begin(name);
			for (int tick = 0; tick < 60 && action.getPhase() != ActionPhase.PERFORM && !action.isOver(); tick++) {
				tick(1);
			}
			scene.helper().assertTrue(action.getPhase() == ActionPhase.PERFORM, "setup: the " + name + " is in " + action.getPhase());
			return action;
		}

		void tick(int ticks) {
			for (int tick = 0; tick < ticks; tick++) {
				LivingComponentAction.getComponent(stand).tick();
			}
		}

		void endAction() {
			LivingComponentAction.getComponent(stand).setAction(null, user, SyncType.NO_SYNC);
			stand.setDeltaMovement(Vec3.ZERO);
		}

		<T extends Entity> List<T> owned(Class<T> type) {
			return level.getEntitiesOfClass(type, user.getBoundingBox().inflate(24), Entity::isAlive);
		}

		// the parts of its body the action sends out as it starts to perform
		<T extends Entity> List<T> parts(Class<T> type) {
			List<T> parts = owned(type);
			for (int tick = 0; tick < 3 && parts.isEmpty(); tick++) {
				tick(1);
				parts = owned(type);
			}
			scene.helper().assertTrue(!parts.isEmpty(), "setup: no " + type.getSimpleName());
			return parts;
		}

		// how far the part goes from where it starts, against the natural size's, which is measured first
		void reaches(OwnerBoundProjectileEntity part, double factor, int ticks, double[] natural, String what) {
			near(part.getSpeedFactor() / (stand.getAttackSpeed() / 8), factor, what + "'s speed");
			double farthest = 0;
			for (int tick = 0; tick < ticks && part.isAlive(); tick++) {
				part.tick();
				farthest = Math.max(farthest, part.position().distanceTo(part.getOriginPoint(1)));
			}
			if (size.body() == 1) {
				natural[0] = farthest;
			}
			check(natural[0] > 1, what + " went only " + natural[0] + " blocks at the natural size");
			near(farthest, natural[0] * factor, 0.02 * factor, what + "'s length");
			owned(part.getClass()).forEach(Entity::discard);
		}

		// the Stand before the target, the box entered so far from its eyes as a skill's range measures it
		void standAt(double distance, AABB target) {
			double near = 0;
			double far = 60;
			for (int step = 0; step < 50; step++) {
				double middle = (near + far) / 2;
				stand.setPos(user.getX(), user.getY(), target.minZ - middle);
				if (ActionTargetRange.getDistance(stand, target) < distance) {
					near = middle;
				}
				else {
					far = middle;
				}
			}
			stand.setPos(user.getX(), user.getY(), target.minZ - near);
		}

		void refusesPast(String name, ActionTarget target, AABB box, double range, String refusal) {
			aim(target);
			for (double off : new double[] { -EDGE, EDGE }) {
				standAt(range + off, box);
				power.setStamina(power.getMaxStamina());
				String answer = answer(ability(name).checkSpecificConditions(power));
				check(refusal.equals(answer) == off > 0, name + " at " + target.getType() + " " + (range + off) + " blocks away: " + answer);
			}
		}

		void keeps(String what, AABB box, double range, Kept kept) {
			for (double off : new double[] { -EDGE, EDGE }) {
				standAt(range + off, box);
				boolean now = kept.now();
				check(now == off < 0, what + " " + (range + off) + " blocks away: " + now);
			}
		}

		ActionTarget lifeformSource() {
			return (ActionTarget) call(null, GoldExperienceCreateLifeformAbility.class, "findLifeformTarget",
					new Class<?>[] { Level.class, LivingEntity.class, StandPower.class }, level, user, power);
		}

		Object call(Object on, Class<?> type, String name, Class<?>[] parameters, Object... arguments) {
			return invoke(on, type, name, parameters, arguments);
		}

		Object field(Object on, Class<?> type, String name) {
			try {
				var field = type.getDeclaredField(name);
				field.setAccessible(true);
				return field.get(on);
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException("setup: cannot read " + name, e);
			}
		}

		// what the shot takes from a cow in its way
		double lossTo(DamagingEntity shot) {
			Vec3 way = shot.getDeltaMovement().normalize();
			Cow cow = cow(shot.position().add(way.scale(3)).subtract(0, COW_HALF_HEIGHT, 0));
			for (int tick = 0; tick < 20 && shot.isAlive() && cow.getHealth() == cow.getMaxHealth(); tick++) {
				shot.tick();
			}
			double loss = cow.getMaxHealth() - cow.getHealth();
			cow.discard();
			return loss;
		}

		Cow cow(Vec3 feet) {
			return mob(EntityType.COW, feet);
		}

		<T extends Mob> T mob(EntityType<T> type, Vec3 feet) {
			T mob = type.create(level);
			mob.setNoAi(true);
			mob.setNoGravity(true);
			mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
			mob.setHealth(1000);
			mob.moveTo(feet.x, feet.y, feet.z, 0, 0);
			add(mob);
			return mob;
		}

		void add(Entity entity) {
			scene.helper().assertTrue(level.addFreshEntity(entity), "Could not add " + entity);
			scene.spawned().add(entity);
		}

		BlockPos put(BlockPos pos, BlockState state) {
			blocks.putIfAbsent(pos, level.getBlockState(pos));
			level.setBlockAndUpdate(pos, state);
			return pos;
		}

		void clearBlocks() {
			blocks.forEach(level::setBlockAndUpdate);
			blocks.clear();
		}

		void near(double actual, double expected, String what) {
			near(actual, expected, 1.0E-3, what);
		}

		void near(double actual, double expected, double tolerance, String what) {
			check(Math.abs(actual - expected) <= tolerance, what + " expected " + expected + ", got " + actual);
		}

		void check(boolean right, String what) {
			if (!right) {
				wrong.add("size " + size.body() + ": " + what);
			}
		}
	}
}
