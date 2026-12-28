package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandAwakeningRolls;
import rotp.core.api.stand.StandVirusMobGiver;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.api.stand.StandVirusMobGivers;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandArrowShardItem;
import rotp.core.mechanics.standarrow.StandVirusEffect;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Either;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 StandArrowItem applied the Stand virus at level IV (StandVirusEffect.getEffectLevelToApply: 3 minus Virus
 * Inhibition). Every 10 ticks it dealt 1.5 + 2 * level (a tenth for a player with XP), and a mob given a Stand by the
 * virus survived with chance 1 - 0.15 * level (MobStandGiver). The bannedStands config kept Stands out of arrows,
 * random rolls and discs (JojoModConfig, StandDiscItem.use, StandType pools).
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandArrowVirusGameTests {
	private static final float EPS = 1.0E-3F;
	private static final int TURTLES = 24;
	private static final String BOSS_GIVER_TAG = "rotp_boss_arrow_virus_gametest";
	private static final String NO_EXTRA_DAMAGE_TAG = "rotp_arrow_virus_gametest_no_extra_damage";
	private static final String ROLL_COUNT = "BossArrowVirusGameTestRolls";
	private static final ResourceLocation BOSS_GIVER_OWNER = JojoMod.resLoc("boss_arrow_virus_gametest");

	static {
		StandVirusMobGivers.register(BOSS_GIVER_OWNER, new StandVirusMobGiver() {
			@Override
			public boolean matches(LivingEntity target) {
				return target.getTags().contains(BOSS_GIVER_TAG);
			}

			@Override
			public float survivalChance(StandVirusMobGiverContext context) {
				var data = context.target().getPersistentData();
				data.putInt(ROLL_COUNT, data.getInt(ROLL_COUNT) + 1);
				return context.target().getTags().contains("meteorite_guaranteed") ? 1.0F : 0.0F;
			}

			@Override
			public boolean giveStand(StandVirusMobGiverContext context) {
				return context.target().getTags().contains("meteorite_guaranteed")
						&& StandArrowItem.giveStand(context.target().level(), context.target(),
								rotp.core.init.power.ModStands.STAR_PLATINUM.get());
			}

			@Override
			public float stopHealth(StandVirusMobGiverContext context) {
				return 2.5F;
			}

			@Override
			public float extraDamage(StandVirusMobGiverContext context) {
				return context.target().getTags().contains(NO_EXTRA_DAMAGE_TAG) ? 0.0F : 10.0F;
			}
		});
	}

	private StandArrowVirusGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void arrowVirusIsLevelFourAndPlayerDamageScales(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			boolean pierced = StandArrowItem.onPiercedByArrow(player, new ItemStack(ModItems.STAND_ARROW.get()),
					helper.getLevel(), Optional.empty());
			MobEffectInstance virus = player.getEffect(ModStatusEffects.STAND_VIRUS);
			helper.assertTrue(pierced && virus != null && virus.getAmplifier() == 3,
					"1.16 arrows apply Stand virus IV (amplifier 3), got "
							+ (virus != null ? virus.getAmplifier() : "no effect"));

			player.experienceLevel = 0;
			player.setHealth(20.0F);
			tick(player, 10);
			helper.assertTrue(Math.abs(player.getHealth() - 12.5F) < EPS,
					"Without XP 1.16 dealt 1.5 + 2 * 3 = 7.5 per 10 ticks; health " + player.getHealth());

			player.experienceLevel = 5;
			player.setHealth(20.0F);
			tick(player, 10);
			helper.assertTrue(Math.abs(player.getHealth() - 19.25F) < EPS && player.experienceLevel == 4,
					"With XP 1.16 dealt a tenth (0.75) and took one level; health " + player.getHealth()
							+ ", level " + player.experienceLevel);
			helper.assertTrue(!PowerClass.STAND.attachGet(player).hasPower(),
					"Two virus ticks must not grant the Stand yet");
		}
		finally {
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void bossArrowVirusBaseDamageStopsAtOneHealth(GameTestHelper helper) {
		LivingEntity boss = createGiverMob(helper, EntityType.WARDEN, 8.0F);
		LivingEntity cow = createGiverMob(helper, EntityType.COW, 3.0F);
		try {
			pierceGiverMob(helper, cow);
			tick(cow, 10);
			helper.assertTrue(cow.isDeadOrDying(), "A failed Arrow virus roll still kills an ordinary mob");
			assertFailedGiverResolution(helper, cow);

			pierceGiverMob(helper, boss);
			tick(boss, 20);
			helper.assertTrue(Math.abs(boss.getHealth() - 1.0F) < EPS,
					"Base Arrow virus damage and failed resolution must leave the boss at 1 HP, got " + boss.getHealth());
			assertFailedGiverResolution(helper, boss);
		}
		finally {
			boss.discard();
			cow.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void bossArrowVirusExtraDamageStopsAtOneHealth(GameTestHelper helper) {
		LivingEntity boss = createGiverMob(helper, EntityType.WARDEN, 12.0F);
		try {
			pierceGiverMob(helper, boss);
			tick(boss, 10);
			helper.assertTrue(Math.abs(boss.getHealth() - 1.0F) < EPS,
					"Extra Arrow virus damage must leave the boss at 1 HP, got " + boss.getHealth());
			helper.assertTrue(boss.hasEffect(ModStatusEffects.STAND_VIRUS) && boss.getPersistentData().getInt(ROLL_COUNT) == 0,
					"The extra damage must reach the threshold before the next scheduled virus check resolves it");

			tick(boss, 20);
			helper.assertTrue(Math.abs(boss.getHealth() - 1.0F) < EPS, "The failed roll hurt the boss again");
			assertFailedGiverResolution(helper, boss);
		}
		finally {
			boss.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void bossArrowVirusExpiryResolvesWithoutLethalDamage(GameTestHelper helper) {
		LivingEntity boss = createGiverMob(helper, EntityType.WARDEN, 4.0F);
		try {
			pierceGiverMob(helper, boss);
			MobEffectInstance virus = boss.getEffect(ModStatusEffects.STAND_VIRUS);
			int duration = virus.getDuration();
			for (int elapsed = 0; elapsed < duration; elapsed++) {
				if (!virus.tick(boss, () -> {})) {
					boss.removeEffect(ModStatusEffects.STAND_VIRUS);
					break;
				}
			}
			helper.assertTrue(!boss.hasEffect(ModStatusEffects.STAND_VIRUS), "The visible Arrow virus must expire");

			tick(boss, 20);
			helper.assertTrue(Math.abs(boss.getHealth() - 4.0F) < EPS,
					"A failed Arrow virus roll at expiry must not damage the boss, got " + boss.getHealth());
			assertFailedGiverResolution(helper, boss);
		}
		finally {
			boss.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void mobVirusRollsTheSurviveChance(GameTestHelper helper) {
		List<LivingEntity> turtles = new ArrayList<>();
		int granted = 0;
		int killed = 0;
		try {
			for (int i = 0; i < TURTLES; i++) {
				LivingEntity turtle = (LivingEntity) ModEntityTypes.COCO_JUMBO_TURTLE.get().create(helper.getLevel());
				helper.assertTrue(turtle != null, "Could not create a Coco Jumbo turtle");
				turtle.moveTo(helper.absoluteVec(new Vec3(1.5, 2.0, 1.5)));
				turtles.add(turtle);
				boolean pierced = StandArrowItem.onPiercedByArrow(turtle, new ItemStack(ModItems.STAND_ARROW.get()),
						helper.getLevel(), Optional.empty());
				MobEffectInstance virus = turtle.getEffect(ModStatusEffects.STAND_VIRUS);
				helper.assertTrue(pierced && virus != null && virus.getAmplifier() == 3,
						"1.16 arrows apply Stand virus IV to the turtle, got "
								+ (virus != null ? virus.getAmplifier() : "no effect"));
				// the first virus tick resolves the grant
				turtle.setHealth(1.0F);
				tick(turtle, 10);
				StandPower power = StandPower.get(turtle);
				if (power != null && power.hasPower()) {
					granted++;
				}
				else if (turtle.isDeadOrDying()) {
					killed++;
				}
				helper.assertTrue(!turtle.hasEffect(ModStatusEffects.STAND_VIRUS),
						"The virus did not end after its grant resolution");
			}
			// survive chance 1 - 0.15 * 3 = 0.55; all-or-nothing over 24 rolls is below 1e-6
			helper.assertTrue(granted > 0 && killed > 0 && granted + killed == TURTLES,
					"1.16 rolled 1 - 0.15 * level before a mob got its Stand and a failed roll dealt the damage;"
							+ " granted " + granted + ", killed " + killed + " of " + TURTLES);
		}
		finally {
			turtles.forEach(Entity::discard);
		}
		helper.succeed();
	}

	// a body of half the size loses twice as much to the same virus: the roll comes before the hit that would kill it
	@GameTest(template = "empty", timeoutTicks = 40, batch = "small_mob_virus")
	public static void smallMobRollsForItsStandBeforeTheVirusKillsIt(GameTestHelper helper) {
		LivingEntity cow = createGiverMob(helper, EntityType.COW, 10.0F);
		LivingEntity turtle = (LivingEntity) ModEntityTypes.COCO_JUMBO_TURTLE.get().create(helper.getLevel());
		try {
			cow.getAttribute(Attributes.SCALE).setBaseValue(0.5);
			cow.addTag("meteorite_guaranteed");
			// a giver's extra damage comes after the roll as well, and would kill the cow at any size
			cow.addTag(NO_EXTRA_DAMAGE_TAG);
			pierceGiverMob(helper, cow);
			// the arrow's strain deals 7.5, 15 to this cow
			tick(cow, 10);
			helper.assertTrue(cow.isAlive() && cow.getPersistentData().getInt(ROLL_COUNT) == 1 && StandPower.get(cow).hasPower(),
					"A small mob with a giver: health " + cow.getHealth() + ", rolls " + cow.getPersistentData().getInt(ROLL_COUNT));

			turtle.getAttribute(Attributes.SCALE).setBaseValue(0.5);
			turtle.setHealth(2.0F);
			StandVirusEffect.onNearbyVirusSource(turtle);
			// the strain every mob survives deals 1.5, 3 to this turtle
			tick(turtle, 10);
			helper.assertTrue(turtle.isAlive() && StandPower.get(turtle).hasPower(),
					"A small mob without a giver died of the virus before its roll, health " + turtle.getHealth());
		}
		finally {
			cow.discard();
			turtle.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void bannedStandsLeaveArrowsRandomRollsAndDiscs(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<List<? extends String>> config = bannedStandsConfig();
		List<? extends String> previous = config.get();
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "BannedStands"));
		try {
			List<StandType> pool = StandUtil.standsForPlayerArrow().toList();
			StandType kept = pool.stream()
					.filter(stand -> stand.getStandStats().getRandomWeight() > 0)
					.findFirst().orElse(null);
			StandType banned = pool.stream()
					.filter(stand -> stand != kept)
					.min((a, b) -> Boolean.compare(!JojoMod.MOD_ID.equals(a.getId().getNamespace()),
							!JojoMod.MOD_ID.equals(b.getId().getNamespace())))
					.orElse(null);
			helper.assertTrue(kept != null && banned != null, "Fixture needs two arrow Stands");

			List<String> ids = new ArrayList<>();
			for (StandType stand : pool) {
				if (stand == banned && JojoMod.MOD_ID.equals(stand.getId().getNamespace())) {
					// the 1.16 "jojo:" id still names this mod's Stand
					ids.add("jojo:" + stand.getId().getPath());
				}
				else if (stand != kept) {
					ids.add(stand.getId().toString());
				}
			}
			config.set(ids);

			helper.assertTrue(StandUtil.standsForPlayerArrow().toList().equals(List.of(kept)),
					"Banned Stands stayed in the arrow pool: " + StandUtil.standsForPlayerArrow().toList());
			for (int i = 0; i < 16; i++) {
				Either<StandType, Component> roll = StandUtil.randomStandOrError(user, user.getRandom());
				helper.assertTrue(roll.left().orElse(null) == kept, "A random roll gave a banned Stand");
			}

			StandPower power = PowerClass.STAND.attachGet(user);
			ItemStack bannedDisc = StandDiscItem.withStand(new StandInstance(banned));
			user.setItemInHand(InteractionHand.MAIN_HAND, bannedDisc);
			InteractionResult result = bannedDisc.use(helper.getLevel(), user, InteractionHand.MAIN_HAND).getResult();
			helper.assertTrue(result == InteractionResult.FAIL && !power.hasPower() && bannedDisc.getCount() == 1,
					"1.16 refused a banned Stand's disc; result " + result + ", has Stand " + power.hasPower());

			// the client copy drives the arrow tooltip and the Creative tab
			RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),
					helper.getLevel().registryAccess());
			new JojoModConfig.Common.SyncedValues(JojoModConfig.getCommonConfigInstance(false)).writeToBuf(buf);
			JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(buf));
			helper.assertTrue(StandUtil.isStandBanned(banned, true) && !StandUtil.isStandBanned(kept, true),
					"The ban list did not reach the synced client config");

			// control: the same disc works once the Stand is allowed again
			config.set(previous);
			ItemStack allowedDisc = StandDiscItem.withStand(new StandInstance(banned));
			user.setItemInHand(InteractionHand.MAIN_HAND, allowedDisc);
			result = allowedDisc.use(helper.getLevel(), user, InteractionHand.MAIN_HAND).getResult();
			helper.assertTrue(result.consumesAction() && power.getStandInstance()
					.map(StandInstance::getStandId).map(banned.getId()::equals).orElse(false),
					"Control: an allowed disc must give its Stand; result " + result);
		}
		finally {
			config.set(previous);
			JojoModConfig.resetSyncedConfig();
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "meteorite_immunity")
	public static void failedMeteoriteRollSurvivesReload(GameTestHelper helper) {
		LivingEntity boss = createGiverMob(helper, EntityType.WARDEN, 1.0F);
		LivingEntity restored = EntityType.WARDEN.create(helper.getLevel());
		try {
			StandVirusEffect.onNearbyVirusSource(boss);
			tick(boss, 10);
			assertFailedGiverResolution(helper, boss);
			restored.load(boss.saveWithoutId(new CompoundTag()));
			restored.addTag("meteorite_guaranteed");
			StandVirusEffect.onNearbyVirusSource(restored);
			tick(restored, 10);
			assertFailedGiverResolution(helper, restored);
			helper.assertTrue(!restored.hasEffect(ModStatusEffects.STAND_VIRUS)
					&& StandVirusEffect.isImmuneToMeteoriteStrain(restored), "Meteorite reinfected a failed recipient");
		}
		finally {
			boss.discard();
			restored.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "meteorite_first")
	public static void meteoriteAwakensOnFirstEligibleExposure(GameTestHelper helper) {
		LivingEntity turtle = (LivingEntity) ModEntityTypes.COCO_JUMBO_TURTLE.get().create(helper.getLevel());
		try {
			turtle.setHealth(turtle.getMaxHealth());
			StandVirusEffect.onNearbyVirusSource(turtle);
			helper.assertTrue(!turtle.hasEffect(ModStatusEffects.STAND_VIRUS), "Healthy contact spent a roll");
			turtle.setHealth(1.0F);
			StandVirusEffect.onNearbyVirusSource(turtle);
			helper.assertTrue(turtle.getEffect(ModStatusEffects.STAND_VIRUS).getAmplifier() == 0,
					"Meteorite must give the 100% survival strain");
			tick(turtle, 10);
			helper.assertTrue(StandPower.get(turtle).hasPower(), "First meteorite roll did not awaken the turtle");
		}
		finally {
			turtle.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "passive_awakening_respawn")
	public static void meteoriteStaysSpentAfterRespawnAndAllowsShard(GameTestHelper helper) {
		var scene = new WorldHistoryScene(helper);
		var player = scene.player(1.5, 2, 1.5);
		player.setGameMode(GameType.SURVIVAL);
		player.setHealth(12);
		StandVirusEffect.onNearbyVirusSource(player);
		helper.assertTrue(player.hasEffect(ModStatusEffects.STAND_VIRUS), "Missing first meteorite infection");
		var reborn = respawn(player);
		reborn.setHealth(12);
		StandVirusEffect.onNearbyVirusSource(reborn);
		helper.assertTrue(!reborn.hasEffect(ModStatusEffects.STAND_VIRUS), "Respawn reset meteorite immunity");
		reborn.setHealth(20);
		helper.assertTrue(touchShard(reborn).isEmpty() && reborn.hasEffect(ModStatusEffects.STAND_VIRUS),
				"Meteorite blocked first shard contact");
		reborn.experienceLevel = 100;
		tick(reborn, 10 * Math.max(1, StandVirusEffect.getActualVirusEffect(reborn, false).getStandXpLevelsRequirement()));
		helper.assertTrue(StandPower.get(reborn).hasPower(), "First shard failed to awaken with enough XP");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "awakening_sources")
	public static void passiveRollsUseTheFullSourceAndSurviveSaving(GameTestHelper helper) {
		var player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var source = JojoMod.resLoc("test_roll");
		try {
			helper.assertTrue(StandAwakeningRolls.tryFirstRoll(player, source), "First roll refused");
			CompoundTag saved = player.saveWithoutId(new CompoundTag());
			player.getPersistentData().remove(Player.PERSISTED_NBT_TAG);
			player.load(saved);
			helper.assertTrue(!StandAwakeningRolls.tryFirstRoll(player, source), "Repeated roll after loading");
			helper.assertTrue(StandAwakeningRolls.tryFirstRoll(player, ResourceLocation.parse("other:test_roll")),
					"Different namespaces shared a roll");
		}
		finally {
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "shard_contact")
	public static void onlyFirstShardContactPierces(GameTestHelper helper) {
		var scene = new WorldHistoryScene(helper);
		var player = scene.player(1.5, 2, 1.5);
		player.setGameMode(GameType.SURVIVAL);
		helper.assertTrue(touchShard(player).isEmpty() && player.hasEffect(ModStatusEffects.STAND_VIRUS),
				"First contact did not pierce");
		var next = respawn(player);
		var saved = next.saveWithoutId(new CompoundTag());
		next.getPersistentData().remove(Player.PERSISTED_NBT_TAG);
		next.load(saved);
		helper.assertTrue(!touchShard(next).isEmpty() && !next.hasEffect(ModStatusEffects.STAND_VIRUS),
				"Respawn reset shard contact");
		helper.succeed();
	}

	private static ServerPlayer respawn(ServerPlayer player) {
		player.kill();
		ServerPlayer next = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
		next.connection.player = next;
		return next;
	}

	private static ItemStack touchShard(ServerPlayer player) {
		ItemEntity shard = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(),
				new ItemStack(ModItems.STAND_ARROW_SHARD.get()));
		StandArrowShardItem.onTouchItemEntity(new ItemEntityPickupEvent.Pre(player, shard));
		return shard.getItem();
	}

	private static void tick(LivingEntity entity, int ticks) {
		for (int i = 0; i < ticks; i++) {
			entity.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get()).onTick();
		}
	}

	private static LivingEntity createGiverMob(GameTestHelper helper, EntityType<? extends LivingEntity> type, float health) {
		LivingEntity mob = type.create(helper.getLevel());
		helper.assertTrue(mob != null, "Could not create " + type);
		mob.moveTo(helper.absoluteVec(new Vec3(1.5, 2.0, 1.5)));
		mob.addTag(BOSS_GIVER_TAG);
		mob.setHealth(health);
		return mob;
	}

	private static void pierceGiverMob(GameTestHelper helper, LivingEntity target) {
		helper.assertTrue(StandArrowItem.onPiercedByArrow(target, new ItemStack(ModItems.STAND_ARROW.get()),
				helper.getLevel(), Optional.empty()), "The Arrow did not infect " + target.getType());
	}

	private static void assertFailedGiverResolution(GameTestHelper helper, LivingEntity target) {
		helper.assertTrue(target.getPersistentData().getInt(ROLL_COUNT) == 1, "The Arrow virus must roll exactly once");
		helper.assertTrue(!target.hasEffect(ModStatusEffects.STAND_VIRUS), "The resolved virus effect did not end");
		StandPower power = StandPower.get(target);
		helper.assertTrue(power == null || !power.hasPower(), "A failed Arrow virus roll granted a Stand");
	}

	private static ModConfigSpec.ConfigValue<List<? extends String>> bannedStandsConfig() {
		// Spec setters are memory-only; restored in finally, the user's config is never saved.
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "bannedStands"));
	}
}
