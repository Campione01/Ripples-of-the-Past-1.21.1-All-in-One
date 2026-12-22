package rotp.core.gametest;

import java.util.List;
import java.util.function.BiPredicate;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MultipartStandGameTests {
	private static final String BATCH = "multipart_stand";
	private static final String STAR_PLATINUM = "star_platinum";
	private static final String BOY_II_MAN = "boy_ii_man";

	private MultipartStandGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartPunchDragonHead(GameTestHelper helper) {
		strike(helper, STAR_PLATINUM, "punch", true, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartPunchDragonTail(GameTestHelper helper) {
		strike(helper, STAR_PLATINUM, "punch", false, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartPlainPunchDragonHead(GameTestHelper helper) {
		strike(helper, BOY_II_MAN, "punch", true, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartPlainPunchDragonTail(GameTestHelper helper) {
		strike(helper, BOY_II_MAN, "punch", false, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartDirectionalBarrageHead(GameTestHelper helper) {
		strike(helper, STAR_PLATINUM, "barrage", true, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartDirectionalBarrageTail(GameTestHelper helper) {
		strike(helper, STAR_PLATINUM, "barrage", false, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartRejectedPunch(GameTestHelper helper) {
		strike(helper, STAR_PLATINUM, "punch", true, true);
	}

	private static Vec3 origin(GameTestHelper helper) {
		Vec3 feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
		new GameTestChunkTickets(helper).hold(feet.add(-14, 0, -14), feet.add(14, 0, 14));
		return feet;
	}

	private static void strike(GameTestHelper helper, String standId, String abilityName, boolean head, boolean refuse) {
		boolean barrage = "barrage".equals(abilityName);
		var level = helper.getLevel();
		Vec3 feet = origin(helper);
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var power = PowerClass.STAND.attachGet(user);
		var type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(standId));
		var zombie = EntityType.ZOMBIE.create(level);
		var dragon = new ObservedDragon(level, refuse);
		try {
			user.moveTo(feet.x, feet.y, feet.z, 0, 0);
			user.setYHeadRot(0);
			helper.assertTrue(level.addFreshEntity(user), "Could not add the Stand user");
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant " + standId);
			power.setResolveLevel(4);
			helper.assertTrue(type.summon(user, power), "Could not summon " + standId);
			var stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			stand.moveTo(feet.x, feet.y, feet.z + 1.1, 0, 0);
			stand.setYHeadRot(0);
			power.setStamina(power.getMaxStamina());
			var slot = LivingComponentAction.getComponent(stand);
			var selected = power.getAbility(abilityName);
			if (BOY_II_MAN.equals(standId)) {
				helper.assertTrue(selected instanceof StandEntityPunchAbility punch && !punch.usesDetachedLightCounterKnockback(),
						standId + " must exercise the plain punch branch");
			}
			var ability = (EntityActionType) selected;

			zombie.setPos(feet.add(0, 0, 3));
			helper.assertTrue(level.addFreshEntity(zombie), "Could not add zombie control");
			var action = ability.initActionOnAbilityUse(level, user, stand, null);
			slot.setAction(action, user, SyncType.NO_SYNC);
			if (barrage) {
				helper.assertTrue(StandEntityBarrageAbility.isDirectionalBarrage(stand, action), "Expected directional barrage");
			}
			float control = zombie.getHealth();
			for (int tick = 0; tick < 12 && zombie.getHealth() == control; tick++) {
				stand.tickCount++;
				slot.tick();
				power.tick();
			}
			helper.assertTrue(zombie.getHealth() < control, standId + " missed the zombie control");
			zombie.discard();
			if (!barrage) {
				slot.setAction(null, user, SyncType.NO_SYNC);
			}

			dragon.spawn(helper, feet);
			EnderDragonPart part = head ? dragon.head : dragon.getSubEntities()[3];
			part.setPos(user.getEyePosition().add(0, -0.5, 3));
			if (BOY_II_MAN.equals(standId)) {
				// An empty client pick lets Boy II Man's longer reach lock a distant limb at press time.
				var buf = new FriendlyByteBuf(Unpooled.buffer());
				try {
					var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
					codec.encode(buf, new ActionTarget(part));
					LivingComponentAction.getComponent(user).setUserAimFromClient(codec.decode(buf));
				}
				finally {
					buf.release();
				}
			}
			if (!barrage) {
				action = ability.initActionOnAbilityUse(level, user, stand, null);
				slot.setAction(action, user, SyncType.NO_SYNC);
			}
			// Keep the very same directional barrage running as its target changes.
			ActionTarget pick = barrage ? StandEntityBarrageAbility.clipDirectionalBarrageTarget(stand, action, 1.0F)
					: StandEntityPunchAbility.getFreshPunchTarget(stand, ActionTarget.EMPTY, true,
							StandEntityPunchAbility.CrosshairRule.BLOCK_OR_ENTITY);
			helper.assertTrue(pick.getEntity() == part && pick.getMainEntity() == dragon,
					"Lost dragon " + part.name + " under the crosshair, picked " + pick.getEntity());
			float before = dragon.getHealth();
			for (int tick = 0; tick < 12 && dragon.partCalls == 0 && dragon.ownerCalls == 0; tick++) {
				stand.tickCount++;
				slot.tick();
				power.tick();
			}
			helper.assertTrue(dragon.partCalls == 1 && dragon.lastPart == part && dragon.ownerCalls == 0,
					"Expected one hit on " + part.name + ", got " + dragon.partCalls + " part and "
							+ dragon.ownerCalls + " direct owner calls, last part " + dragon.lastPart);
			float lost = before - dragon.getHealth();
			helper.assertTrue(refuse ? lost == 0 : lost > 0, "Unexpected dragon health loss " + lost);
			slot.setAction(null, user, SyncType.NO_SYNC);
		}
		finally {
			dragon.discard();
			zombie.discard();
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartNearestPartPerOwner(GameTestHelper helper) {
		Vec3 feet = origin(helper);
		var level = helper.getLevel();
		var dragon = new ObservedDragon(level, false);
		try {
			dragon.spawn(helper, feet);
			EnderDragonPart tail = dragon.getSubEntities()[3];
			dragon.head.setPos(feet.add(0, 0, 4));
			tail.setPos(feet.add(0, 0, 2));
			AABB volume = new AABB(feet.add(-1, 0, 0), feet.add(1, 1, 5));
			// Resolve the new public query at runtime so the same regression compiles on the old core.
			var query = Class.forName("rotp.core.api.entity.TargetContacts").getMethod("partContacts",
					Level.class, AABB.class, Vec3.class, BiPredicate.class);
			BiPredicate<Entity, Entity> allowed = (a, b) -> a == dragon || b == dragon;
			List<?> contacts = (List<?>) query.invoke(null, level, volume, feet, allowed);
			helper.assertTrue(contacts.size() == 1, "Two overlapping parts must produce one contact, got " + contacts);
			Object hit = contacts.getFirst();
			helper.assertTrue(hit.getClass().getMethod("contact").invoke(hit) == tail
					&& hit.getClass().getMethod("owner").invoke(hit) == dragon, "Expected the nearer tail, got " + hit);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Could not query overlapping dragon parts", e);
		}
		finally {
			dragon.discard();
		}
		helper.succeed();
	}

	// A direct hit on the dragon normally delegates to its body. Count both entries to detect a retry even if
	// damage immunity would hide the second call. The parts themselves are the dragon's vanilla instances.
	private static final class ObservedDragon extends EnderDragon {
		private final boolean refuse;
		private int ownerCalls;
		private int partCalls;
		private EnderDragonPart lastPart;

		ObservedDragon(Level level, boolean refuse) {
			super(EntityType.ENDER_DRAGON, level);
			this.refuse = refuse;
		}

		void spawn(GameTestHelper helper, Vec3 feet) {
			setPos(feet.add(0, 0, 10));
			helper.assertTrue(level().addFreshEntity(this), "Could not add the dragon");
			for (EnderDragonPart part : getSubEntities()) {
				part.setPos(position());
			}
		}

		@Override
		public boolean hurt(EnderDragonPart part, DamageSource source, float damage) {
			partCalls++;
			lastPart = part;
			return !refuse && super.hurt(part, source, damage);
		}

		@Override
		public boolean hurt(DamageSource source, float amount) {
			ownerCalls++;
			return super.hurt(source, amount);
		}
	}
}
