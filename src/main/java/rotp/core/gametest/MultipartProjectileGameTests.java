package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.powers.pillarman.PillarmanDivineSandstormEntity;
import rotp.core.impl.stands.silverchariot.SCRapierEntity;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MultipartProjectileGameTests {
	private static final String BATCH = "multipart_projectile";

	private MultipartProjectileGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void projectileCrossesDragonPartsOnce(GameTestHelper helper) {
		scene(helper, s -> {
			var dragon = s.dragon();
			var tail = dragon.getSubEntities()[3];
			tail.setPos(dragon.head.position().add(0, 0, 1));
			var shot = s.add(new ObservedRapier(s.user), s.center.add(0, 0, -1));
			shot.shoot(0, 0, 1, 0.5F, 0);
			Vec3 entry = dragon.head.getBoundingBox().inflate(0.3F * shot.getSizeScale())
					.clip(shot.position(), s.center).orElseThrow();
			shot.tick();
			helper.assertTrue(shot.hit != null && shot.hit.getEntity() == dragon.head
					&& shot.hit.getLocation().distanceToSqr(entry) < 1.0E-10,
					"The rapier missed the head's entry face");
			for (int i = 0; i < 6; i++) shot.tick();
			helper.assertTrue(shot.isAlive() && shot.getZ() > tail.getBoundingBox().maxZ + 0.3F,
					"The rapier did not fly out through the overlapping tail");
			helper.assertTrue(dragon.hits == 1 && dragon.last == dragon.head,
					"Crossing two touching parts hit the same dragon " + dragon.hits + " times");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void launchedRapierRestsInsideDragonPart(GameTestHelper helper) {
		scene(helper, s -> {
			var power = PowerClass.STAND.attachGet(s.user);
			var type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("silver_chariot"));
			try {
				helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED, "Could not grant Silver Chariot");
				helper.assertTrue(type.summon(s.user, power), "Could not summon Silver Chariot");
				var stand = power.getSummonedStandEntity();
				power.setResolveLevel(power.getMaxResolveLevel());
				power.getCurTypeData()._setSkillUnlocked("rapier_launch", true, false);
				var launch = ((EntityActionType) power.getAbility("rapier_launch"))
						.initActionOnAbilityUse(helper.getLevel(), s.user, stand, null);
				var slot = LivingComponentAction.getComponent(stand);
				slot.setAction(launch, s.user, SyncType.NO_SYNC);
				launch.actionPerformStart();
				slot.setAction(null, SyncType.NO_SYNC);
				var shot = helper.getLevel().getEntitiesOfClass(SCRapierEntity.class,
						s.user.getBoundingBox().inflate(4), entity -> entity.getOwner() == stand)
						.stream().findFirst().orElseThrow();
				s.actors.add(shot);
				var dragon = s.dragon();
				Vec3 stop = shot.position().add(shot.getDeltaMovement());
				dragon.head.setPos(stop.subtract(0, dragon.head.getBbHeight() / 2, 0));
				shot.tick();
				helper.assertTrue(dragon.hits == 1 && dragon.last == dragon.head
						&& dragon.head.getBoundingBox().contains(shot.position()), "The launched rapier missed the head");
				shot.setDeltaMovement(Vec3.ZERO);
				for (int i = 0; i < 5; i++) shot.tick();
				helper.assertTrue(shot.isAlive() && dragon.head.getBoundingBox().contains(shot.position())
						&& dragon.hits == 1, "A resting rapier struck the dragon " + dragon.hits + " times");
			}
			finally {
				if (power.isSummoned()) type.forceUnsummon(s.user, power);
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void divineSandstormReentersDragonPart(GameTestHelper helper) {
		scene(helper, s -> {
			var dragon = s.dragon();
			var storm = s.sandstorm(s.center);
			storm.setDeltaMovement(0, 0, 0.5);
			float before = dragon.getHealth();
			storm.tick();
			float first = dragon.getHealth();
			helper.assertTrue(dragon.hits == 1 && dragon.last == dragon.head && first < before,
					"A sandstorm starting inside the head must hit it once");
			storm.tick();
			storm.tick();
			helper.assertTrue(dragon.hits == 1 && dragon.getHealth() == first,
					"The sandstorm dealt repeated damage before exiting");
			storm.setDeltaMovement(0, 0, -1.5);
			storm.tick();
			helper.assertTrue(storm.isAlive() && dragon.hits == 2 && dragon.getHealth() < first,
					"The sandstorm could not hit the head after exiting and reentering");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void overlappingDragonDoesNotHideBlock(GameTestHelper helper) {
		scene(helper, s -> {
			var dragon = s.dragon();
			var storm = s.sandstorm(s.center.add(0, 0, -1));
			storm.setDeltaMovement(0, 0, 1);
			BlockPos wall = BlockPos.containing(s.center).south();
			var level = helper.getLevel();
			var saved = level.getBlockState(wall);
			try {
				level.setBlock(wall, Blocks.BEDROCK.defaultBlockState(), 2);
				storm.tick();
				helper.assertTrue(storm.isAlive() && dragon.hits == 1, "The storm missed the dragon before the wall");
				storm.tick();
				helper.assertTrue(storm.isRemoved() && dragon.hits == 1,
						"The overlapping head hid the wall from the next projectile step");
			}
			finally {
				level.setBlock(wall, saved, 2);
			}
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void projectileRaySkipsOrdinaryStart(GameTestHelper helper) {
		scene(helper, s -> {
			var cow = s.add(EntityType.COW.create(helper.getLevel()), s.center);
			Vec3 from = cow.getBoundingBox().getCenter();
			Vec3 end = from.add(0, 0, 2);
			Vec3 outside = from.add(0, 0, -2);
			AABB search = new AABB(outside, end).inflate(1);
			helper.assertTrue(TargetContacts.projectileRay(helper.getLevel(), s.user, outside, end,
					search, 0.3F, (contact, body) -> body == cow).isPresent(), "The entry ray missed the cow");
			helper.assertTrue(TargetContacts.projectileRay(helper.getLevel(), s.user, from, end,
					search, 0.3F, (contact, body) -> body == cow).isEmpty(), "A cow surrounding the muzzle intercepted the shot");
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void ordinaryProjectileUsesEntityPosition(GameTestHelper helper) {
		scene(helper, s -> {
			var cow = s.add(EntityType.COW.create(helper.getLevel()), s.center);
			var shot = s.add(new ObservedRapier(s.user), cow.getBoundingBox().getCenter().add(0, 0, -2));
			Vec3 target = cow.position();
			shot.shoot(0, 0, 1, 2, 0);
			shot.tick();
			helper.assertTrue(shot.hit != null && shot.hit.getEntity() == cow && shot.hit.getLocation().equals(target),
					"Ordinary projectile callbacks must receive the cow's position, got "
							+ (shot.hit == null ? "no hit" : shot.hit.getLocation()));
		});
	}

	private static void scene(GameTestHelper helper, Consumer<Scene> test) {
		Vec3 center = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
		new GameTestChunkTickets(helper).hold(center.add(-12, 0, -12), center.add(12, 0, 12));
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var scene = new Scene(helper, center, user, new ArrayList<>());
		try {
			scene.add(user, center.add(0, 0, -5));
			test.accept(scene);
		}
		finally {
			for (Entity actor : scene.actors.reversed()) actor.discard();
		}
		helper.succeed();
	}

	private record Scene(GameTestHelper helper, Vec3 center, Player user, List<Entity> actors) {
		<T extends Entity> T add(T entity, Vec3 point) {
			entity.setPos(point);
			actors.add(entity);
			helper.assertTrue(helper.getLevel().addFreshEntity(entity), "Could not spawn " + entity);
			return entity;
		}

		ObservedDragon dragon() {
			var dragon = add(new ObservedDragon(helper.getLevel()), center.add(0, 0, 10));
			for (var part : dragon.getSubEntities()) part.setPos(dragon.position());
			dragon.head.setPos(center.subtract(0, dragon.head.getBbHeight() / 2, 0));
			return dragon;
		}

		PillarmanDivineSandstormEntity sandstorm(Vec3 start) {
			return add(new PillarmanDivineSandstormEntity(helper.getLevel(), user, 0)
					.setRadius(1).setDuration(40).setDamage(5), start);
		}
	}

	private static final class ObservedRapier extends SCRapierEntity {
		private EntityHitResult hit;

		ObservedRapier(Player user) {
			super(user, user.level());
		}

		@Override
		protected void onHitEntity(EntityHitResult hit) {
			this.hit = hit;
			super.onHitEntity(hit);
		}
	}

	// Count the actual part calls even when the dragon's damage rules reject a hit.
	private static final class ObservedDragon extends EnderDragon {
		private int hits;
		private EnderDragonPart last;

		ObservedDragon(Level level) {
			super(EntityType.ENDER_DRAGON, level);
		}

		@Override
		public boolean hurt(EnderDragonPart part, DamageSource source, float damage) {
			hits++;
			last = part;
			return super.hurt(part, source, damage);
		}
	}
}
