package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.datafixers.util.Either;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandAwakeningOverrides;
import rotp.core.api.stand.StandUniquenessApi.MultiplayerMode;
import rotp.core.command.configpack.PlayerStandAssignmentConfig;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.StandUtil.StandRandomPoolFilter;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandAwakeningOverrideGameTests {
	private static final ResourceLocation PASS = ResourceLocation.parse("awakening_test_a:pass");
	private static final ResourceLocation CLAIM = ResourceLocation.parse("awakening_test_b:claim");
	private static final ResourceLocation LAST = ResourceLocation.parse("awakening_test_c:last");

	private StandAwakeningOverrideGameTests() {}

	@GameTest(template = "empty")
	public static void awakeningOverridesSeeTheRollInOwnerIdOrder(GameTestHelper helper) {
		FakePlayer player = fakePlayer(helper, "AwakeningOrder");
		StandType starPlatinum = ModStands.STAR_PLATINUM.get();
		StandType theWorld = ModStands.THE_WORLD.get();
		ModConfigSpec.ConfigValue<StandRandomPoolFilter> mode = standSetting("standArrowMode");
		StandRandomPoolFilter previousMode = mode.get();
		List<ResourceLocation> called = new ArrayList<>();
		try {
			mode.set(StandRandomPoolFilter.NONE);
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), starPlatinum.getId());
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), theWorld.getId());
			helper.assertTrue(StandUtil.standsForPlayerArrow().noneMatch(stand -> stand == theWorld),
					"Fixture requires The World to be outside the ordinary Arrow pool");
			StandAwakeningOverrides.register(LAST, (user, rolled) -> {
				called.add(LAST);
				return starPlatinum;
			});
			StandAwakeningOverrides.register(CLAIM, (user, rolled) -> {
				called.add(CLAIM);
				return user == player && rolled == starPlatinum ? theWorld : null;
			});
			StandAwakeningOverrides.register(PASS, (user, rolled) -> {
				called.add(PASS);
				return null;
			});
			helper.assertTrue(roll(player).left().orElse(null) == theWorld && called.equals(List.of(PASS, CLAIM)),
					"The first owner to claim the ordinary roll must win: " + called);

			StandAwakeningOverrides.unregisterForTests(CLAIM);
			StandAwakeningOverrides.unregisterForTests(LAST);
			called.clear();
			helper.assertTrue(roll(player).left().orElse(null) == starPlatinum && called.equals(List.of(PASS)),
					"A passing callback must leave the ordinary roll alone");
		}
		finally {
			StandAwakeningOverrides.unregisterForTests(PASS);
			StandAwakeningOverrides.unregisterForTests(CLAIM);
			StandAwakeningOverrides.unregisterForTests(LAST);
			PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile());
			mode.set(previousMode);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void forcedAwakeningCanFillAnEmptyPoolAndRespectsServerPolicy(GameTestHelper helper) {
		FakePlayer player = fakePlayer(helper, "AwakeningPolicy");
		StandType theWorld = ModStands.THE_WORLD.get();
		StandType starPlatinum = ModStands.STAR_PLATINUM.get();
		ModConfigSpec.ConfigValue<List<? extends String>> bans = standSetting("bannedStands");
		ModConfigSpec.ConfigValue<StandRandomPoolFilter> mode = standSetting("standArrowMode");
		List<? extends String> previousBans = bans.get();
		StandRandomPoolFilter previousMode = mode.get();
		StandHolders holders = StandHolders.get(player.getServer());
		UUID holder = UUID.randomUUID();
		List<StandType> observed = new ArrayList<>();
		try {
			StandAwakeningOverrides.register(CLAIM, (user, rolled) -> {
				observed.add(rolled);
				return theWorld;
			});
			mode.set(StandRandomPoolFilter.NONE);
			bans.set(StandType.getAllEnabledStands().filter(stand -> stand != theWorld)
					.map(stand -> stand.getId().toString()).toList());
			helper.assertTrue(roll(player).left().orElse(null) == theWorld && observed.size() == 1 && observed.getFirst() == null,
					"An allowed override must be able to answer when the ordinary pool is empty");

			bans.set(List.of(theWorld.getId().toString()));
			helper.assertTrue(StandUtil.unadjustedRandomStandOrError(player, RandomSource.create(1)).left().isPresent()
					&& roll(player).right().isPresent(), "A banned claim must refuse rather than fall through to the ordinary pool");
			ItemStack arrow = new ItemStack(ModItems.STAND_ARROW.get());
			helper.assertFalse(StandArrowItem.onPiercedByArrow(player, arrow, helper.getLevel(), Optional.empty())
					|| player.hasEffect(ModStatusEffects.STAND_VIRUS), "A refused claim must not start the Arrow virus");

			bans.set(List.of());
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), starPlatinum.getId());
			helper.assertTrue(refused(roll(player), "jojo.arrow.assigned_banned"), "The override bypassed the assignment");
			PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile());
			holders.setHeld(holder, theWorld.getId());
			mode.set(StandRandomPoolFilter.NOT_TAKEN);
			helper.assertTrue(refused(roll(player), "jojo.arrow.all_stands_taken"), "The override bypassed NOT_TAKEN");
		}
		finally {
			holders.setHeld(holder, null);
			PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile());
			StandAwakeningOverrides.unregisterForTests(CLAIM);
			bans.set(previousBans);
			mode.set(previousMode);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void arrowUsesOverrideAndCommandsAndDiscsBypassIt(GameTestHelper helper) throws CommandSyntaxException {
		FakePlayer player = fakePlayer(helper, "AwakeningSources");
		StandType theWorld = ModStands.THE_WORLD.get();
		StandType starPlatinum = ModStands.STAR_PLATINUM.get();
		StandPower power = PowerClass.STAND.attachGet(player);
		ModConfigSpec.ConfigValue<Integer> xpCost = standSetting("standXpCostInitial");
		int previousCost = xpCost.get();
		AtomicInteger callbacks = new AtomicInteger();
		MinecraftServer server = helper.getLevel().getServer();
		CommandSourceStack source = server.createCommandSourceStack().withEntity(player).withLevel(helper.getLevel())
				.withPermission(2).withSuppressedOutput();
		try {
			xpCost.set(1);
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BOOK));
			StandAwakeningOverrides.register(CLAIM, (user, rolled) -> {
				callbacks.incrementAndGet();
				return user.getOffhandItem().is(Items.BOOK) ? theWorld : null;
			});
			var dispatcher = server.getCommands().getDispatcher();
			helper.assertTrue(dispatcher.execute(JojoMod.MOD_ID + " stand random @s", source) == 1
					&& power.hasPower() && power.getPowerType() != theWorld, "The random admin grant used the override");
			helper.assertTrue(dispatcher.execute(JojoMod.MOD_ID + " stand give @s " + starPlatinum.getId() + " true", source) == 1
					&& power.getPowerType() == starPlatinum, "The named admin grant did not give the named Stand");
			power.setStand(null);
			helper.assertTrue(dispatcher.execute("standdisc random @s", source) == 1
					&& player.getInventory().items.stream().map(StandDiscItem::getStandInstance)
							.anyMatch(instance -> instance != null && !theWorld.getId().equals(instance.getStandId())),
					"The random disc command used the override");
			helper.assertTrue(StandDiscItem.giveStandFromDisc(player, StandDiscItem.withStand(new StandInstance(starPlatinum)))
					&& power.getPowerType() == starPlatinum && callbacks.get() == 0,
					"Commands and a named disc must bypass the awakening callbacks");
			power.setStand(null);

			player.experienceLevel = 1;
			helper.assertTrue(StandArrowItem.onPiercedByArrow(player, new ItemStack(ModItems.STAND_ARROW.get()),
					helper.getLevel(), Optional.empty()) && player.hasEffect(ModStatusEffects.STAND_VIRUS)
					&& !power.hasPower(), "The override must pass through the normal survival Arrow virus");
			for (int tick = 0; tick < 10; tick++) {
				player.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get()).onTick();
			}
			helper.assertTrue(power.getPowerType() == theWorld && player.experienceLevel == 0
					&& !player.hasEffect(ModStatusEffects.STAND_VIRUS) && callbacks.get() == 1
					&& player.getOffhandItem().is(Items.BOOK), "The Arrow did not grant the claimed Stand through its usual cost");
		}
		finally {
			StandAwakeningOverrides.unregisterForTests(CLAIM);
			xpCost.set(previousCost);
			power.setStand(null);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void forcedAwakeningAndDelayedArrowRetryRefuseAStandAnotherPlayerHolds(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerPlayer player = new ServerPlayer(server, helper.getLevel(),
				new GameProfile(UUID.randomUUID(), "AwakeningHeld"), ClientInformation.createDefault());
		StandType theWorld = ModStands.THE_WORLD.get();
		PlayerStandRegistry registry = PlayerStandRegistry.get(server);
		CompoundTag registryBefore = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
		Map<UUID, ServerPlayer> players = playersByUuid(server.getPlayerList());
		ModConfigSpec.ConfigValue<MultiplayerMode> multiplayer = uniquenessSetting("multiplayerMode");
		ModConfigSpec.ConfigValue<Boolean> uniqueness = uniquenessSetting("uniquePlayerStands");
		ModConfigSpec.ConfigValue<Boolean> offline = uniquenessSetting("offlinePlayersHold");
		MultiplayerMode previousMode = multiplayer.get();
		boolean previousUniqueness = uniqueness.get();
		boolean previousOffline = offline.get();
		try {
			multiplayer.set(MultiplayerMode.ALWAYS);
			uniqueness.set(true);
			offline.set(true);
			players.put(player.getUUID(), player);
			registry.seedFrom(Map.of(UUID.randomUUID(), theWorld.getId()), id -> true, System.currentTimeMillis());
			StandAwakeningOverrides.register(CLAIM, (user, rolled) -> theWorld);
			helper.assertTrue(StandUtil.unadjustedRandomStandOrError(player, RandomSource.create(1)).left().isPresent()
					&& refused(roll(player), StandUtil.ALL_STANDS_HELD), "The override bypassed player uniqueness or fell through");
			helper.assertTrue(StandUniqueness.standAtArrowGrant(player, theWorld) == null,
					"The delayed Arrow retry must also refuse the claimed Stand");
		}
		finally {
			StandAwakeningOverrides.unregisterForTests(CLAIM);
			players.remove(player.getUUID(), player);
			registry.readFrom(registryBefore);
			multiplayer.set(previousMode);
			uniqueness.set(previousUniqueness);
			offline.set(previousOffline);
			player.discard();
		}
		helper.succeed();
	}

	private static FakePlayer fakePlayer(GameTestHelper helper, String name) {
		return new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name)) {
			@Override
			public ItemEntity drop(ItemStack stack, boolean randomDirection) {
				// The disc command adds the disc to the inventory before dropping a fake pickup animation.
				return null;
			}
		};
	}

	private static Either<StandType, Component> roll(ServerPlayer player) {
		return StandUtil.randomStandOrError(player, RandomSource.create(1));
	}

	private static boolean refused(Either<StandType, Component> result, String key) {
		return result.right().map(Component::getContents).orElse(null) instanceof TranslatableContents contents
				&& key.equals(contents.getKey());
	}

	private static <T> ModConfigSpec.ConfigValue<T> standSetting(String name) {
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", name));
	}

	private static <T> ModConfigSpec.ConfigValue<T> uniquenessSetting(String name) {
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "Stand uniqueness", name));
	}

	@SuppressWarnings("unchecked")
	private static Map<UUID, ServerPlayer> playersByUuid(PlayerList players) {
		try {
			Field field = PlayerList.class.getDeclaredField("playersByUUID");
			field.setAccessible(true);
			return (Map<UUID, ServerPlayer>) field.get(players);
		}
		catch (ReflectiveOperationException e) {
			throw new AssertionError("Could not reach PlayerList.playersByUUID", e);
		}
	}
}
