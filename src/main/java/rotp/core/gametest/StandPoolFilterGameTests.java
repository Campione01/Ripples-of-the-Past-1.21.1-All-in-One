package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.command.configpack.PlayerStandAssignmentConfig;
import rotp.core.core.JojoMod;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standarrow.ArrowStandCount;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.network.s2c.ArrowStandCountPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.StandUtil.StandRandomPoolFilter;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.AppearedStandsData;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Either;

import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/*
 * 1.16 standArrowMode (JojoModConfig.java:246-253, StandUtil.java:61-64 and 83-104, SaveFileUtilCap.java:80-127):
 * LEAST_TAKEN / NOT_TAKEN narrowed the random Stand pool by how many players on the server hold each Stand,
 * an empty pool gave "jojo.arrow.all_stands_taken", and arrows named the mode in their tooltip on multiplayer.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandPoolFilterGameTests {

	@GameTest(template = "empty")
	public static void discStandsLeaveAwakeningPoolsBeforeWeights(GameTestHelper helper) {
		StandHolders holders = StandHolders.get(helper.getLevel().getServer());
		List<StandType> choices = freeChoices(holders);
		StandType recorded = choices.getFirst();
		StandType other = choices.getLast();
		ModConfigSpec.ConfigValue<StandRandomPoolFilter> mode = specValue("standArrowMode");
		StandRandomPoolFilter previousMode = mode.get();
		var exclusion = discExclusion();
		boolean previousExclusion = exclusion.get();
		UUID disc = UUID.randomUUID();
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "DiscPool"));
		try {
			mode.set(StandRandomPoolFilter.NONE);
			exclusion.set(true);
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), recorded.getId());
			holders.putOnDisc(disc, recorded.getId());
			helper.assertTrue(StandUtil.randomStandOrError(player, player.getRandom()).right().isPresent(),
					"An assigned Stand on a disc must leave even the unrestricted awakening pool");
			helper.assertTrue(StandUtil.unadjustedRandomStandOrError(player, player.getRandom()).left().orElse(null) == recorded
					&& StandUniquenessApi.canPlayerGain(player, recorded.getId()),
					"A disc must not veto direct grants or administrative rolls");
			exclusion.set(false);
			helper.assertTrue(StandUtil.randomStandOrError(player, player.getRandom()).left().orElse(null) == recorded,
					"Turning off disc exclusion did not restore the candidate");
			exclusion.set(true);
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), other.getId());
			holders.setHeld(first, other.getId());
			holders.setHeld(second, other.getId());
			mode.set(StandRandomPoolFilter.LEAST_TAKEN);
			helper.assertTrue(StandUtil.unadjustedRandomStandOrError(player, player.getRandom()).left().orElse(null) == recorded
					&& StandUtil.randomStandOrError(player, player.getRandom()).left().orElse(null) == other,
					"LEAST_TAKEN ranked a disc before removing it from the awakening pool");
			holders.takeFromDisc(disc, recorded.getId());
			helper.assertTrue(StandUtil.randomStandOrError(player, player.getRandom()).left().orElse(null) == recorded,
					"The last disc record was removed but its Stand remained excluded");
		}
		finally {
			holders.takeFromDisc(disc, recorded.getId());
			holders.setHeld(first, null);
			holders.setHeld(second, null);
			PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile());
			exclusion.set(previousExclusion);
			mode.set(previousMode);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void recordedDiscBlocksClaimsAndDelayedArrowPicks(GameTestHelper helper) {
		StandHolders holders = StandHolders.get(helper.getLevel().getServer());
		List<StandType> choices = freeChoices(holders);
		StandType chosen = choices.getFirst();
		StandType fallback = choices.getLast();
		ModConfigSpec.ConfigValue<StandRandomPoolFilter> mode = specValue("standArrowMode");
		StandRandomPoolFilter previousMode = mode.get();
		var exclusion = discExclusion();
		boolean previousExclusion = exclusion.get();
		UUID disc = UUID.randomUUID();
		FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "DiscVirus"));
		try {
			mode.set(StandRandomPoolFilter.NONE);
			exclusion.set(true);
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), chosen.getId());
			helper.assertTrue(StandUtil.randomStandOrError(player, player.getRandom()).left().orElse(null) == chosen,
					"The Arrow must be able to choose the Stand before it goes on a disc");
			holders.putOnDisc(disc, chosen.getId());
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), fallback.getId());
			helper.assertTrue(StandUtil.validateAwakeningClaim(player, chosen, null).right().isPresent(),
					"An override could still claim a Stand on a disc");
			helper.assertTrue(StandUniqueness.playerStandAtArrowGrant(player, chosen).result().left().orElse(null) == fallback,
					"The virus kept a choice that went on a disc after the piercing");
			helper.assertTrue(StandUniqueness.playerStandAtArrowGrant(player, null).result().left().orElse(null) == fallback,
					"A fresh meteorite roll ignored the disc");
		}
		finally {
			holders.takeFromDisc(disc, chosen.getId());
			PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile());
			exclusion.set(previousExclusion);
			mode.set(previousMode);
			player.discard();
		}
		helper.succeed();
	}

	// The owner, room #889: a Stand that only harms its bearer is kept from the players' draw, and from nothing else.
	@GameTest(template = "empty")
	public static void theArrowBlacklistKeepsAStandFromThePlayersDrawOnly(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ModConfigSpec.ConfigValue<List<? extends String>> blacklist = specValue("playerArrowPoolBlacklist");
		ModConfigSpec.ConfigValue<StandRandomPoolFilter> mode = specValue("standArrowMode");
		List<? extends String> previous = blacklist.get();
		StandRandomPoolFilter previousMode = mode.get();
		StandType chosen = freeChoices(StandHolders.get(level.getServer())).getFirst();
		FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ArrowBlacklist"));
		helper.assertTrue(Set.copyOf(blacklist.getDefault()).equals(Set.of("cheaptrickaddon:cheap_trick", "survivor:survivor")),
				"By default Cheap Trick and Survivor are kept out, and nothing else: " + blacklist.getDefault());
		try {
			mode.set(StandRandomPoolFilter.NONE);
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), chosen.getId());
			blacklist.set(List.of(chosen.getId().toString()));
			helper.assertTrue(StandUtil.standsForPlayerArrow().noneMatch(stand -> stand == chosen)
					&& StandUtil.randomStandOrError(player, player.getRandom()).right().isPresent()
					&& StandUtil.unadjustedRandomStandOrError(player, player.getRandom()).right().isPresent(),
					"A player still draws a blacklisted Stand");

			RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
			new JojoModConfig.Common.SyncedValues(JojoModConfig.getCommonConfigInstance(false)).writeToBuf(buf);
			JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(buf));
			helper.assertTrue(!buf.isReadable() && StandUtil.standsForPlayerArrow(true).noneMatch(stand -> stand == chosen),
					"The Arrow's tooltip on a client counts a blacklisted Stand");

			CreativeModeTab tab = ModItems.MAIN_TAB.get();
			tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), false, level.registryAccess()));
			helper.assertTrue(tab.getDisplayItems().stream().map(StandDiscItem::getStandInstance)
					.anyMatch(stand -> stand != null && stand.getStandType() == chosen), "Its disc has left the Creative tab");
			ItemStack disc = StandDiscItem.withStand(new StandInstance(chosen));
			player.setItemInHand(InteractionHand.MAIN_HAND, disc);
			disc.use(level, player, InteractionHand.MAIN_HAND);
			helper.assertTrue(power(player).getPowerType() == chosen, "Its disc no longer gives it");
			power(player).setStand(null);

			blacklist.set(List.of());
			helper.assertTrue(StandUtil.randomStandOrError(player, player.getRandom()).left().orElse(null) == chosen,
					"Taken off the blacklist, it is not drawn again");
		}
		finally {
			blacklist.set(previous);
			mode.set(previousMode);
			JojoModConfig.resetSyncedConfig();
			PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile());
			power(player).setStand(null);
			player.discard();
		}
		helper.succeed();
	}

	// The owner, room #860: what has appeared by nature is out of the Arrow's draw while the server's setting says so.
	@GameTest(template = "empty", batch = "rotp_arrow_skips_appeared")
	public static void anArrowSkipsTheStandsThatHaveAppeared(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		MinecraftServer server = level.getServer();
		StandHolders holders = StandHolders.get(server);
		ModConfigSpec.ConfigValue<Boolean> skip = uniqueness("arrowsSkipAppearedStands");
		ModConfigSpec.ConfigValue<StandRandomPoolFilter> mode = specValue("standArrowMode");
		boolean previousSkip = skip.get();
		StandRandomPoolFilter previousMode = mode.get();
		List<StandType> choices = freeChoices(holders);
		StandType appeared = choices.getFirst();
		StandType other = choices.getLast();
		var storage = server.overworld().getDataStorage();
		AppearedStandsData before = AppearedStandsData.get(server);
		UUID someone = UUID.randomUUID();
		FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ArrowAppeared"));
		helper.assertTrue(skip.getDefault(), "The setting is not on by default");
		try {
			storage.set(AppearedStandsData.FILE_NAME, new AppearedStandsData());
			mode.set(StandRandomPoolFilter.NONE);
			skip.set(true);
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), appeared.getId());
			helper.assertTrue(arrow(player) == appeared, "Setup: the Arrow does not draw the only Stand there is");
			AppearedStands.add(server, appeared.getId());
			Either<StandType, Component> empty = StandUtil.rollAwakening(player, player.getRandom()).result();
			helper.assertTrue(empty.right().map(message -> message.getContents() instanceof TranslatableContents text
							&& StandUtil.ALL_STANDS_HELD.equals(text.getKey())).orElse(false),
					"With nothing left to awaken the Arrow says " + empty);
			helper.assertTrue(StandUtil.randomStandOrError(player, player.getRandom()).left().orElse(null) == appeared
							&& StandUtil.unadjustedRandomStandOrError(player, player.getRandom()).left().orElse(null) == appeared
							&& StandUniquenessApi.canPlayerGain(player, appeared.getId()),
					"What is no Arrow's draw heeds the list");

			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), other.getId());
			mode.set(StandRandomPoolFilter.LEAST_TAKEN);
			holders.setHeld(someone, other.getId());
			helper.assertTrue(arrow(player) == other, "The Stand that has appeared won the ranking by taken Stands, and nothing was left");
			helper.assertTrue(StandUniqueness.playerStandAtArrowGrant(player, appeared).result().left().orElse(null) == other
							&& StandUniqueness.standAtArrowGrant(EntityType.HUSK.create(level), appeared) == null,
					"A Stand that has appeared while the virus ran is given to a player or a creature");

			skip.set(false);
			helper.assertTrue(arrow(player) == appeared, "With the setting off the list still holds a Stand back from Arrows");
			AppearedStands.neverAgain(server, appeared.getId());
			helper.assertTrue(arrow(player) == other, "Erased for good, a Stand comes by an Arrow with the setting off");
		}
		finally {
			storage.set(AppearedStandsData.FILE_NAME, before);
			holders.setHeld(someone, null);
			PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile());
			skip.set(previousSkip);
			mode.set(previousMode);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_arrow_number")
	public static void theNumberOfAnArrowsStandsIsWhatItCanGive(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		MinecraftServer server = level.getServer();
		StandHolders holders = StandHolders.get(server);
		ModConfigSpec.ConfigValue<Boolean> skip = uniqueness("arrowsSkipAppearedStands");
		ModConfigSpec.ConfigValue<Boolean> discs = discExclusion();
		ModConfigSpec.ConfigValue<StandRandomPoolFilter> mode = specValue("standArrowMode");
		boolean previousSkip = skip.get();
		boolean previousDiscs = discs.get();
		StandRandomPoolFilter previousMode = mode.get();
		List<StandType> choices = freeChoices(holders);
		StandType first = choices.getFirst();
		StandType second = choices.getLast();
		var storage = server.overworld().getDataStorage();
		AppearedStandsData before = AppearedStandsData.get(server);
		UUID disc = UUID.randomUUID();
		UUID someone = UUID.randomUUID();
		FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ArrowNumber"));
		try {
			storage.set(AppearedStandsData.FILE_NAME, new AppearedStandsData());
			skip.set(true);
			discs.set(true);
			mode.set(StandRandomPoolFilter.LEAST_TAKEN);
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), first.getId());
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), second.getId());
			holders.setHeld(someone, first.getId());
			helper.assertTrue(StandUtil.countArrowStands(player) == 2,
					"Of two Stands the Arrow counts " + StandUtil.countArrowStands(player));
			holders.setHeld(someone, null);
			AppearedStands.add(server, first.getId());
			helper.assertTrue(StandUtil.countArrowStands(player) == 1 && arrow(player) == second,
					"One has appeared, and the Arrow counts " + StandUtil.countArrowStands(player));
			holders.putOnDisc(disc, second.getId());
			helper.assertTrue(StandUtil.countArrowStands(player) == 0 && arrow(player) == null,
					"The other one lies on a disc, and the Arrow counts " + StandUtil.countArrowStands(player));
			skip.set(false);
			helper.assertTrue(StandUtil.countArrowStands(player) == 1 && arrow(player) == first,
					"The list no longer counts, and the Arrow counts " + StandUtil.countArrowStands(player));
		}
		finally {
			storage.set(AppearedStandsData.FILE_NAME, before);
			holders.takeFromDisc(disc, second.getId());
			holders.setHeld(someone, null);
			PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile());
			skip.set(previousSkip);
			discs.set(previousDiscs);
			mode.set(previousMode);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_arrow_tooltip")
	public static void theServerAnswersAnArrowsTooltipOnceASecond(GameTestHelper helper) {
		List<StandType> choices = freeChoices(StandHolders.get(helper.getLevel().getServer()));
		List<Integer> told = new ArrayList<>();
		ServerPlayer player = GameTestPlayers.addServerPlayer(helper, "ArrowTooltip", helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)),
				packet -> {
					if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof ArrowStandCountPacket answer) {
						told.add(answer.count());
					}
				});
		Runnable question = () -> SummonKeyWithoutStandGameTests.press(player, ClNoParamsPacket.PacketType.ASK_ARROW_STAND_COUNT);
		Runnable cleanUp = () -> {
			PlayerStandAssignmentConfig.clearAssignedStands(player.getGameProfile());
			player.discard();
		};
		int second = ArrowStandCount.SECONDS_BETWEEN_ANSWERS * SharedConstants.TICKS_PER_SECOND;
		int[] number = new int[2];
		orCleanUp(cleanUp, () -> {
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), choices.getFirst().getId());
			number[0] = StandUtil.countArrowStands(player);
			question.run();
			helper.assertValueEqual(told, List.of(number[0]), "What the client is told at its first question");
			PlayerStandAssignmentConfig.addAssignedStand(player.getGameProfile(), choices.getLast().getId());
			number[1] = StandUtil.countArrowStands(player);
			helper.assertTrue(number[0] != number[1], "Nothing has changed: the Arrow counts " + number[1] + " still");
			question.run();
			helper.assertValueEqual(told, List.of(number[0]), "What the client is told when it asks twice at once");
		});
		helper.startSequence()
				.thenExecuteAfter(second - 1, () -> orCleanUp(cleanUp, () -> {
					question.run();
					helper.assertValueEqual(told, List.of(number[0]), "What the client is told a tick before the second is over");
				}))
				.thenExecuteAfter(1, () -> orCleanUp(cleanUp, () -> {
					question.run();
					helper.assertValueEqual(told, List.of(number[0], number[1]), "What the client is told a second later");
				}))
				.thenExecuteAfter(second, () -> orCleanUp(cleanUp, () -> {
					question.run();
					helper.assertValueEqual(told, List.of(number[0], number[1]), "What the client is told while the number is the same");
				}))
				.thenExecute(cleanUp)
				.thenSucceed();
	}

	private static void orCleanUp(Runnable cleanUp, Runnable step) {
		try {
			step.run();
		}
		catch (RuntimeException failure) {
			cleanUp.run();
			throw failure;
		}
	}

	private static StandType arrow(FakePlayer player) {
		return StandUtil.rollAwakening(player, player.getRandom()).result().left().orElse(null);
	}

	private static List<StandType> freeChoices(StandHolders holders) {
		return StandUtil.standsForPlayerArrow()
				.filter(stand -> holders.getOnDisc(stand.getId()) == 0 && stand.getStandStats().getRandomWeight() > 0)
				.sorted(Comparator.comparingInt(stand -> holders.counter.getSeenOnServer(stand.getId())))
				.limit(2).toList();
	}

	private static ModConfigSpec.ConfigValue<Boolean> discExclusion() {
		return uniqueness("excludeDiscStands");
	}

	private static ModConfigSpec.ConfigValue<Boolean> uniqueness(String key) {
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "Stand uniqueness", key));
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void standArrowModeFollowsServerWideTakenStands(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<List<? extends String>> banned = specValue("bannedStands");
		ModConfigSpec.ConfigValue<StandRandomPoolFilter> mode = specValue("standArrowMode");
		List<? extends String> previousBanned = banned.get();
		StandRandomPoolFilter previousMode = mode.get();
		ServerLevel level = helper.getLevel();
		StandHolders holders = StandHolders.get(level.getServer());
		CompoundTag holdersBefore = holders.save(new CompoundTag(), level.registryAccess());
		// records of other tests' players (kept like offline holders); freed here, put back in finally
		Map<UUID, ResourceLocation> displaced = new HashMap<>();
		List<FakePlayer> players = new ArrayList<>();
		FakePlayer roller = fakePlayer(level, "PoolRoller", players);
		FakePlayer first = fakePlayer(level, "PoolHolderA", players);
		FakePlayer second = fakePlayer(level, "PoolHolderB", players);
		FakePlayer third = fakePlayer(level, "PoolHolderC", players);
		try {
			List<StandType> free = StandUtil.standsForPlayerArrow()
					.filter(stand -> stand.getStandStats().getRandomWeight() > 0)
					.limit(2)
					.toList();
			helper.assertTrue(free.size() == 2, "Fixture needs two arrow Stands");
			StandType a = free.get(0);
			StandType b = free.get(1);
			CompoundTag held = holdersBefore.getCompound("Holders");
			for (String key : held.getAllKeys()) {
				ResourceLocation standId = ResourceLocation.tryParse(held.getString(key));
				if (a.getId().equals(standId) || b.getId().equals(standId)) {
					displaced.put(UUID.fromString(key), standId);
				}
			}
			displaced.keySet().forEach(playerId -> holders.setHeld(playerId, null));
			helper.assertTrue(holders.counter.getSeenOnServer(a.getId()) == 0 && holders.counter.getSeenOnServer(b.getId()) == 0,
					"Fixture could not free its two arrow Stands: " + displaced);
			List<String> others = new ArrayList<>();
			StandUtil.standsForPlayerArrow().filter(stand -> stand != a && stand != b)
					.forEach(stand -> others.add(stand.getId().toString()));
			banned.set(others);
			List<StandType> pool = List.of(a, b);
			helper.assertTrue(Set.copyOf(StandUtil.standsForPlayerArrow().toList()).equals(Set.copyOf(pool)),
					"Fixture pool is not {a, b}");

			// NONE (the default) keeps every Stand even when one is taken
			mode.set(StandRandomPoolFilter.NONE);
			power(first).setStand(a);
			helper.assertTrue(holders.counter.getSeenOnServer(a.getId()) == 1
					&& a.getId().equals(holders.getHeld(first.getUUID())),
					"Getting a Stand did not count it as taken: " + holders.counter.getSeenOnServer(a.getId()));
			helper.assertTrue(Set.copyOf(StandUtil.limitStandPool(StandRandomPoolFilter.NONE, roller, pool)).equals(Set.copyOf(pool)),
					"NONE narrowed the pool");

			// NOT_TAKEN: only the Stand nobody holds
			mode.set(StandRandomPoolFilter.NOT_TAKEN);
			helper.assertTrue(StandUtil.limitStandPool(StandRandomPoolFilter.NOT_TAKEN, roller, pool).equals(List.of(b)),
					"NOT_TAKEN kept a taken Stand");
			for (int i = 0; i < 8; i++) {
				helper.assertTrue(StandUtil.randomStandOrError(roller, roller.getRandom()).left().orElse(null) == b,
						"NOT_TAKEN rolled a taken Stand");
			}
			// every Stand taken: the 1.16 refusal
			power(second).setStand(b);
			Either<StandType, Component> refused = StandUtil.randomStandOrError(roller, roller.getRandom());
			helper.assertTrue(refused.right().map(message -> message.getContents() instanceof TranslatableContents tl
					&& "jojo.arrow.all_stands_taken".equals(tl.getKey())).orElse(false),
					"NOT_TAKEN with every Stand taken must refuse, got " + refused);

			// LEAST_TAKEN: a held twice, b once -> only b
			power(third).setStand(a);
			mode.set(StandRandomPoolFilter.LEAST_TAKEN);
			helper.assertTrue(holders.counter.getSeenOnServer(a.getId()) == 2, "Second holder of a not counted");
			helper.assertTrue(StandUtil.limitStandPool(StandRandomPoolFilter.LEAST_TAKEN, roller, pool).equals(List.of(b)),
					"LEAST_TAKEN kept the most taken Stand");
			for (int i = 0; i < 8; i++) {
				helper.assertTrue(StandUtil.randomStandOrError(roller, roller.getRandom()).left().orElse(null) == b,
						"LEAST_TAKEN rolled the most taken Stand");
			}

			// a login re-counts a Stand given before the count existed, without counting it twice
			holders.setHeld(third.getUUID(), null);
			StandUtil.TakenStandEvents.onPlayerLoggedIn(new PlayerEvent.PlayerLoggedInEvent(third));
			StandUtil.TakenStandEvents.onPlayerLoggedIn(new PlayerEvent.PlayerLoggedInEvent(third));
			helper.assertTrue(holders.counter.getSeenOnServer(a.getId()) == 2 && a.getId().equals(holders.getHeld(third.getUUID())),
					"Login did not re-count the held Stand once: " + holders.counter.getSeenOnServer(a.getId()));

			// losing a Stand frees it: a held by nobody, b once -> only a
			power(third).setStand(null);
			power(first).setStand(null);
			helper.assertTrue(holders.counter.getSeenOnServer(a.getId()) == 0 && holders.getHeld(first.getUUID()) == null,
					"Clearing a Stand did not uncount it: " + holders.counter.getSeenOnServer(a.getId()));
			helper.assertTrue(StandUtil.limitStandPool(StandRandomPoolFilter.LEAST_TAKEN, roller, pool).equals(List.of(a)),
					"LEAST_TAKEN did not follow the freed Stand");

			// the count survives a save and load
			CompoundTag saved = holders.save(new CompoundTag(), level.registryAccess());
			StandHolders loaded = StandHolders.load(saved, level.registryAccess());
			helper.assertTrue(loaded.counter.getSeenOnServer(b.getId()) == holders.counter.getSeenOnServer(b.getId())
					&& b.getId().equals(loaded.getHeld(second.getUUID())), "Taken Stands were not saved");

			// the client copy drives the arrow tooltip line (multiplayer only)
			RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
			new JojoModConfig.Common.SyncedValues(JojoModConfig.getCommonConfigInstance(false)).writeToBuf(buf);
			JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(buf));
			helper.assertTrue(JojoModConfig.getCommonConfigInstance(true).standArrowMode.get() == StandRandomPoolFilter.LEAST_TAKEN,
					"standArrowMode did not reach the synced client config");
			helper.assertTrue("jojo.arrow.least_taken_mode".equals(StandArrowItem.poolModeTooltipKey(StandRandomPoolFilter.LEAST_TAKEN, true))
					&& "jojo.arrow.not_taken_mode".equals(StandArrowItem.poolModeTooltipKey(StandRandomPoolFilter.NOT_TAKEN, true))
					&& StandArrowItem.poolModeTooltipKey(StandRandomPoolFilter.NONE, true) == null
					&& StandArrowItem.poolModeTooltipKey(StandRandomPoolFilter.LEAST_TAKEN, false) == null,
					"Arrow tooltip pool mode line differs from 1.16");
		}
		finally {
			banned.set(previousBanned);
			mode.set(previousMode);
			JojoModConfig.resetSyncedConfig();
			for (FakePlayer player : players) {
				power(player).setStand(null);
				player.discard();
			}
			displaced.forEach(holders::setHeld);
		}
		// the server-wide record is left exactly as other tests had it
		helper.assertTrue(holders.save(new CompoundTag(), level.registryAccess()).equals(holdersBefore),
				"Taken-Stand records were not restored");
		helper.succeed();
	}

	private static FakePlayer fakePlayer(ServerLevel level, String name, List<FakePlayer> players) {
		FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
		players.add(player);
		return player;
	}

	private static StandPower power(FakePlayer player) {
		return PowerClass.STAND.attachGet(player);
	}

	private static <T> ModConfigSpec.ConfigValue<T> specValue(String key) {
		// spec setters are memory-only; restored in finally, the config file is never saved
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", key));
	}
}
