package rotp.core.gametest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandArrowPoolOverrides;
import rotp.core.core.JojoMod;
import rotp.core.init.SimpleTagKey;
import rotp.core.init.SimpleTagKey.LoadedTag;
import rotp.core.init.SimpleTagKey.SimpleTagType;
import rotp.core.init.SimpleTagLoader;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.SimpleTagSyncPacket;
import rotp.core.network.s2c.SimpleTagSyncPacket.TagValues;
import rotp.core.network.s2c.SimpleTagSyncPacket.TypeTags;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Either;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ripples tags (SimpleTagKey) from data packs: data/&lt;namespace&gt;/ripples_tags/&lt;type folder&gt;/&lt;tag&gt;.json in the
 * vanilla tag format, merged with the code's values, read again at /reload, sent to clients. The Arrow keeps its rules:
 * bannedStands and StandArrowPoolOverrides take out what a data pack lists. One batch: these tests change the tags every
 * test reads, each puts them back before it ends.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SimpleTagDatapackGameTests {
	private static final String BATCH = "rotp_simple_tags";
	private static final String STANDS = "stands";
	private static final String TAG_FOLDER = "jojo_ripples/ripples_tags/stands/gametest/";
	private static final String RELOAD_PACK = "rotp_simple_tags_reload";
	private static final ResourceLocation ARROW = JojoMod.resLoc("player_can_get_from_arrow");
	private static final ResourceLocation REMOTE_ONLY = JojoMod.resLoc("gametest/remote_only");
	private static final ResourceLocation OVERRIDE_OWNER = JojoMod.resLoc("gametest_simple_tags");
	private static final ResourceLocation SP = ModStands.STAR_PLATINUM.getId();
	private static final ResourceLocation CD = ModStands.CRAZY_DIAMOND.getId();
	private static final ResourceLocation HG = ModStands.HIEROPHANT_GREEN.getId();
	private static final ResourceLocation MR = ModStands.MAGICIANS_RED.getId();
	private static final ResourceLocation GE = ModStands.GOLD_EXPERIENCE.getId();
	private static final ResourceLocation TW = ModStands.THE_WORLD.getId();

	private SimpleTagDatapackGameTests() {}

	/** The fixture pack, read at the server start: on top of the code's values, unknown ids left out. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void dataPacksFillTheTagsOnTopOfTheCode(GameTestHelper helper) {
		expectLoaded(helper, SimpleTagFixtures.merge(), Set.of(SP, TW),
				"the code's Star Platinum and the pack's The World, without the optional and the required unknown id");
		expectLoaded(helper, SimpleTagFixtures.replace(), Set.of(CD), "a file with replace drops the code's values");
		expectLoaded(helper, SimpleTagFixtures.things(), Set.of(SimpleTagFixtures.FIRST_THING, SimpleTagFixtures.SECOND_THING),
				"every type loads, not only Stands");

		SimpleTagKey<StandType> arrow = ModStands.PLAYER_CAN_GET_FROM_ARROW;
		Set<ResourceLocation> code = arrow.getType().hardcodedValues(ARROW);
		helper.assertTrue(code != null && !code.isEmpty(), "the core's Arrow tag has its code list: " + code);
		expectLoaded(helper, arrow, code, "the core's Arrow tag is the code's list, no test pack in it");
		helper.assertTrue(!arrow.contains(TW) && StandUtil.standsForPlayerArrow().noneMatch(stand -> stand.getId().equals(TW)),
				"the core's The World stays out of the Arrow (owner decision 5c)");
		helper.succeed();
	}

	/** Packs in priority order, vanilla's way: replace, optional entries, references, NeoForge's remove; nothing throws. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void tagFilesFollowTheVanillaRules(GameTestHelper helper) {
		SimpleTagKey<StandType> layered = SimpleTagKey.create(StandType.class, JojoMod.resLoc("gametest/layered"));
		layered.add(ModStands.STAR_PLATINUM);
		layered.add(ModStands.HIEROPHANT_GREEN);
		SimpleTagType<StandType> stands = layered.getType();

		MemoryPack lower = new MemoryPack("mod/jojo_ripples", Map.of(
				TAG_FOLDER + "layered.json", "{\"values\": [\"jojo_ripples:crazy_diamond\","
						+ " {\"id\": \"rotp_gametest:optional_gone\", \"required\": false}, \"rotp_gametest:required_gone\"]}",
				TAG_FOLDER + "other.json", "{\"values\": [\"rotp_gametest:required_gone\", \"jojo_ripples:magicians_red\"]}"));
		MemoryPack upper = new MemoryPack("file/upper", Map.of(
				TAG_FOLDER + "layered.json", "{\"values\": [\"#jojo_ripples:gametest/other\","
						+ " {\"id\": \"#jojo_ripples:gametest/nowhere\", \"required\": false}, \"#jojo_ripples:gametest/missing\"],"
						+ " \"remove\": [\"jojo_ripples:hierophant_green\", \"rotp_gametest:never_there\"]}"));
		MemoryPack broken = new MemoryPack("file/broken", Map.of(TAG_FOLDER + "layered.json", "{\"values\": [ broken"));

		SimpleTagLoader.Built built = build(stands, lower, upper, broken);
		Set<ResourceLocation> values = valuesOf(built, stands, layered.getTagName());
		helper.assertTrue(values.equals(Set.of(SP, CD, MR)),
				"code SP and HG, the lower pack's CD, the referenced tag's MR, HG removed, the broken file skipped: " + values);
		List<String> warnings = built.warnings();
		helper.assertTrue(count(warnings, "rotp_gametest:required_gone") == 1,
				"a required unknown id is warned about once, though two files list it: " + warnings);
		helper.assertTrue(count(warnings, "#jojo_ripples:gametest/missing") == 1,
				"a required reference to a tag nobody declared is warned about: " + warnings);
		helper.assertTrue(warnings.size() == 2 && count(warnings, "optional_gone") == 0 && count(warnings, "nowhere") == 0
				&& count(warnings, "never_there") == 0, "optional entries and removals are skipped silently: " + warnings);

		MemoryPack top = new MemoryPack("file/top", Map.of(
				TAG_FOLDER + "layered.json", "{\"replace\": true, \"values\": [\"jojo_ripples:gold_experience\"]}"));
		Set<ResourceLocation> replaced = valuesOf(build(stands, lower, upper, broken, top), stands, layered.getTagName());
		helper.assertTrue(replaced.equals(Set.of(GE)), "replace on the top pack drops the lower packs and the code: " + replaced);
		helper.succeed();
	}

	/** /reload reads the data packs again: a new pack's ids come in, a removed pack's go; every player gets the new tags. */
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH)
	public static void reloadReadsTheDataPacksAgain(GameTestHelper helper) throws IOException {
		MinecraftServer server = helper.getLevel().getServer();
		PackRepository packs = server.getPackRepository();
		List<String> before = List.copyOf(packs.getSelectedIds());
		Path root = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve(RELOAD_PACK);
		SimpleTagKey<StandType> reloaded = SimpleTagKey.create(StandType.class, JojoMod.resLoc("gametest/reloaded"));
		helper.assertTrue(reloaded.values().isEmpty(), "no pack lists the tag yet: " + reloaded.values());
		FakePlayer online = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SimpleTagsReload"));
		RecordingConnection connection = new RecordingConnection(online);
		online.connection = connection;
		try {
			Path file = root.resolve("data/jojo_ripples/ripples_tags/stands/gametest/reloaded.json");
			Files.createDirectories(file.getParent());
			Files.writeString(root.resolve("pack.mcmeta"), "{\"pack\": {\"pack_format\": 48, \"description\": \"reload\"}}");
			Files.writeString(file, "{\"values\": [\"jojo_ripples:the_world\"]}");
			packs.reload();
			List<String> with = new ArrayList<>(before);
			with.add("file/" + RELOAD_PACK);
			// on the player list for this reload only: the reload's sync goes to every player there
			List<ServerPlayer> players = playerListOf(server);
			players.add(online);
			try {
				reload(server, with);
			}
			finally {
				players.remove(online);
			}
			helper.assertTrue(reloaded.values().equals(Set.of(TW)), "the reload took the new pack's file: " + reloaded.values());
			List<SimpleTagSyncPacket> sent = connection.payloads(SimpleTagSyncPacket.class);
			helper.assertTrue(sent.size() == 1 && Set.of(TW).equals(asMap(sent.get(0)).getOrDefault(STANDS, Map.of())
					.get(reloaded.getTagName())), "after the reload a player gets the new tags in one packet: " + sent);
			helper.assertTrue(SimpleTagFixtures.merge().values().equals(Set.of(SP, TW)),
					"and read the other packs again, merged with the code: " + SimpleTagFixtures.merge().values());

			deleteTree(root);
			packs.reload();
			reload(server, before);
			helper.assertTrue(reloaded.values().isEmpty(), "the pack taken away, its ids are gone: " + reloaded.values());
			helper.assertTrue(SimpleTagFixtures.merge().values().equals(Set.of(SP, TW)), "the rest stays");
		}
		finally {
			online.discard();
			if (Files.exists(root)) {
				deleteTree(root);
				packs.reload();
				reload(server, before);
			}
		}
		helper.succeed();
	}

	/** A joining player gets the server's tags in one packet (OnDatapackSyncEvent, which /reload fires for everyone). */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aJoiningPlayerGetsTheServersTags(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SimpleTagsJoin"));
		RecordingConnection connection = new RecordingConnection(player);
		player.connection = connection;
		try {
			NeoForge.EVENT_BUS.post(new OnDatapackSyncEvent(server.getPlayerList(), player));
			List<SimpleTagSyncPacket> sent = connection.payloads(SimpleTagSyncPacket.class);
			helper.assertTrue(sent.size() == 1, "one tags packet per sync, got " + sent.size());
			Map<String, Map<ResourceLocation, Set<ResourceLocation>>> tags = asMap(sent.get(0));
			Map<ResourceLocation, Set<ResourceLocation>> stands = tags.getOrDefault(STANDS, Map.of());
			helper.assertTrue(ModStands.PLAYER_CAN_GET_FROM_ARROW.values().equals(stands.get(ARROW)),
					"the Arrow tag as the server holds it: " + stands.get(ARROW));
			helper.assertTrue(Set.of(SP, TW).equals(stands.get(SimpleTagFixtures.merge().getTagName())),
					"a tag the data packs filled, with the code's values: " + stands.get(SimpleTagFixtures.merge().getTagName()));
			Map<ResourceLocation, Set<ResourceLocation>> things = tags.getOrDefault(SimpleTagFixtures.THINGS_FOLDER, Map.of());
			helper.assertTrue(Set.of(SimpleTagFixtures.FIRST_THING, SimpleTagFixtures.SECOND_THING)
					.equals(things.get(SimpleTagFixtures.things().getTagName())), "every type goes: " + tags.keySet());
		}
		finally {
			player.discard();
		}
		helper.succeed();
	}

	/** The packet's round trip: what a remote server sends is what the client's tags hold; a local server's changes nothing. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void theTagsReachTheClientCopy(GameTestHelper helper) {
		Map<SimpleTagType<?>, Map<ResourceLocation, LoadedTag>> loaded = loadedNow();
		Set<ResourceLocation> arrowBefore = ModStands.PLAYER_CAN_GET_FROM_ARROW.values();
		ResourceLocation merge = SimpleTagFixtures.merge().getTagName();
		SimpleTagSyncPacket remote = new SimpleTagSyncPacket(List.of(
				new TypeTags(STANDS, List.of(
						new TagValues(ARROW, List.of(GE)),
						new TagValues(merge, List.of(HG)),
						new TagValues(REMOTE_ONLY, List.of(CD)))),
				new TypeTags("rotp_gametest_unknown_folder", List.of(new TagValues(REMOTE_ONLY, List.of(SP))))));

		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		SimpleTagSyncPacket decoded;
		try {
			SimpleTagSyncPacket.STREAM_CODEC.encode(buf, remote);
			decoded = SimpleTagSyncPacket.STREAM_CODEC.decode(buf);
			helper.assertTrue(!buf.isReadable(), "the packet reads back all it wrote");
		}
		finally {
			buf.release();
		}
		helper.assertTrue(decoded.equals(remote), "the packet survives the wire: " + decoded);

		try {
			SimpleTagLoader.receive(decoded, true);
			helper.assertTrue(ModStands.PLAYER_CAN_GET_FROM_ARROW.values().equals(arrowBefore),
					"the integrated server's own client shares its tags: its packet changes nothing");

			SimpleTagLoader.receive(decoded, false);
			helper.assertTrue(ModStands.PLAYER_CAN_GET_FROM_ARROW.values().equals(Set.of(GE)),
					"a remote server's Arrow tag is the client's: " + ModStands.PLAYER_CAN_GET_FROM_ARROW.values());
			helper.assertTrue(SimpleTagFixtures.merge().values().equals(Set.of(HG)),
					"its word replaces the client's own values: " + SimpleTagFixtures.merge().values());
			helper.assertTrue(SimpleTagKey.create(StandType.class, REMOTE_ONLY).values().equals(Set.of(CD)),
					"a tag the client never declared is there for a later key");
			helper.assertTrue(StandUtil.standsForPlayerArrow(true).map(StandType::getId).toList().equals(List.of(GE)),
					"the client-side pool (the Arrow tooltip) follows the server: "
							+ StandUtil.standsForPlayerArrow(true).map(StandType::getId).toList());

			restore(loaded);
			helper.assertTrue(ModStands.PLAYER_CAN_GET_FROM_ARROW.values().equals(arrowBefore)
					&& SimpleTagFixtures.merge().values().equals(Set.of(SP, TW)),
					"a load of its own data packs (that client hosting a world later) ends the remote server's word: "
							+ ModStands.PLAYER_CAN_GET_FROM_ARROW.values());
		}
		finally {
			SimpleTagLoader.forgetReceived();
		}
		helper.assertTrue(ModStands.PLAYER_CAN_GET_FROM_ARROW.values().equals(arrowBefore)
				&& SimpleTagFixtures.merge().values().equals(Set.of(SP, TW)), "back to the server's own tags");
		helper.succeed();
	}

	/** bannedStands and StandArrowPoolOverrides take out Stands a data pack put in the Arrow tag. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void bansAndOverridesOutrankTheDataPacks(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<List<? extends String>> bans =
				JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "bannedStands"));
		List<? extends String> bansBefore = bans.get();
		Map<SimpleTagType<?>, Map<ResourceLocation, LoadedTag>> loaded = loadedNow();
		Set<ResourceLocation> arrowBefore = ModStands.PLAYER_CAN_GET_FROM_ARROW.values();
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SimpleTagsArrow"));
		MemoryPack admin = new MemoryPack("file/arrow_admin", Map.of(
				"jojo_ripples/ripples_tags/stands/player_can_get_from_arrow.json", "{\"replace\": true, \"values\":"
						+ " [\"jojo_ripples:star_platinum\", \"jojo_ripples:crazy_diamond\", \"jojo_ripples:hierophant_green\"]}"));
		try {
			try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(admin))) {
				SimpleTagLoader.loadNow(resources);
			}
			helper.assertTrue(arrowPool().equals(Set.of(SP, CD, HG)), "the pack's own Arrow list is the pool: " + arrowPool());

			bans.set(List.of(SP.toString()));
			StandArrowPoolOverrides.exclude(OVERRIDE_OWNER, CD);
			helper.assertTrue(arrowPool().equals(Set.of(HG)),
					"bannedStands and an exclusion take out what the pack listed: " + arrowPool());
			for (int i = 0; i < 16; i++) {
				ResourceLocation rolled = StandUtil.randomStandOrError(user, user.getRandom()).left().map(StandType::getId).orElse(null);
				helper.assertTrue(HG.equals(rolled), "the Arrow gives only what is left: " + rolled);
			}
		}
		finally {
			bans.set(bansBefore);
			StandArrowPoolOverrides.releaseForTests(OVERRIDE_OWNER);
			restore(loaded);
			user.discard();
		}
		helper.assertTrue(!StandArrowPoolOverrides.isExcluded(CD) && ModStands.PLAYER_CAN_GET_FROM_ARROW.values().equals(arrowBefore)
				&& SimpleTagFixtures.merge().values().equals(Set.of(SP, TW)), "the server's own tags and settings are back");
		helper.succeed();
	}

	// as the server's own load left the tag before any test ran (another test's restore refreshes every tag), and now
	private static void expectLoaded(GameTestHelper helper, SimpleTagKey<?> tag, Set<ResourceLocation> expected, String what) {
		Set<ResourceLocation> atStart = SimpleTagFixtures.atServerStart(tag.getTagName());
		helper.assertTrue(atStart.equals(expected) && tag.values().equals(expected),
				what + ": at the server start " + atStart + ", now " + tag.values());
	}

	/** Owner decision 5c: the core's The World never comes from the Arrow, even when a data pack lists it. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void theWorldStaysOutWhateverAPackLists(GameTestHelper helper) {
		Map<SimpleTagType<?>, Map<ResourceLocation, LoadedTag>> loaded = loadedNow();
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SimpleTagsTheWorld"));
		String arrowFile = "jojo_ripples/ripples_tags/stands/player_can_get_from_arrow.json";
		try {
			loadOnly(new MemoryPack("file/lists_the_world", Map.of(arrowFile, "{\"values\": [\"jojo_ripples:the_world\"]}")));
			helper.assertTrue(ModStands.PLAYER_CAN_GET_FROM_ARROW.contains(TW), "the pack put The World in the Arrow tag");
			helper.assertTrue(!arrowPool().isEmpty() && !arrowPool().contains(TW) && !clientArrowPool().contains(TW),
					"the Arrow pool leaves it out, on the server and the client: " + arrowPool());
			helper.assertTrue(!StandArrowPoolOverrides.ownersExcluding(TW).isEmpty(),
					"a core exclusion holds it out: " + StandArrowPoolOverrides.ownersExcluding(TW));

			loadOnly(new MemoryPack("file/only_the_world", Map.of(arrowFile,
					"{\"replace\": true, \"values\": [\"jojo_ripples:the_world\"]}")));
			Either<StandType, Component> roll = StandUtil.randomStandOrError(user, user.getRandom());
			helper.assertTrue(arrowPool().isEmpty() && roll.left().isEmpty(),
					"with only The World listed the Arrow gives nothing: " + roll.left().map(StandType::getId));
		}
		finally {
			restore(loaded);
			user.discard();
		}
		helper.succeed();
	}

	private static void loadOnly(MemoryPack pack) {
		try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(pack))) {
			SimpleTagLoader.loadNow(resources);
		}
	}

	private static Set<ResourceLocation> clientArrowPool() {
		return StandUtil.standsForPlayerArrow(true).map(StandType::getId).collect(Collectors.toSet());
	}

	/** Each type's data pack word as the server's last load left it. */
	private static Map<SimpleTagType<?>, Map<ResourceLocation, LoadedTag>> loadedNow() {
		Map<SimpleTagType<?>, Map<ResourceLocation, LoadedTag>> loaded = new LinkedHashMap<>();
		SimpleTagType.registeredTypes().forEach(type -> loaded.put(type, type.loadedTags()));
		return loaded;
	}

	// sets back what the server loaded without reading the packs again: a restore must not stand in for the server's own load
	private static void restore(Map<SimpleTagType<?>, Map<ResourceLocation, LoadedTag>> loaded) {
		loaded.forEach(SimpleTagType::setLoaded);
	}

	private static Set<ResourceLocation> arrowPool() {
		return StandUtil.standsForPlayerArrow().map(StandType::getId).collect(Collectors.toSet());
	}

	private static SimpleTagLoader.Built build(SimpleTagType<?> type, PackResources... packs) {
		try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(packs))) {
			return SimpleTagLoader.build(type, SimpleTagLoader.read(resources, List.of(type)).getOrDefault(type, Map.of()));
		}
	}

	private static Set<ResourceLocation> valuesOf(SimpleTagLoader.Built built, SimpleTagType<?> type, ResourceLocation tag) {
		Set<ResourceLocation> code = type.hardcodedValues(tag);
		return LoadedTag.applyTo(built.tags().get(tag), code != null ? code : Set.of());
	}

	private static long count(List<String> warnings, String part) {
		return warnings.stream().filter(warning -> warning.contains(part)).count();
	}

	private static Map<String, Map<ResourceLocation, Set<ResourceLocation>>> asMap(SimpleTagSyncPacket packet) {
		Map<String, Map<ResourceLocation, Set<ResourceLocation>>> types = new LinkedHashMap<>();
		for (TypeTags type : packet.types()) {
			Map<ResourceLocation, Set<ResourceLocation>> tags = new LinkedHashMap<>();
			type.tags().forEach(tag -> tags.put(tag.tag(), new LinkedHashSet<>(tag.values())));
			types.put(type.directory(), tags);
		}
		return types;
	}

	// PlayerList.getPlayers() is a view; the reload's sync and its saveAll walk the list behind it
	@SuppressWarnings("unchecked")
	private static List<ServerPlayer> playerListOf(MinecraftServer server) {
		try {
			Field field = PlayerList.class.getDeclaredField("players");
			field.setAccessible(true);
			return (List<ServerPlayer>) field.get(server.getPlayerList());
		}
		catch (ReflectiveOperationException e) {
			throw new GameTestAssertException("Could not reach PlayerList.players: " + e);
		}
	}

	// on the server thread MinecraftServer.reloadResources waits for the reload (managedBlock)
	private static void reload(MinecraftServer server, Collection<String> selected) {
		CompletableFuture<Void> done = server.reloadResources(selected);
		if (!done.isDone()) {
			throw new GameTestAssertException("the reload did not finish on the server thread");
		}
		done.join();
	}

	private static void deleteTree(Path root) throws IOException {
		try (Stream<Path> paths = Files.walk(root)) {
			for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(path);
			}
		}
	}

	/** Keeps what the server sends; a live channel, as GameTestHelper.makeMockServerPlayerInLevel's, for channel lookups. */
	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		private final List<Packet<?>> packets = new ArrayList<>();

		RecordingConnection(FakePlayer player) {
			super(player.getServer(), openConnection(), player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		private static Connection openConnection() {
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			return connection;
		}

		<T> List<T> payloads(Class<T> type) {
			List<T> found = new ArrayList<>();
			for (Packet<?> packet : packets) {
				if (packet instanceof ClientboundCustomPayloadPacket custom && type.isInstance(custom.payload())) {
					found.add(type.cast(custom.payload()));
				}
			}
			return found;
		}

		@Override
		public void send(Packet<?> packet) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::send);
			}
			else {
				packets.add(packet);
			}
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
			send(packet);
		}
	}

	/** A data pack held in memory: "namespace/path" to the file's text. */
	private static final class MemoryPack implements PackResources {
		private final PackLocationInfo location;
		private final Map<ResourceLocation, String> files = new HashMap<>();

		MemoryPack(String id, Map<String, String> files) {
			this.location = new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty());
			files.forEach((path, text) -> {
				int slash = path.indexOf('/');
				this.files.put(ResourceLocation.fromNamespaceAndPath(path.substring(0, slash), path.substring(slash + 1)), text);
			});
		}

		@Override @Nullable
		public IoSupplier<InputStream> getRootResource(String... elements) {
			return null;
		}

		@Override @Nullable
		public IoSupplier<InputStream> getResource(PackType packType, ResourceLocation location) {
			String text = packType == PackType.SERVER_DATA ? files.get(location) : null;
			return text == null ? null : () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
		}

		@Override
		public void listResources(PackType packType, String namespace, String path, PackResources.ResourceOutput output) {
			if (packType != PackType.SERVER_DATA) return;
			files.keySet().stream()
					.filter(file -> file.getNamespace().equals(namespace) && file.getPath().startsWith(path + "/"))
					.forEach(file -> output.accept(file, getResource(packType, file)));
		}

		@Override
		public Set<String> getNamespaces(PackType type) {
			return type == PackType.SERVER_DATA
					? files.keySet().stream().map(ResourceLocation::getNamespace).collect(Collectors.toSet())
					: Set.of();
		}

		@Override @Nullable
		public <T> T getMetadataSection(MetadataSectionSerializer<T> deserializer) {
			return null;
		}

		@Override
		public PackLocationInfo location() {
			return location;
		}

		@Override
		public void close() {}
	}
}
