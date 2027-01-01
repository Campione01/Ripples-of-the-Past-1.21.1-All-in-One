package rotp.core.gametest;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.datafixers.util.Either;

import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.JojoModConfig;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.Status;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.FixedStandMobPolicy;
import rotp.core.api.stand.StandUniquenessApi.Identity;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.config.StandUniquenessOldSettings;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.npc.rps.RockPaperScissorsKidEntity;
import rotp.core.impl.stands.boyiiman.BoyIIManStandPartTakenEffect;
import rotp.core.impl.stands.crazydiamond.CrazyDLeaveObjectPunchEffect;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standarrow.StandArrowEntity;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandVirusActualEffect;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.subsystems.uniqueness.StandFamilies;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The owner's uniqueness rules (R773, UNIQUENESS-study 7.3). Rule 1: nothing gives a mob a Stand a player holds, with the
 * players' own rule off too; the other way round see CreatureStandsGameTests. Rule 2, uniquePlayerStands: no two players
 * hold the same Stand, by any means; duplicates from before stay until one holder changes. One Stand is one
 * family (forms, acts, evolutions). Players are real server players on the player list, offline ones keep blocking.
 * Every test runs within its own call and puts the registry, the settings and the player list back.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandUniquenessGameTests {
	private static final String BATCH = "rotp_stand_uniqueness";
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_stand_uniqueness");
	/** The setting uniquePlayerStands. */
	static final boolean ONE_PLAYER_EACH = true;
	static final boolean PLAYERS_MAY_SHARE = false;

	private StandUniquenessGameTests() {}

	/** R2-arrow: the roll never gives a Stand another player holds; with the setting off it may. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule2ArrowRollSkipsStandsOtherPlayersHold(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueRollA");
			ServerPlayer b = f.join("UniqueRollB");
			List<StandType> pool = f.arrowPool(2);
			StandType x = pool.get(0);
			StandType y = pool.get(1);
			power(a).setStand(x);
			for (int i = 0; i < 24; i++) {
				helper.assertTrue(StandUtil.randomStandOrError(b, b.getRandom()).left().orElse(null) == y,
						"B rolled the Stand A holds");
			}
			f.narrowPool(List.of(x));
			helper.assertTrue(isRefusal(StandUtil.randomStandOrError(b, b.getRandom()), StandUtil.ALL_STANDS_HELD),
					"With only A's Stand left the roll must say every Stand is held");
			helper.assertFalse(StandArrowItem.onPiercedByArrow(b, new ItemStack(ModItems.STAND_ARROW.get()), helper.getLevel(),
							Optional.empty()) || b.hasEffect(ModStatusEffects.STAND_VIRUS),
					"An Arrow with nothing allowed to give must not infect");
			helper.assertTrue(StandUtil.randomStandOrError(a, a.getRandom()).left().orElse(null) == x,
					"A player's own Stand never blocks him");
			FakePlayer fake = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "UniqueRollFake"));
			try {
				power(fake).setStand(y);
				f.narrowPool(List.of(y));
				helper.assertTrue(StandUtil.randomStandOrError(b, b.getRandom()).left().orElse(null) == y,
						"A fake player's Stand must not count");
			}
			finally {
				power(fake).setStand(null);
				fake.discard();
			}

			f.mode(PLAYERS_MAY_SHARE);
			f.narrowPool(List.of(x));
			helper.assertTrue(StandUtil.randomStandOrError(b, b.getRandom()).left().orElse(null) == x,
					"With uniquePlayerStands off players may share a Stand");
		}
		helper.succeed();
	}

	/** R2-backstop and R2-disc: a direct setStand changes nothing, the veto refuses the disc and keeps it. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule2DirectGrantsDiscsAndTransitionsAreRefused(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueBackstopA");
			ServerPlayer b = f.join("UniqueBackstopB");
			StandType x = f.type("star_platinum");
			StandType y = f.type("crazy_diamond");
			power(a).setStand(x);
			power(b).setStand(x);
			helper.assertTrue(!power(b).hasPower(), "A direct setStand gave B the Stand A holds");
			power(b).setStand(y);
			helper.assertTrue(power(b).getPowerType() == y, "A free Stand must still be given");
			power(b).setStand(x);
			helper.assertTrue(power(b).getPowerType() == y, "A direct change must leave B's Stand as it was");
			helper.assertTrue(StandPowerTransitions.replace(power(b), y.getId(), new StandInstance(x), f.context(b)).status()
					== Status.VETOED && power(b).getPowerType() == y, "The mutation veto let a replace through");

			power(b).setStand(null);
			ItemStack disc = StandDiscItem.withStand(new StandInstance(x));
			b.setItemInHand(InteractionHand.MAIN_HAND, disc);
			InteractionResult result = disc.use(helper.getLevel(), b, InteractionHand.MAIN_HAND).getResult();
			helper.assertTrue(result == InteractionResult.FAIL && !power(b).hasPower() && disc.getCount() == 1,
					"A disc of a held Stand must be refused and kept: " + result + ", count " + disc.getCount());
			helper.assertTrue(StandPowerTransitions.insert(power(b), new StandInstance(x), f.context(b)).status() == Status.VETOED,
					"The insert of a held Stand was not vetoed");
			helper.assertFalse(StandDiscItem.giveStandFromDisc(b, StandDiscItem.withStand(new StandInstance(x))),
					"A dispenser's disc gave a held Stand");

			power(a).setStand(null);
			helper.assertTrue(StandPowerTransitions.insert(power(b), new StandInstance(x), f.context(b)).applied(),
					"Once A let it go, B must get it");
		}
		helper.succeed();
	}

	/** R2-command: /stand give is refused per target before the clear; force needs the setting and level 4. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule2CommandsRefuseBeforeClearing(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueCommandA");
			ServerPlayer b = f.join("UniqueCommandB");
			List<StandType> pool = f.arrowPool(2);
			StandType x = pool.get(0);
			StandType y = pool.get(1);
			power(a).setStand(x);
			power(b).setStand(y);
			StandInstance before = power(b).getStandInstance().orElseThrow().copy();
			helper.assertTrue(f.run(b, 2, "stand give @s " + x.getId() + " true") == 0
							&& power(b).getStandInstance().filter(before::equals).isPresent(),
					"/stand give of a held Stand must be refused and leave B's Stand untouched");
			f.narrowPool(List.of(x));
			f.run(b, 2, "stand random @s true");
			helper.assertTrue(power(b).getStandInstance().filter(before::equals).isPresent(),
					"/stand random with only held Stands left must leave B's Stand untouched");
			helper.assertTrue(f.run(b, 4, "stand give @s " + x.getId() + " true force") == 0 && power(b).getPowerType() == y,
					"force must stay off without operatorOverride");
			f.set(uniqueness("operatorOverride"), true);
			helper.assertTrue(f.run(b, 2, "stand give @s " + x.getId() + " true force") < 0,
					"force must need permission level 4");
			helper.assertTrue(f.run(b, 4, "stand give @s " + x.getId() + " true force") == 1 && power(b).getPowerType() == x,
					"An operator's forced grant must go through");
			helper.assertTrue(StandUniqueness.duplicates(f.server).containsKey(StandFamilies.identityOf(x.getId())),
					"A forced grant makes a duplicate the registry lists");
		}
		helper.succeed();
	}

	/** A command that puts a Stand in the place of another asks before it takes that one: a shared one cannot be had again. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aReplacingCommandTakesNoStandItCannotGive(GameTestHelper helper) {
		List<LivingEntity> mobs = new ArrayList<>();
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueSharedA");
			ServerPlayer b = f.join("UniqueSharedB");
			List<StandType> pool = f.arrowPool(2);
			StandType x = pool.get(0);
			StandType y = pool.get(1);
			power(a).setStand(x);
			try (var forced = StandUniqueness.override()) {
				power(b).setStand(x);
			}
			StandInstance before = power(a).getStandInstance().orElseThrow().copy();
			int given = f.run(a, 2, "stand give @s " + x.getId() + " true");
			helper.assertTrue(given == 0 && power(a).getStandInstance().filter(before::equals).isPresent(),
					"A shares it with B and is given it again: " + given + " given, A has " + power(a).getPowerType());
			f.narrowPool(List.of(x));
			given = f.run(a, 2, "stand random @s true");
			helper.assertTrue(given == 0 && power(a).getStandInstance().filter(before::equals).isPresent(),
					"The only Stand left to draw is the one A shares with B: " + given + " given, A has " + power(a).getPowerType());

			power(b).setStand(null);
			helper.assertTrue(f.run(a, 2, "stand give @s " + x.getId() + " true") == 1 && power(a).getPowerType() == x
							&& f.run(a, 2, "stand random @s true") == 1 && power(a).getPowerType() == x,
					"Alone with it, A is given their own Stand anew");
			StandUniquenessApi.reserve(b, y.getId(), "rotp_gametest:erased");
			f.narrowPool(List.of(x, y));
			power(b).setStand(null);
			helper.assertTrue(f.run(b, 2, "stand give @s " + y.getId() + " true") == 1 && power(b).getPowerType() == y,
					"What is kept for B is theirs to be given");

			LivingEntity turtle = f.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), mobs);
			helper.getLevel().addFreshEntity(turtle);
			power(turtle).setStand(ModStands.MR_PRESIDENT.get());
			f.set(uniqueness("operatorOverride"), true);
			power(b).setStand(null);
			StandUniquenessApi.release(f.server, b.getUUID(), "rotp_gametest:erased");
			// one that nobody has; which Stands the pool begins with differs from run to run, Mr. President among them
			StandType free = f.type(x == f.type("crazy_diamond") ? "hierophant_green" : "crazy_diamond");
			for (String word : List.of("true", "true force")) {
				given = f.run(a, 4, "stand give " + turtle.getUUID() + " " + free.getId() + " " + word);
				helper.assertTrue(given == 0 && power(turtle).getPowerType() == ModStands.MR_PRESIDENT.get(),
						"A Coco Jumbo given another Stand (" + word + "): " + given + " given, it has " + power(turtle).getPowerType());
			}
		}
		finally {
			mobs.forEach(LivingEntity::discard);
		}
		helper.succeed();
	}

	/** The host of a single player world plays on with the data it was saved with, under another name or account too. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void theHostUnderAnotherNameIsTheSamePerson(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			StandType x = f.type("star_platinum");
			StandType y = f.type("crazy_diamond");
			StandType z = f.type("hierophant_green");
			ServerPlayer friend = f.join("UniqueHostFriend");
			power(friend).setStand(z);
			f.leave(friend);
			ServerPlayer before = f.join("UniqueHostBefore");
			power(before).setStand(x);
			StandUniquenessApi.reserve(before, y.getId(), "rotp_gametest:erased");
			CompoundTag world = before.saveWithoutId(new CompoundTag());
			f.leave(before);

			ServerPlayer host = f.joinAsHost("UniqueHostNow", world);
			helper.assertTrue(power(host).getPowerType() == x, "Fixture: the host does not have the world's data");
			helper.assertTrue(f.registry.holding(host.getUUID()).heldIds().toList().equals(List.of(x.getId(), y.getId())),
					"What was kept for the host did not go along: " + f.registry.holding(host.getUUID()));
			power(host).setStand(null);
			helper.assertTrue(StandPowerTransitions.insert(power(host), new StandInstance(x), f.context(host)).applied(),
					"The host cannot have their own Stand back: it is held under the name they had before");
			helper.assertTrue(f.registry.holding(before.getUUID()) == null && StandHolders.get(f.server).getHeld(before.getUUID()) == null,
					"Something is still held under the name the host had before: " + f.registry.holding(before.getUUID()));
			helper.assertFalse(StandUniqueness.canPlayerGain(host, z.getId()), "The host could have the Stand of a friend who is away");
		}
		helper.succeed();
	}

	/** A game test server is no dedicated one, as the server of a single player world is none. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aSinglePlayerWorldKnowsWhomItHasSeenJoin(GameTestHelper helper) throws IOException {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			StandType x = f.type("star_platinum");
			StandType z = f.type("hierophant_green");
			ServerPlayer friend = f.join("UniqueSeenFriend");
			power(friend).setStand(z);
			f.leave(friend);
			ServerPlayer host = f.join("UniqueSeenHost");
			var registries = helper.getLevel().registryAccess();
			PlayerStandRegistry old = PlayerStandRegistry.load(f.registry.save(new CompoundTag(), registries), registries);
			UUID earlierName = UUID.randomUUID();
			old.seedFrom(Map.of(earlierName, x.getId()), id -> true, System.currentTimeMillis());
			var storage = f.server.overworld().getDataStorage();
			storage.set(PlayerStandRegistry.FILE_NAME, old);
			GameProfile ownerBefore = f.server.getSingleplayerProfile();
			Path file = f.server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(earlierName + ".dat");
			try {
				helper.assertTrue(StandUniqueness.canPlayerGain(host, x.getId()) && old.holding(earlierName) == null,
						"A Stand is held by somebody whom this world only knows by a file");
				helper.assertTrue(!StandUniqueness.canPlayerGain(host, z.getId()) && old.holding(friend.getUUID()) != null,
						"A friend who has played here and is away holds their Stand no more");
				NbtIo.writeCompressed(playerFile(x, null, 20.0F), file);
				f.server.setSingleplayerProfile(host.getGameProfile());
				StandUniquenessApi.resyncFromPlayerData(f.server);
				helper.assertTrue(StandUniqueness.canPlayerGain(host, x.getId()) && old.holding(earlierName) == null,
						"The resync gave a Stand to somebody whom this world only knows by a file");
				helper.assertTrue(!StandUniqueness.canPlayerGain(host, z.getId()), "The resync took a friend's Stand from them");
			}
			finally {
				f.server.setSingleplayerProfile(ownerBefore);
				Files.deleteIfExists(file);
				storage.set(PlayerStandRegistry.FILE_NAME, f.registry);
			}
		}
		helper.succeed();
	}

	/** R2-delayed: the Stand chosen at the pierce is checked again at the grant: another roll, else the levels come back. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule2DelayedArrowGrantRerollsOrRefunds(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			f.set(List.of("Stand settings", "standXpCostInitial"), 3);
			f.set(List.of("Stand settings", "standXpCostIncrease"), 0);
			ServerPlayer a = f.join("UniqueVirusA");
			TestPlayer b = f.join("UniqueVirusB");
			TestPlayer noRefund = f.join("UniqueNoRefund");
			ServerPlayer c = f.join("UniqueVirusC");
			List<StandType> pool = f.arrowPool(2);
			StandType x = pool.get(0);
			StandType y = pool.get(1);

			f.narrowPool(List.of(x));
			for (TestPlayer visitor : List.of(b, noRefund)) {
				boolean refund = visitor == b;
				f.set(uniqueness("refundArrowLevelsOnRefusal"), refund);
				power(a).setStand(null);
				visitor.giveExperienceLevels(20);
				helper.assertTrue(StandArrowItem.onPiercedByArrow(visitor, new ItemStack(ModItems.STAND_ARROW.get()),
						helper.getLevel(), Optional.empty()), "The visitor was not infected");
				power(a).setStand(x);
				tick(visitor, 40);
				helper.assertTrue(!power(visitor).hasPower() && !visitor.hasEffect(ModStatusEffects.STAND_VIRUS)
								&& visitor.experienceLevel == (refund ? 20 : 17),
						"A delayed refusal must end once and settle exactly three levels");
				List<Component> expected = List.of(Component.translatable(
						refund ? "jojo.uniqueness.arrow_refunded" : "jojo.uniqueness.arrow_refused", 3));
				helper.assertTrue(visitor.arrowMessages.equals(expected),
						"An ordinary refusal was repeated or overlaid the refund: " + visitor.arrowMessages);
			}

			power(a).setStand(null);
			c.giveExperienceLevels(5);
			helper.assertTrue(StandArrowItem.onPiercedByArrow(c, new ItemStack(ModItems.STAND_ARROW.get()), helper.getLevel(),
					Optional.empty()), "C was not infected");
			power(a).setStand(x);
			f.narrowPool(List.of(x, y));
			tick(c, 40);
			helper.assertTrue(power(c).getPowerType() == y && c.experienceLevel == 2,
					"The grant must roll again among the free Stands; got " + power(c).getPowerType() + ", level " + c.experienceLevel);
		}
		helper.succeed();
	}

	/** R2-offline and the release command: an offline holder keeps blocking until an operator frees him. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule2OfflineHoldersKeepBlockingUntilReleased(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueOfflineA");
			ServerPlayer b = f.join("UniqueOfflineB");
			StandType x = f.type("hierophant_green");
			power(a).setStand(x);
			f.leave(a);
			helper.assertTrue(f.server.getPlayerList().getPlayer(a.getUUID()) == null && !StandUniqueness.canPlayerGain(b, x.getId()),
					"An offline player's Stand must still block");
			power(b).setStand(x);
			helper.assertTrue(!power(b).hasPower(), "B got an offline player's Stand");

			f.set(uniqueness("offlinePlayersHold"), false);
			helper.assertTrue(StandUniqueness.canPlayerGain(b, x.getId()), "offlinePlayersHold false must free it");
			f.set(uniqueness("offlinePlayersHold"), true);
			f.set(uniqueness("offlineHoldExpiryDays"), 1);
			f.registry.setLastSeenForTests(a.getUUID(), System.currentTimeMillis() - 2 * 24L * 60L * 60L * 1000L);
			helper.assertTrue(StandUniqueness.canPlayerGain(b, x.getId()), "Two days offline must pass a one-day expiry");
			f.registry.setLastSeenForTests(a.getUUID(), System.currentTimeMillis());
			helper.assertTrue(!StandUniqueness.canPlayerGain(b, x.getId()), "A fresh offline holder must block within the expiry");
			f.set(uniqueness("offlineHoldExpiryDays"), 0);

			helper.assertTrue(f.run(b, 3, "stand_registry release_uuid " + b.getUUID()) <= 0,
					"The release must refuse an online player");
			helper.assertTrue(f.run(b, 3, "stand_registry release_uuid " + a.getUUID()) == 1
							&& f.registry.holding(a.getUUID()) == null && StandUniqueness.canPlayerGain(b, x.getId()),
					"The operator's release must free the offline player's Stand");
			helper.assertTrue(f.run(b, 2, "stand_registry release_uuid " + a.getUUID()) < 0,
					"The release must need permission level 3");
		}
		helper.succeed();
	}

	/** R2-death: keepStandOnDeath off frees the Stand at the death and the respawn; on, it stays held. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule2DeathThatTakesTheStandFreesIt(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueDeathA");
			ServerPlayer b = f.join("UniqueDeathB");
			StandType x = f.type("magicians_red");
			power(a).setStand(x);

			f.set(List.of("Keep Powers After Death", "keepStandOnDeath"), true);
			a.setHealth(0.0F);
			StandUniqueness.Events.onDeath(new LivingDeathEvent(a, a.damageSources().generic()));
			helper.assertTrue(!StandUniqueness.canPlayerGain(b, x.getId()), "A Stand kept on death must stay held");

			f.set(List.of("Keep Powers After Death", "keepStandOnDeath"), false);
			StandUniqueness.Events.onDeath(new LivingDeathEvent(a, a.damageSources().generic()));
			helper.assertTrue(StandUniqueness.canPlayerGain(b, x.getId()), "A death that takes the Stand must free it at once");

			ServerPlayer respawned = f.respawn(a);
			NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(respawned, a, true));
			helper.assertTrue(!power(respawned).hasPower() && f.registry.holding(a.getUUID()) == null
							&& StandHolders.get(f.server).getHeld(a.getUUID()) == null,
					"The respawn must leave no Stand and no record of one");
			power(b).setStand(x);
			helper.assertTrue(power(b).getPowerType() == x, "B must get the Stand A lost");
		}
		helper.succeed();
	}

	/** R2-loan: during a temporary loan both the borrowed Stand and the reserved one are the borrower's. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule2TemporaryLoanHoldsBothStands(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueLoanA");
			ServerPlayer b = f.join("UniqueLoanB");
			StandType x = f.type("the_world");
			StandType y = f.type("star_platinum");
			StandType z = f.type("crazy_diamond");
			power(a).setStand(y);
			var loan = StandPowerTransitions.beginTemporaryLoan(power(a), new StandInstance(x), f.context(a));
			helper.assertTrue(loan.applied() && power(a).getPowerType() == x, "A could not borrow a free Stand");
			helper.assertTrue(!StandUniqueness.canPlayerGain(b, x.getId()) && !StandUniqueness.canPlayerGain(b, y.getId()),
					"B must be refused both the borrowed and the reserved Stand");
			power(b).setStand(z);
			helper.assertTrue(StandPowerTransitions.beginTemporaryLoan(power(b), new StandInstance(y), f.context(b)).status()
					== Status.VETOED && power(b).getPowerType() == z, "B borrowed the Stand A's loan reserves");
			helper.assertTrue(StandPowerTransitions.restoreTemporaryLoan(power(a), loan.token(), f.context(a)).applied()
					&& power(a).getPowerType() == y, "The restore of A's own Stand was refused");
			helper.assertTrue(StandUniqueness.canPlayerGain(b, x.getId()) && !StandUniqueness.canPlayerGain(b, y.getId()),
					"After the restore the borrowed Stand is free and the original A's again");
		}
		helper.succeed();
	}

	/** R2-family and R3-evolve: forms and evolutions are one Stand, a player's own never refused; STAND_ID splits them. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule2FamiliesAreOneStand(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueFamilyA");
			ServerPlayer b = f.join("UniqueFamilyB");
			StandType x = f.type("star_platinum");
			StandType y = f.type("crazy_diamond");
			StandType z = f.type("hierophant_green");
			f.families(Map.of(JojoMod.resLoc("gametest_pair"), new StandFamilies.Declared(List.of(x.getId(), y.getId()), true),
					JojoMod.resLoc("gametest_free"), new StandFamilies.Declared(List.of(z.getId()), false)));
			power(a).setStand(x);
			helper.assertTrue(!StandUniqueness.canPlayerGain(b, y.getId()), "Another form of A's Stand must be refused to B");
			helper.assertTrue(StandPowerTransitions.replace(power(a), x.getId(), new StandInstance(y), f.context(a)).applied()
					&& power(a).getPowerType() == y, "A's own evolution must pass");
			power(a).setStand(x);
			helper.assertTrue(power(a).getPowerType() == x, "A's own form change must pass the last check");
			f.set(uniqueness("standIdentity"), Identity.STAND_ID);
			helper.assertTrue(StandUniqueness.canPlayerGain(b, y.getId()) && !StandUniqueness.canPlayerGain(b, x.getId()),
					"STAND_ID must compare ids only");
			f.set(uniqueness("standIdentity"), Identity.FAMILY);
			power(a).setStand(z);
			helper.assertTrue(StandUniqueness.canPlayerGain(b, z.getId()) && StandUniquenessApi.canMobGain(f.server, z.getId(),
					MobStandSource.SPAWN), "A family with unique false must be out of both rules");
		}
		helper.succeed();
	}

	/** R3-grandfather: players who share a Stand keep it; whoever moves on cannot come back while the other holds it. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule3DuplicatesStayUntilOneHolderChanges(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			ServerPlayer a = f.join("UniqueDuplicateA");
			ServerPlayer b = f.join("UniqueDuplicateB");
			StandType x = f.type("silver_chariot");
			StandType y = f.type("gold_experience");
			StandType z = f.type("magicians_red");
			f.families(Map.of(JojoMod.resLoc("gametest_line"), new StandFamilies.Declared(List.of(x.getId(), y.getId()), true)));
			power(a).setStand(x);
			power(b).setStand(x);
			helper.assertTrue(power(a).getPowerType() == x && power(b).getPowerType() == x, "the setting off allows the duplicate");
			f.mode(ONE_PLAYER_EACH);
			helper.assertTrue(power(a).getPowerType() == x && power(b).getPowerType() == x
							&& StandUniqueness.duplicates(f.server).get(StandFamilies.identityOf(x.getId())).size() == 2,
					"Both duplicate holders keep the Stand and the registry lists them");
			helper.assertTrue(f.run(b, 2, "stand_registry duplicates") == 1, "The duplicates command must list one family");
			helper.assertTrue(StandUniquenessApi.exactStandRefusal(b, y.getId()).isEmpty(),
					"Another holder of the base form must not block an unheld exact destination");
			helper.assertTrue(StandPowerTransitions.replace(power(b), x.getId(), new StandInstance(y), f.context(b)).applied(),
					"A grandfathered duplicate must still evolve within its family");
			helper.assertTrue(StandUniquenessApi.refusal(a, y.getId()).isEmpty()
							&& StandUniquenessApi.exactStandRefusal(a, y.getId()).isPresent(),
					"The exact destination check must find the holder without removing the family's normal exemption");

			power(a).setStand(z);
			helper.assertTrue(power(a).getPowerType() == z, "A could not change to a free Stand");
			ItemStack disc = StandDiscItem.withStand(new StandInstance(x));
			a.setItemInHand(InteractionHand.MAIN_HAND, disc);
			helper.assertTrue(disc.use(helper.getLevel(), a, InteractionHand.MAIN_HAND).getResult() == InteractionResult.FAIL
							&& power(a).getPowerType() == z && disc.getCount() == 1,
					"A dropped the shared Stand and must not get it back by disc while B holds it");
			helper.assertTrue(f.run(a, 2, "stand give @s " + x.getId() + " true") == 0 && power(a).getPowerType() == z,
					"... nor by command");

			power(b).setStand(null);
			helper.assertTrue(StandUniquenessApi.exactStandRefusal(a, y.getId()).isEmpty(),
					"Normal loss must release the exact destination");
			power(a).setStand(x);
			helper.assertTrue(power(a).getPowerType() == x, "Once B let it go A must get it");
		}
		helper.succeed();
	}

	/** WS-bound and Boy II Man's custody: a reserved Stand is its owner's, until he moves on or it is released. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void reservationsKeepAStandForItsOwner(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueReserveA");
			ServerPlayer b = f.join("UniqueReserveB");
			List<StandType> pool = f.arrowPool(2);
			StandType x = pool.get(0);
			StandType y = pool.get(1);
			power(a).setStand(x);
			helper.assertTrue(StandPowerTransitions.extract(power(a), x.getId()).applied() && !power(a).hasPower(),
					"Could not take A's Stand onto a disc");
			StandUniquenessApi.reserve(a, x.getId(), "rotp_gametest:bound_disc");
			for (int i = 0; i < 16; i++) {
				helper.assertTrue(StandUtil.randomStandOrError(b, b.getRandom()).left().orElse(null) == y,
						"B's Arrow rolled the Stand A's bound disc reserves");
			}
			helper.assertTrue(!StandUniquenessApi.canMobGain(f.server, x.getId(), MobStandSource.SPAWN),
					"A reserved Stand must keep mobs from it too");
			helper.assertTrue(StandPowerTransitions.insert(power(a), new StandInstance(x), f.context(a)).applied(),
					"The owner's restore of his reserved Stand was refused");
			helper.assertTrue(StandUniquenessApi.release(f.server, a.getUUID(), "rotp_gametest:bound_disc"),
					"The reservation was not there to release");

			// a new Stand of another family ends what he reserved before
			StandPowerTransitions.extract(power(a), x.getId());
			StandUniquenessApi.reserve(a, x.getId(), "rotp_gametest:bound_disc");
			power(a).setStand(y);
			helper.assertTrue(StandUniqueness.canPlayerGain(b, x.getId()), "A moved on to another Stand and still reserves the old one");
		}
		helper.succeed();
	}

	/** Until R778 a server turned rule 2 off by multiplayerMode NEVER: it stays off, and is the server's to turn on again. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule2TurnedOffByTheOldSettingStaysOff(GameTestHelper helper) throws IOException {
		Path directory = Files.createTempDirectory("rotp_old_settings");
		Path file = directory.resolve(JojoMod.MOD_ID + "-common.toml");
		String of = "[\"Stand settings\".\"Stand uniqueness\"]\n\t# by hand\n\tuniquePlayerStands = true\n\tmultiplayerMode = \"%s\"\n";
		try {
			StandUniquenessOldSettings.migrate(directory);
			Files.writeString(file, of.formatted("AUTO"));
			StandUniquenessOldSettings.migrate(directory);
			helper.assertTrue(Files.readString(file).equals(of.formatted("AUTO")), "A server that had the rule on had its settings written anew");

			Files.writeString(file, of.formatted("NEVER"));
			StandUniquenessOldSettings.migrate(directory);
			CommentedConfig carried = new TomlParser().parse(Files.readString(file));
			helper.assertTrue(Boolean.FALSE.equals(carried.get(uniqueness("uniquePlayerStands")))
							&& !carried.contains(uniqueness("multiplayerMode")),
					"The rule that was off is on, or the old setting is still there: " + Files.readString(file));
		}
		finally {
			Files.deleteIfExists(file);
			Files.delete(directory);
		}
		helper.succeed();
	}

	/** R1-spawn, R1-change, R1-singleplayer and R1-player-may-take-mob's, through the API the creatures add-on calls. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule1MobsNeverRollAStandAPlayerHolds(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			ServerPlayer a = f.join("UniqueMobsA");
			ServerPlayer b = f.join("UniqueMobsB");
			StandType x = f.type("star_platinum");
			StandType y = f.type("crazy_diamond");
			power(a).setStand(x);
			helper.assertTrue(StandUniquenessApi.filterForMob(f.server, List.of(x), MobStandSource.SPAWN).isEmpty()
							&& StandUniquenessApi.filterForMob(f.server, List.of(x, y), MobStandSource.SPAWN).equals(List.of(y))
							&& !StandUniquenessApi.canMobGain(f.server, x.getId(), MobStandSource.ARROW),
					"With uniquePlayerStands off a mob must still not roll the Stand A holds");
			helper.assertTrue(!StandUniquenessApi.canMobGain(f.server, x.getId(), MobStandSource.RANDOM_COMMAND)
							&& !StandUniquenessApi.canMobGain(f.server, x.getId(), MobStandSource.STAND_ABILITY)
							&& StandUniquenessApi.canMobGain(f.server, x.getId(), MobStandSource.LIFEFORM_COPY),
					"Every way to a Stand follows rule 1, but for a copy, which is no second user");

			power(a).setStand(y);
			helper.assertTrue(StandUniquenessApi.canMobGain(f.server, x.getId(), MobStandSource.SPAWN)
							&& !StandUniquenessApi.canMobGain(f.server, y.getId(), MobStandSource.SPAWN),
					"A's change must free the old Stand for mobs and keep them from the new one");
			f.set(uniqueness("mobsAvoidPlayerStands"), false);
			helper.assertTrue(StandUniquenessApi.canMobGain(f.server, y.getId(), MobStandSource.SPAWN), "rule 1 off must not filter");
			f.set(uniqueness("mobsAvoidPlayerStands"), true);

			// a creature that is in no world yet keeps its Stand from nobody; for one that is, see CreatureStandsGameTests
			f.mode(ONE_PLAYER_EACH);
			LivingEntity mob = EntityType.VILLAGER.create(helper.getLevel());
			try (var creatures = GameTestStandUsers.counted(f.server)) {
				power(mob).setStand(x);
				helper.assertTrue(power(mob).getPowerType() == x && StandUniqueness.canPlayerGain(b, x.getId()),
						"A creature nobody can meet keeps its Stand from a player");
			}
			finally {
				mob.discard();
			}
		}
		helper.succeed();
	}

	/** R1-coco and the kid: a fixed Stand a player holds is not given. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void rule1FixedStandMobsDoNotGetAHeldStand(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			ServerPlayer a = f.join("UniqueFixedA");
			ServerLevel level = helper.getLevel();
			List<LivingEntity> mobs = new ArrayList<>();
			try {
				power(a).setStand(ModStands.MR_PRESIDENT.get());
				LivingEntity turtle = f.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), mobs);
				helper.assertFalse(StandArrowItem.onPiercedByArrow(turtle, new ItemStack(ModItems.STAND_ARROW.get()), level,
								Optional.empty()) || turtle.hasEffect(ModStatusEffects.STAND_VIRUS),
						"An Arrow must not make a Coco Jumbo of a player's Mr. President, nor a random Stand user");
				helper.assertFalse(StandArrowItem.giveStand(level, turtle, ModStands.MR_PRESIDENT.get()),
						"The grant at the end of a virus must check Mr. President again");
				power(a).setStand(ModStands.BOY_II_MAN.get());
				helper.assertTrue(StandArrowItem.onPiercedByArrow(turtle, new ItemStack(ModItems.STAND_ARROW.get()), level,
						Optional.empty()), "Mr. President is free, and the turtle does not get its Arrow");
				RockPaperScissorsKidEntity kid = (RockPaperScissorsKidEntity) f.mob(ModEntityTypes.RPS_KID.get(), mobs);
				kid.finalizeSpawn(level, level.getCurrentDifficultyAt(kid.blockPosition()), MobSpawnType.SPAWN_EGG, null);
				helper.assertTrue(!power(kid).hasPower(), "A kid must not get the Boy II Man a player holds");
				power(a).setStand(null);
				RockPaperScissorsKidEntity free = (RockPaperScissorsKidEntity) f.mob(ModEntityTypes.RPS_KID.get(), mobs);
				free.finalizeSpawn(level, level.getCurrentDifficultyAt(free.blockPosition()), MobSpawnType.SPAWN_EGG, null);
				helper.assertTrue(power(free).getPowerType() == ModStands.BOY_II_MAN.get(), "A kid must get a free Boy II Man");
			}
			finally {
				mobs.forEach(LivingEntity::discard);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowRefusesBeforeDamageOrWear(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			f.set(uniqueness("mobsAvoidPlayerStands"), true);
			f.set(uniqueness("fixedStandMobsWhenBlocked"), FixedStandMobPolicy.SKIP);
			TestPlayer shooter = f.join("CocoArcher");
			ServerPlayer holder = f.join("PresidentHolder");
			power(holder).setStand(ModStands.MR_PRESIDENT.get());
			List<LivingEntity> mobs = new ArrayList<>();
			try {
				LivingEntity turtle = f.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), mobs);
				turtle.setHealth(2);
				ItemStack ammo = new ItemStack(ModItems.STAND_ARROW.get());
				ammo.setDamageValue(ammo.getMaxDamage() - 1);
				CocoTestArrow arrow = new CocoTestArrow(shooter, ammo);
				try {
					arrow.hit(turtle);
					helper.assertTrue(turtle.isAlive() && turtle.getHealth() == 2
									&& !turtle.isOnFire() && !turtle.hasEffect(ModStatusEffects.STAND_VIRUS),
							"The held Stand must refuse the shot before damage or infection");
					helper.assertTrue(arrow.isRemoved() && shooter.getInventory().contains(
									returned -> ItemStack.isSameItemSameComponents(ammo, returned)),
							"The refused shot must return the original undamaged Arrow instance");
					assertCocoMessage(helper, shooter, "held");
				}
				finally {
					arrow.discard();
				}
			}
			finally {
				mobs.forEach(LivingEntity::discard);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowPreservesTheSeededFiftyFivePercentRoll(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			TestPlayer shooter = f.join("CocoArcher");
			for (boolean expectedGrant : new boolean[] { true, false }) {
				LivingEntity turtle = shootAtCoco(helper, f, shooter, 20, 0);
				try {
					var virus = turtle.getEffect(ModStatusEffects.STAND_VIRUS);
					helper.assertTrue(virus != null && virus.getAmplifier() == 3, "A plain Arrow must apply virus IV");
					turtle.setHealth(7.5F);
					// The first floats for these seeds fall immediately below and above 0.55.
					turtle.getRandom().setSeed(expectedGrant ? 14565 : 14564);
					tick(turtle, 10);
					helper.assertTrue(StandUtil.isEntityStandUser(turtle) == expectedGrant
									&& turtle.isAlive() == expectedGrant,
							"The plain Arrow must resolve at the original 55% survival threshold");
					// a death is seen, so nothing is said of it
					assertCocoMessages(helper, shooter, expectedGrant ? List.of("awakened") : List.of());
				}
				finally {
					turtle.discard();
				}
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowReportsFailedRollAndSurvival(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			TestPlayer shooter = f.join("CocoArcher");
			LivingEntity turtle = shootAtCoco(helper, f, shooter, 60, 0);
			try {
				turtle.getRandom().setSeed(14564);
				turtle.removeEffect(ModStatusEffects.STAND_VIRUS);
				tick(turtle, 2);
				helper.assertTrue(turtle.isAlive() && !StandUtil.isEntityStandUser(turtle),
						"The turtle must survive a failed roll when it has enough health");
				assertCocoMessage(helper, shooter, "not_chosen");
			}
			finally {
				turtle.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowSaysNothingOfALethalImpact(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			TestPlayer shooter = f.join("CocoArcher");
			LivingEntity turtle = shootAtCoco(helper, f, shooter, 2, 0);
			try {
				helper.assertTrue(!turtle.isAlive() && !turtle.hasEffect(ModStatusEffects.STAND_VIRUS),
						"The impact can kill before infection");
				assertCocoMessages(helper, shooter, List.of());
			}
			finally {
				turtle.discard();
			}
		}
		helper.succeed();
	}

	// a copy outside the world (King Crimson's Epitaph, EntitySimulations): the real shooter hears nothing of it
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowTellsNothingOfACopy(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_coco_arrow");
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			TestPlayer shooter = f.join("CocoArcher");
			List<LivingEntity> turtles = new ArrayList<>();
			LivingEntity copy = f.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), turtles);
			LivingEntity real = f.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), turtles);
			try {
				for (LivingEntity turtle : turtles) {
					turtle.setHealth(60);
					hitCoco(shooter, turtle, new ItemStack(ModItems.STAND_ARROW.get()));
					helper.assertTrue(turtle.hasEffect(ModStatusEffects.STAND_VIRUS), "Setup: the first impact did not infect");
					turtle.invulnerableTime = 0;
				}
				EntitySimulations.register(rule, entity -> entity == copy);
				try {
					hitCoco(shooter, copy, new ItemStack(ModItems.STAND_ARROW.get()));
				}
				finally {
					EntitySimulations.unregister(rule);
				}
				helper.assertTrue(shooter.cocoMessages.isEmpty(), "The shooter was told of a copy's infection: " + shooter.cocoMessages);

				hitCoco(shooter, real, new ItemStack(ModItems.STAND_ARROW.get()));
				assertCocoMessage(helper, shooter, "already_infected");
			}
			finally {
				turtles.forEach(LivingEntity::discard);
			}
		}
		helper.succeed();
	}

	// a player's copy outside the world has his UUID: its Stand changes neither the taken count nor his registry entry
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aPlayersCopyLeavesTheTakenCountAndTheRegistryAlone(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_player_stand");
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			TestPlayer copy = f.join("UniqueCopy");
			StandType stand = f.type("star_platinum");
			StandHolders holders = StandHolders.get(f.server);
			EntitySimulations.register(rule, entity -> entity == copy);
			try {
				helper.assertTrue(StandPowerTransitions.insert(power(copy), new StandInstance(stand)).status() == Status.APPLIED,
						"Setup: the copy did not get Star Platinum");
			}
			finally {
				EntitySimulations.unregister(rule);
			}
			helper.assertTrue(holders.getHeld(copy.getUUID()) == null && equipped(f, copy) == null,
					"A player's copy changed the world's records: taken count " + holders.getHeld(copy.getUUID())
							+ ", registry " + f.registry.holding(copy.getUUID()));

			StandUtil.trackTakenStand(copy, stand);
			StandUniqueness.sync(copy);
			helper.assertTrue(stand.getId().equals(holders.getHeld(copy.getUUID())) && stand.getId().equals(equipped(f, copy)),
					"Setup: the same player, not simulated, was not recorded: taken count " + holders.getHeld(copy.getUUID())
							+ ", registry " + f.registry.holding(copy.getUUID()));
		}
		helper.succeed();
	}

	// Boy II Man's custody of a whole Stand: a copy of the effect on a copy of its user ends without the loser's reservation
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aCopysCustodyEndsWithoutTheLosersReservation(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_custody");
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			TestPlayer loser = f.join("CustodyLoser");
			StandType stand = f.type("star_platinum");
			FakePlayer winnerCopy = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "CustodyWinnerCopy"));
			FakePlayer winner = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "CustodyWinner"));
			try {
				StandUniqueness.reserve(loser, stand.getId(), BoyIIManStandPartTakenEffect.CUSTODY_KEY);
				helper.assertTrue(inCustody(f, loser), "Setup: the custody was not reserved");
				BoyIIManStandPartTakenEffect copied = new BoyIIManStandPartTakenEffect(new StandInstance(stand));
				copied.withTarget(loser);
				power(winnerCopy).userStandEffects.addEffect(copied);
				EntitySimulations.register(rule, entity -> entity == winnerCopy);
				try {
					power(winnerCopy).userStandEffects.removeEffect(copied);
				}
				finally {
					EntitySimulations.unregister(rule);
				}
				helper.assertTrue(copied.isStopped() && inCustody(f, loser),
						"A copy's custody effect released the real loser's reservation");

				BoyIIManStandPartTakenEffect custody = new BoyIIManStandPartTakenEffect(new StandInstance(stand));
				custody.withTarget(loser);
				power(winner).userStandEffects.addEffect(custody);
				power(winner).userStandEffects.removeEffect(custody);
				helper.assertTrue(!inCustody(f, loser), "Setup: the end of a real custody kept the reservation");
			}
			finally {
				winnerCopy.discard();
				winner.discard();
			}
		}
		helper.succeed();
	}

	@Nullable
	private static ResourceLocation equipped(Fixture f, ServerPlayer player) {
		PlayerStandRegistry.Holding holding = f.registry.holding(player.getUUID());
		return holding != null ? holding.equipped() : null;
	}

	private static boolean inCustody(Fixture f, ServerPlayer player) {
		PlayerStandRegistry.Holding holding = f.registry.holding(player.getUUID());
		return holding != null && holding.reservations().stream()
				.anyMatch(reservation -> reservation.key().equals(BoyIIManStandPartTakenEffect.CUSTODY_KEY));
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowVirusInhibitionRaisesTheOddsWithoutAWord(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			TestPlayer shooter = f.join("CocoArcher");
			LivingEntity turtle = shootAtCoco(helper, f, shooter, 20, 3);
			try {
				var virus = turtle.getEffect(ModStatusEffects.STAND_VIRUS);
				helper.assertTrue(virus != null && virus.getAmplifier() == 0,
						"Virus Inhibition III reduces infection to level I");
				assertCocoMessages(helper, shooter, List.of());
				turtle.setHealth(1.5F);
				turtle.getRandom().setSeed(14564);
				tick(turtle, 10);
				helper.assertTrue(StandUtil.isEntityStandUser(turtle) && turtle.isAlive(),
						"Virus Inhibition III still allows awakening on a roll that fails with a plain Arrow");
				assertCocoMessage(helper, shooter, "awakened");
			}
			finally {
				turtle.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoCrazyDiamondWoundDoesNotSendAnArrowOutcome(GameTestHelper helper) throws ReflectiveOperationException {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			TestPlayer user = f.join("CocoCrazyDiamond");
			LivingEntity turtle = f.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), new ArrayList<>());
			try {
				turtle.setHealth(2);
				Method applyItemEffect = CrazyDLeaveObjectPunchEffect.class.getDeclaredMethod(
						"applyItemEffect", LivingEntity.class, ItemStack.class, LivingEntity.class);
				applyItemEffect.setAccessible(true);
				boolean applied = (boolean) applyItemEffect.invoke(null, turtle,
						new ItemStack(ModItems.STAND_ARROW.get()), user);
				helper.assertTrue(applied && !turtle.isAlive(), "Leave Object Punch must land the lethal Arrow-item wound");
				helper.assertTrue(user.cocoMessages.isEmpty(), "Crazy Diamond sent an Arrow outcome: " + user.cocoMessages);
			}
			finally {
				turtle.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowIsSilentWhenImpactDoesNotLand(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			TestPlayer shooter = f.join("CocoArcher");
			LivingEntity turtle = f.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), new ArrayList<>());
			try {
				turtle.setHealth(20);
				turtle.setInvulnerable(true);
				hitCoco(shooter, turtle, new ItemStack(ModItems.STAND_ARROW.get()));
				helper.assertTrue(turtle.getHealth() == 20 && !turtle.hasEffect(ModStatusEffects.STAND_VIRUS),
						"The rejected impact must neither hurt nor infect the turtle");
				helper.assertTrue(shooter.cocoMessages.isEmpty(), "A rejected impact sent an outcome: " + shooter.cocoMessages);
			}
			finally {
				turtle.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowReportsAnExistingInfection(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			TestPlayer shooter = f.join("CocoArcher");
			LivingEntity turtle = shootAtCoco(helper, f, shooter, 60, 0);
			try {
				var virus = turtle.getEffect(ModStatusEffects.STAND_VIRUS);
				float health = turtle.getHealth();
				turtle.invulnerableTime = 0;
				hitCoco(shooter, turtle, new ItemStack(ModItems.STAND_ARROW.get()));
				helper.assertTrue(turtle.getHealth() < health && virus != null && turtle.getEffect(ModStatusEffects.STAND_VIRUS) == virus,
						"The second impact must land without replacing the running infection");
				assertCocoMessage(helper, shooter, "already_infected");
			}
			finally {
				turtle.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowReportsAnAlreadyAwakenedTurtle(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			f.set(uniqueness("mobsAvoidPlayerStands"), true);
			f.set(uniqueness("fixedStandMobsWhenBlocked"), FixedStandMobPolicy.SKIP);
			TestPlayer shooter = f.join("CocoArcher");
			LivingEntity turtle = f.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), new ArrayList<>());
			try {
				power(turtle).setStand(ModStands.MR_PRESIDENT.get());
				power(f.join("PresidentHolder")).setStand(ModStands.MR_PRESIDENT.get());
				turtle.setHealth(20);
				hitCoco(shooter, turtle, new ItemStack(ModItems.STAND_ARROW.get()));
				helper.assertTrue(turtle.getHealth() < 20 && turtle.isAlive()
								&& power(turtle).getPowerType() == ModStands.MR_PRESIDENT.get()
								&& !turtle.hasEffect(ModStatusEffects.STAND_VIRUS),
						"The shot must still land on an awakened turtle, without changing its Stand or reinfecting it");
				assertCocoMessage(helper, shooter, "already_awakened");
			}
			finally {
				turtle.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void cocoArrowRefusesAtTheLethalVirusTick(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, PLAYERS_MAY_SHARE)) {
			f.set(uniqueness("mobsAvoidPlayerStands"), true);
			f.set(uniqueness("fixedStandMobsWhenBlocked"), FixedStandMobPolicy.SKIP);
			TestPlayer shooter = f.join("CocoArcher");
			LivingEntity turtle = shootAtCoco(helper, f, shooter, 20, 0);
			try {
				helper.assertTrue(turtle.hasEffect(ModStatusEffects.STAND_VIRUS), "The uncontested shot must infect Coco Jumbo");
				power(f.join("PresidentHolder")).setStand(ModStands.MR_PRESIDENT.get());
				turtle.setHealth(7.5F);
				turtle.getRandom().setSeed(14564);
				tick(turtle, 10);
				helper.assertTrue(turtle.isAlive() && turtle.getHealth() == 7.5F
								&& !StandUtil.isEntityStandUser(turtle) && !turtle.hasEffect(ModStatusEffects.STAND_VIRUS),
						"A player taking Mr. President before resolution must end the virus without granting or hurting");
				assertCocoMessage(helper, shooter, "held");
			}
			finally {
				turtle.discard();
			}
		}
		helper.succeed();
	}

	private static LivingEntity shootAtCoco(GameTestHelper helper, Fixture fixture, TestPlayer shooter,
			float health, int inhibitionLevel) {
		LivingEntity turtle = fixture.mob(ModEntityTypes.COCO_JUMBO_TURTLE.get(), new ArrayList<>());
		turtle.setHealth(health);
		ItemStack ammo = new ItemStack(ModItems.STAND_ARROW.get());
		if (inhibitionLevel > 0) {
			ammo.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
					.getHolderOrThrow(StandVirusActualEffect.VIRUS_INHIBITION), inhibitionLevel);
		}
		hitCoco(shooter, turtle, ammo);
		return turtle;
	}

	private static void hitCoco(TestPlayer shooter, LivingEntity turtle, ItemStack ammo) {
		CocoTestArrow arrow = new CocoTestArrow(shooter, ammo);
		try {
			arrow.hit(turtle);
		}
		finally {
			arrow.discard();
		}
	}

	private static void assertCocoMessage(GameTestHelper helper, TestPlayer shooter, String outcome) {
		assertCocoMessages(helper, shooter, List.of(outcome));
	}

	private static void assertCocoMessages(GameTestHelper helper, TestPlayer shooter, List<String> outcomes) {
		helper.assertTrue(shooter.cocoMessages.equals(outcomes.stream().map("coco_jumbo.arrow."::concat).toList()),
				"Expected Coco Jumbo Arrow outcomes " + outcomes + ", got " + shooter.cocoMessages);
		shooter.cocoMessages.clear();
	}

	private static final class CocoTestArrow extends StandArrowEntity {
		CocoTestArrow(ServerPlayer shooter, ItemStack ammo) {
			super(shooter, shooter.serverLevel(), ammo.copy(), null);
			pickup = Pickup.ALLOWED;
			setBaseDamage(16);
			setDeltaMovement(1, 0, 0);
		}

		void hit(LivingEntity target) {
			onHitEntity(new EntityHitResult(target));
		}
	}

	/** Persist and the shipped families: the registry survives a save, seeds from the taken record, the data is the owner's. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void registryPersistsAndTheShippedFamiliesAreTheOwners(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniquePersistA");
			StandType x = f.type("gold_experience");
			StandType y = f.type("silver_chariot");
			power(a).setStand(x);
			StandUniquenessApi.reserve(a, y.getId(), "rotp_gametest:persist");
			CompoundTag saved = f.registry.save(new CompoundTag(), helper.getLevel().registryAccess());
			PlayerStandRegistry loaded = PlayerStandRegistry.load(saved, helper.getLevel().registryAccess());
			helper.assertTrue(loaded.snapshot().holdings().equals(f.registry.snapshot().holdings())
							&& loaded.holding(a.getUUID()).equipped().equals(x.getId())
							&& loaded.holding(a.getUUID()).reservations().size() == 1,
					"The registry did not survive a save and load");

			UUID real = UUID.randomUUID();
			UUID fake = UUID.randomUUID();
			PlayerStandRegistry seeded = new PlayerStandRegistry();
			helper.assertTrue(seeded.seedFrom(Map.of(real, x.getId(), fake, y.getId()), real::equals, 1L) == 1
							&& x.getId().equals(seeded.holding(real).equipped()) && seeded.holding(fake) == null,
					"Seeding must import the real players the taken record names and skip the others");
		}

		ResourceLocation dio = id("jojo_ripples:the_world");
		assertSame(helper, "DIO's The World line", dio, id("rotp_ova_addon:the_world_ova"), id("rotp_shadowtheworld:shadowtheworld"));
		assertSame(helper, "Pucci's line", id("rotp_whitesnake:whitesnake"), id("rotp_cm:cmoon"), id("cmoon_rm:cmoon"),
				id("rotp_mih:made_in_heaven"));
		assertSame(helper, "Gold Experience Requiem", id("jojo_ripples:gold_experience"), id("geraddon:ger_stand"));
		assertSame(helper, "Silver Chariot Requiem", id("jojo_ripples:silver_chariot"), id("rotp_nextalbum:silver_chariot_requiem"));
		assertSame(helper, "Echoes' acts", id("rotp_echoes:echoes_act0"), id("rotp_echoes:echoes_act1"), id("rotp_echoes:echoes_act2"),
				id("rotp_echoes:echoes_act3"));
		assertSame(helper, "Tusk's acts", id("rotp_t:tusk"), id("rotp_t:tusk_act_2"), id("rotp_t:tusk_act_3"), id("rotp_t:tusk_act_4"));
		helper.assertTrue(!StandFamilies.identityOf(id("rotp_theworld:the_world")).equals(StandFamilies.identityOf(dio)),
				"The owner: DIO's and Diego's The World are parallel, two Stands");
		helper.assertTrue(!StandFamilies.identityOf(id("rotp_zkq:killer_queen")).equals(StandFamilies.identityOf(id("rotp_zkq8:killer_queen"))),
				"The owner: Killer Queen and Killer Queen (JoJolion) are parallel, two Stands");
		helper.assertTrue(StandFamilies.isExempt(id("rotp_mwp:debug_stand")) && !StandFamilies.isExempt(dio),
				"The Debug Stand is out of the rules, nothing else");

		JsonObject first = JsonParser.parseString("{\"members\": [\"a:one\", \"a:two\"]}").getAsJsonObject();
		JsonObject added = JsonParser.parseString("{\"members\": [\"b:three\"]}").getAsJsonObject();
		JsonObject replaced = JsonParser.parseString("{\"replace\": true, \"members\": [\"c:four\"]}").getAsJsonObject();
		helper.assertTrue(StandFamilies.read(List.of(first, added), "t").members().equals(List.of(id("a:one"), id("a:two"), id("b:three")))
						&& StandFamilies.read(List.of(first, replaced), "t").members().equals(List.of(id("c:four"))),
				"Packs must add to a family like to a tag, and replace start over");
		StandFamilies.Families merged = StandFamilies.build(Map.of(id("z:second"), new StandFamilies.Declared(List.of(id("a:two"), id("a:three")), true),
				id("y:first"), new StandFamilies.Declared(List.of(id("a:one"), id("a:two")), true)));
		helper.assertTrue(id("y:first").equals(merged.familyOfMember().get(id("a:three")))
						&& id("y:first").equals(merged.familyOfMember().get(id("a:one"))),
				"Families that share a member are one, named by the smaller id: " + merged.familyOfMember());
		helper.succeed();
	}

	/**
	 * The registry agrees with the players' data again once something restored that data behind its back, as a rewind of
	 * the whole world does: online players from their power, offline ones from their saved file.
	 */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void resyncRebuildsTheRegistryFromThePlayersData(GameTestHelper helper) throws IOException {
		try (Fixture f = new Fixture(helper, ONE_PLAYER_EACH)) {
			ServerPlayer a = f.join("UniqueResyncA");
			StandType x = f.type("star_platinum");
			StandType y = f.type("crazy_diamond");
			StandType z = f.type("hierophant_green");
			power(a).setStand(x);
			UUID offline = UUID.randomUUID();
			Path file = f.server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(offline + ".dat");
			try {
				NbtIo.writeCompressed(playerFile(y, z, 20.0F), file);
				f.registry.readFrom(new CompoundTag());
				helper.assertTrue(StandUniquenessApi.resyncFromPlayerData(f.server) >= 2
								&& x.getId().equals(f.registry.holding(a.getUUID()).equipped())
								&& y.getId().equals(f.registry.holding(offline).equipped())
								&& z.getId().equals(f.registry.holding(offline).loanReserved()),
						"The resync must rebuild the online player's entry and the offline one's from his file");
				helper.assertTrue(!StandUniqueness.canPlayerGain(a, y.getId()) && !StandUniqueness.canPlayerGain(a, z.getId()),
						"The resynced offline holder must block again");

				NbtIo.writeCompressed(playerFile(null, null, 20.0F), file);
				StandUniquenessApi.resyncFromPlayerData(f.server);
				helper.assertTrue(f.registry.holding(offline) == null && StandUniqueness.canPlayerGain(a, y.getId()),
						"A file restored without the Stand must free it");

				f.set(List.of("Keep Powers After Death", "keepStandOnDeath"), true);
				NbtIo.writeCompressed(playerFile(y, null, 0.0F), file);
				StandUniquenessApi.resyncFromPlayerData(f.server);
				helper.assertTrue(f.registry.holding(offline) != null && y.getId().equals(f.registry.holding(offline).equipped()),
						"A file saved on the death screen keeps a Stand that stays on death");
				f.set(List.of("Keep Powers After Death", "keepStandOnDeath"), false);
				StandUniquenessApi.resyncFromPlayerData(f.server);
				helper.assertTrue(f.registry.holding(offline) == null,
						"A file saved on the death screen with a Stand that does not stay holds none");
				helper.assertTrue(f.run(a, 3, "stand_registry resync") >= 0 && f.run(a, 2, "stand_registry resync") < 0,
						"The resync command must run for level 3 only");
			}
			finally {
				Files.deleteIfExists(file);
			}
		}
		helper.succeed();
	}

	private static CompoundTag playerFile(@Nullable StandType equipped, @Nullable StandType reserved, float health) {
		CompoundTag power = new CompoundTag();
		if (equipped != null) {
			CompoundTag stand = new CompoundTag();
			stand.putString("stand_type", equipped.getId().toString());
			power.put("StandInstance", stand);
		}
		if (reserved != null) {
			CompoundTag original = new CompoundTag();
			original.putString("stand_type", reserved.getId().toString());
			CompoundTag loan = new CompoundTag();
			loan.put("OriginalStand", original);
			power.put("TemporaryStandLoan", loan);
		}
		CompoundTag attachments = new CompoundTag();
		attachments.put(JojoMod.resLoc("stand_power").toString(), power);
		CompoundTag saved = new CompoundTag();
		saved.put("neoforge:attachments", attachments);
		saved.putFloat("Health", health);
		return saved;
	}

	private static void assertSame(GameTestHelper helper, String what, ResourceLocation... ids) {
		ResourceLocation family = StandFamilies.identityOf(ids[0]);
		for (ResourceLocation id : ids) {
			helper.assertTrue(StandFamilies.identityOf(id).equals(family),
					what + " must be one Stand: " + id + " is " + StandFamilies.identityOf(id) + ", " + ids[0] + " is " + family);
		}
	}

	private static ResourceLocation id(String id) {
		return ResourceLocation.parse(id);
	}

	private static StandPower power(LivingEntity entity) {
		return PowerClass.STAND.attachGet(entity);
	}

	private static boolean isRefusal(Either<StandType, Component> roll, String key) {
		return roll.right().map(message -> message.getContents() instanceof TranslatableContents text && key.equals(text.getKey()))
				.orElse(false);
	}

	private static void tick(LivingEntity entity, int ticks) {
		for (int i = 0; i < ticks; i++) {
			entity.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get()).onTick();
		}
	}

	static List<String> uniqueness(String key) {
		return List.of("Stand settings", "Stand uniqueness", key);
	}

	/**
	 * Real server players (no fake ones, which the rules ignore) on the server's list by UUID, as isCounted reads it, with
	 * a connection that drops packets. The registry starts empty and everything goes back at close: the gametest world is
	 * kept between runs.
	 */
	static final class Fixture implements AutoCloseable {
		final GameTestHelper helper;
		final MinecraftServer server;
		final PlayerStandRegistry registry;
		private final CompoundTag registryBefore;
		private final Map<UUID, ServerPlayer> byUuid;
		private final List<ServerPlayer> players = new ArrayList<>();
		private final Map<List<String>, Object> settingsBefore = new LinkedHashMap<>();
		private final GameTestStandUsers.AutoCloseableScope counted = GameTestStandUsers.playersCounted();

		@SuppressWarnings("unchecked")
		Fixture(GameTestHelper helper, boolean onePlayerEach) {
			this.helper = helper;
			server = helper.getLevel().getServer();
			registry = PlayerStandRegistry.get(server);
			registryBefore = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
			registry.readFrom(new CompoundTag());
			try {
				Field field = PlayerList.class.getDeclaredField("playersByUUID");
				field.setAccessible(true);
				byUuid = (Map<UUID, ServerPlayer>) field.get(server.getPlayerList());
			}
			catch (ReflectiveOperationException e) {
				throw new AssertionError("Could not reach PlayerList.playersByUUID", e);
			}
			mode(onePlayerEach);
		}

		TestPlayer join(String name) {
			return joinAsHost(name, null);
		}

		/** @param world what a single player world has saved of its host, whom a game test server does not have; null for a guest */
		TestPlayer joinAsHost(String name, @Nullable CompoundTag world) {
			TestPlayer player = new TestPlayer(helper, new GameProfile(UUID.randomUUID(), name), players.size());
			if (world != null) {
				player.load(world);
			}
			byUuid.put(player.getUUID(), player);
			players.add(player);
			if (world != null) {
				StandUniqueness.hostGoesOn(player, world);
			}
			PlayerEvent.PlayerLoggedInEvent login = new PlayerEvent.PlayerLoggedInEvent(player);
			StandUniqueness.Events.onLoggedIn(login);
			StandUtil.TakenStandEvents.onPlayerLoggedIn(login);
			return player;
		}

		void leave(ServerPlayer player) {
			StandUniqueness.Events.onLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(player));
			byUuid.remove(player.getUUID(), player);
		}

		/** The respawned entity of a player, on the list in his place as PlayerList.respawn leaves it. */
		ServerPlayer respawn(ServerPlayer player) {
			ServerPlayer respawned = new TestPlayer(helper, player.getGameProfile(), players.size());
			players.add(respawned);
			byUuid.put(player.getUUID(), respawned);
			return respawned;
		}

		LivingEntity mob(EntityType<? extends LivingEntity> type, List<LivingEntity> mobs) {
			LivingEntity mob = type.create(helper.getLevel());
			helper.assertTrue(mob != null, "Could not create " + type);
			mob.moveTo(helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)));
			mobs.add(mob);
			return mob;
		}

		StandType type(String path) {
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(path));
			helper.assertTrue(type != null, "Missing registered Stand " + path);
			return type;
		}

		/** Core arrow Stands with a weight; the pool is narrowed to them through bannedStands. */
		List<StandType> arrowPool(int count) {
			List<StandType> pool = StandUtil.standsForPlayerArrow()
					.filter(stand -> JojoMod.MOD_ID.equals(stand.getId().getNamespace()) && stand.getStandStats().getRandomWeight() > 0)
					.limit(count).toList();
			helper.assertTrue(pool.size() == count, "Fixture needs " + count + " arrow Stands");
			narrowPool(pool);
			return pool;
		}

		void narrowPool(List<StandType> allowed) {
			List<String> banned = new ArrayList<>();
			StandType.getAllEnabledStands().filter(stand -> !allowed.contains(stand))
					.forEach(stand -> banned.add(stand.getId().toString()));
			set(List.of("Stand settings", "bannedStands"), banned);
		}

		void mode(boolean onePlayerEach) {
			set(uniqueness("uniquePlayerStands"), onePlayerEach);
		}

		void families(Map<ResourceLocation, StandFamilies.Declared> declared) {
			StandFamilies.setForTests(StandFamilies.build(declared));
		}

		@SuppressWarnings("unchecked")
		<T> void set(List<String> path, T value) {
			ModConfigSpec.ConfigValue<T> spec = JojoModConfig.COMMON_SPEC.getValues().get(path);
			helper.assertTrue(spec != null, "No setting " + path);
			settingsBefore.putIfAbsent(path, spec.get());
			// memory only, put back at close; the file is never saved
			spec.set(value);
		}

		TransitionContext context(ServerPlayer actor) {
			return new TransitionContext(SOURCE, actor);
		}

		/** The command's result; -1 when it was refused as a syntax error or for its permission. */
		int run(ServerPlayer as, int permission, String command) {
			CommandSourceStack source = server.createCommandSourceStack().withEntity(as).withLevel(helper.getLevel())
					.withPermission(permission).withSuppressedOutput();
			try {
				return server.getCommands().getDispatcher().execute(JojoMod.MOD_ID + " " + command, source);
			}
			catch (CommandSyntaxException refused) {
				return -1;
			}
		}

		@Override
		@SuppressWarnings("unchecked")
		public void close() {
			StandFamilies.setForTests(null);
			StandHolders holders = StandHolders.get(server);
			for (ServerPlayer player : players) {
				StandPower power = StandPower.get(player);
				if (power != null && power.temporaryLoanId() != null) {
					StandPowerTransitions.abortTemporaryLoan(power);
				}
				if (byUuid.get(player.getUUID()) == player) {
					leave(player);
				}
				holders.setHeld(player.getUUID(), null);
				player.discard();
			}
			settingsBefore.forEach((path, value) ->
					((ModConfigSpec.ConfigValue<Object>) JojoModConfig.COMMON_SPEC.getValues().get(path)).set(value));
			counted.close();
			registry.readFrom(registryBefore);
		}
	}

	/** A real server player, not added to the level; its packets are dropped. */
	static final class TestPlayer extends ServerPlayer {
		final List<String> cocoMessages = new ArrayList<>();
		final List<Component> arrowMessages = new ArrayList<>();
		final List<String> heldMessages = new ArrayList<>();

		TestPlayer(GameTestHelper helper, GameProfile profile, int slot) {
			super(helper.getLevel().getServer(), helper.getLevel(), profile, ClientInformation.createDefault());
			this.connection = new SilentConnection(helper.getLevel(), this);
			Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + slot % 3, 2, 1)));
			moveTo(at.x, at.y, at.z);
		}

		@Override
		public void displayClientMessage(Component message, boolean actionBar) {
			if (actionBar && message.getContents() instanceof TranslatableContents contents) {
				if (contents.getKey().startsWith("coco_jumbo.arrow.")) {
					cocoMessages.add(contents.getKey());
				}
				else if (contents.getKey().startsWith("jojo.uniqueness.arrow_")) {
					arrowMessages.add(message.copy());
				}
				else if (contents.getKey().startsWith("jojo.uniqueness.held")) {
					heldMessages.add(contents.getKey());
				}
			}
		}
	}

	private static final class SilentConnection extends ServerGamePacketListenerImpl {
		SilentConnection(ServerLevel level, ServerPlayer player) {
			super(level.getServer(), openConnection(), player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		// as GameTestHelper.makeMockServerPlayerInLevel: a live channel, so channel lookups do not fail
		private static Connection openConnection() {
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			return connection;
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
		}
	}
}
