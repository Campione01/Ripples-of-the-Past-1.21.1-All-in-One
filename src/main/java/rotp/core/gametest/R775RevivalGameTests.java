package rotp.core.gametest;

import java.util.UUID;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.entity.LivingRevivalBlocker;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.block.WoodenCoffinBlock;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;
import rotp.core.impl.stands.crazydiamond.CrazyDHealAbility.HealingAction;
import rotp.core.impl.stands.crazydiamond.CrazyDRevertEntityAndBlocksAbility.RevertStateAction;
import rotp.core.init.ModBlocks;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class R775RevivalGameTests {
	private R775RevivalGameTests() {}

	@GameTest(template = "empty", batch = "r775_rescue")
	public static void totemVetoLeavesBothHandsIntact(GameTestHelper helper) {
		for (boolean blocked : new boolean[] {false, true}) {
			Pig pig = victim(helper, blocked, LivingRevivalKind.LETHAL_DAMAGE_RESCUE);
			try {
				for (InteractionHand hand : InteractionHand.values()) {
					pig.setItemInHand(hand, new ItemStack(Items.TOTEM_OF_UNDYING));
				}
				pig.hurt(pig.damageSources().generic(), 100);
				helper.assertTrue(blocked ? pig.isDeadOrDying() : pig.getHealth() == 1 && pig.hasEffect(MobEffects.REGENERATION),
						"Unexpected totem outcome, blocked=" + blocked);
				helper.assertTrue(pig.getMainHandItem().is(Items.TOTEM_OF_UNDYING) == blocked
						&& pig.getOffhandItem().is(Items.TOTEM_OF_UNDYING), "Wrong totem consumption");
			}
			finally {
				pig.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "r775_rescue")
	public static void cheatDeathVetoLeavesTheEffectUnspent(GameTestHelper helper) {
		for (boolean blocked : new boolean[] {false, true}) {
			Pig pig = victim(helper, blocked, LivingRevivalKind.HAMON_CHEAT_DEATH);
			try {
				pig.addEffect(new MobEffectInstance(ModStatusEffects.CHEAT_DEATH, 100));
				pig.kill();
				helper.assertTrue(blocked ? pig.isDeadOrDying() && pig.hasEffect(ModStatusEffects.CHEAT_DEATH)
						: pig.getHealth() == pig.getMaxHealth() / 2 && pig.hasEffect(MobEffects.INVISIBILITY)
								&& !pig.hasEffect(ModStatusEffects.CHEAT_DEATH), "Unexpected Cheat Death outcome, blocked=" + blocked);
			}
			finally {
				pig.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "r775_rescue")
	public static void angeloRockVetoCoversPendingAndFormingRock(GameTestHelper helper) {
		EmptyStaminaBarScene scene = new EmptyStaminaBarScene(helper);
		try {
			scene.start("crazy_diamond", 0, 4);
			for (boolean pending : new boolean[] {false, true}) {
				for (boolean blocked : new boolean[] {false, true}) {
					Pig pig = victim(helper, blocked, LivingRevivalKind.LETHAL_DAMAGE_RESCUE);
					AngeloRockEntity rock = null;
					try {
						if (pending) {
							scene.power.userStandEffects.getOrCreateEffect(ModStandAbilities.EFFECT_CD_PUNCH_ANGELO_ROCK.get(), pig);
						}
						else {
							rock = AngeloRockEntity.turnIntoRock(scene.level, pig, pig.position(), 0);
						}
						pig.kill();
						helper.assertTrue(blocked ? pig.isDeadOrDying() : pig.getHealth() == 0.0001F,
								"Unexpected rock rescue, pending=" + pending + ", blocked=" + blocked);
					}
					finally {
						if (rock != null) rock.discard();
						pig.discard();
					}
				}
			}
		}
		finally {
			scene.close();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "r775_vessels")
	public static void vesselVetoPrecedesLethalHandler(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		var blocked = scene.player(1.5, 2, 1.5);
		var allowed = scene.player(3.5, 2, 1.5);
		R775RevivalFixtures.block(blocked, LivingRevivalKind.LETHAL_DAMAGE_RESCUE);
		try (var registration = PlayerVessels.registerLethalHitHandler(JojoMod.resLoc("test/r775_vessel"), (player, source) -> {
			if (player != allowed && player != blocked) return false;
			player.setHealth(1);
			return true;
		})) {
			allowed.kill();
			blocked.kill();
			helper.assertTrue(allowed.getHealth() == 1 && blocked.isDeadOrDying(), "Vessel rescue ignored the victim's veto");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "r775_rescue")
	public static void diamondVetoProtectsDeathProgressAndZeroTick(GameTestHelper helper) {
		EmptyStaminaBarScene scene = new EmptyStaminaBarScene(helper);
		try {
			scene.start("crazy_diamond", 0, 4, "heal", "revert_state");
			var heal = new HealingAction((EntityActionType) scene.power.getAbility("heal"));
			var revert = new RevertStateAction((EntityActionType) scene.power.getAbility("revert_state"));
			for (HealingAction action : new HealingAction[] {heal, revert}) {
				for (boolean blocked : new boolean[] {false, true}) {
					Pig pig = victim(helper, blocked, LivingRevivalKind.CRAZY_DIAMOND_RESTORE);
					try {
						for (int time : new int[] {0, 2}) {
							pig.setHealth(0);
							pig.deathTime = time;
							var result = action.restoreTarget(new ActionTarget(pig), scene.stand);
							helper.assertTrue(blocked ? pig.isDeadOrDying() && pig.deathTime == time && !result.synched.isHealing
									: pig.isAlive() && pig.deathTime == 0 && result.synched.isHealing,
									"Unexpected Diamond restore, deathTime=" + time + ", blocked=" + blocked);
						}
					}
					finally {
						pig.discard();
					}
				}
			}
		}
		finally {
			scene.close();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "r775_coffin")
	public static void coffinVetoLetsOnlyALethalHitThrough(GameTestHelper helper) {
		BlockPos head = new BlockPos(1, 2, 1);
		BlockPos foot = head.south();
		var coffin = ModBlocks.WOODEN_COFFIN_OAK.values().iterator().next().get().defaultBlockState()
				.setValue(WoodenCoffinBlock.FACING, Direction.NORTH);
		var sleeper = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			helper.setBlock(head, coffin.setValue(BedBlock.PART, BedPart.HEAD));
			helper.setBlock(foot, coffin.setValue(BedBlock.PART, BedPart.FOOT));
			sleeper.setPos(Vec3.atCenterOf(helper.absolutePos(head)));
			helper.assertTrue(helper.getLevel().addFreshEntity(sleeper), "Could not create the sleeper");
			sleeper.startSleeping(helper.absolutePos(head));
			sleeper.kill();
			helper.assertTrue(sleeper.isAlive() && sleeper.isSleeping(), "The closed coffin lost its protection");
			R775RevivalFixtures.block(sleeper, LivingRevivalKind.LETHAL_DAMAGE_RESCUE);
			sleeper.hurt(sleeper.damageSources().magic(), 2);
			helper.assertTrue(sleeper.isSleeping() && sleeper.getHealth() == sleeper.getMaxHealth(), "Nonlethal protection changed");
			sleeper.kill();
			helper.assertTrue(sleeper.isDeadOrDying(), "The closed coffin still blocked generic_kill");
		}
		finally {
			if (sleeper.isSleeping()) sleeper.stopSleeping();
			sleeper.discard();
			helper.setBlock(head, Blocks.AIR);
			helper.setBlock(foot, Blocks.AIR);
		}
		helper.succeed();
	}

	private static Pig victim(GameTestHelper helper, boolean blocked, LivingRevivalKind kind) {
		Pig pig = helper.spawn(EntityType.PIG, new Vec3(1.5, 2, 1.5));
		if (blocked) R775RevivalFixtures.block(pig, kind);
		return pig;
	}

	private static final class RecordBlocker implements LivingRevivalBlocker {
		private static final UUID RECORD = UUID.randomUUID();

		static {
			LivingRevivalBlockers.register(JojoMod.resLoc("test/r775_record"), new RecordBlocker());
		}

		@Override
		public boolean isBlocked(LivingEntity entity, LivingRevivalKind kind) {
			return false;
		}

		@Override
		public boolean isBlocked(MinecraftServer server, UUID identity, EntityType<?> type, LivingRevivalKind kind) {
			return RECORD.equals(identity) && type == EntityType.WOLF && kind == LivingRevivalKind.OTHER;
		}
	}

	@GameTest(template = "empty", batch = "r775_rescue")
	public static void identityVetoWorksWithoutAnEntity(GameTestHelper helper) {
		helper.assertTrue(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_LIVING_REVIVAL_BLOCKERS_V1)
				&& RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_GOLD_EXPERIENCE_LIVING_HEAL_V1), "Missing hook feature");
		MinecraftServer server = helper.getLevel().getServer();
		helper.assertTrue(LivingRevivalBlockers.isBlocked(server, RecordBlocker.RECORD, EntityType.WOLF, LivingRevivalKind.OTHER)
				&& !LivingRevivalBlockers.isBlocked(server, UUID.randomUUID(), EntityType.WOLF, LivingRevivalKind.OTHER),
				"A death record must veto just its own identity");
		helper.succeed();
	}
}
