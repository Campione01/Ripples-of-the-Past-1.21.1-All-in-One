package rotp.core.gametest;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerQuotasPayload;
import rotp.core.api.sinner.SinnerSoulCreditedEvent;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.api.sinner.SinnerSoulLedger.Result;
import rotp.core.api.sinner.SinnerSouls;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.ModItemDataComponents;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SinnerSoulGameTests {
	private static final List<String> IDS = List.of("robber", "murderer", "poisoner", "cult_leader", "wildcard");
	private static final List<EntityType<?>> TYPES = List.of(EntityType.PILLAGER, EntityType.VINDICATOR,
			EntityType.WITCH, EntityType.EVOKER, EntityType.ILLUSIONER);
	private static final UUID VESSEL_PLAYER = UUID.fromString("1ccd415a-c7c6-42f9-ba05-d8b0e3442384");
	private static boolean testVesselsRegistered;

	private SinnerSoulGameTests() {}

	@GameTest(template = "empty")
	public static void a1BuiltInQuotasAndTags(GameTestHelper helper) {
		SinnerQuotas.Quotas quotas = SinnerQuotas.current();
		helper.assertTrue(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_SINNER_SOULS_V1), "Missing API feature");
		helper.assertTrue(quotas.total() == 36, "Expected 36 souls");
		helper.assertTrue(quotas.kinds().stream().map(SinnerQuotas.Kind::id).toList().equals(IDS), "Kind order");
		helper.assertTrue(quotas.kinds().stream().map(SinnerQuotas.Kind::count).toList().equals(List.of(12, 10, 8, 6, 0)),
				"Quota counts");
		helper.assertTrue(quotas.kinds().stream().filter(SinnerQuotas.Kind::wildcard).count() == 1
				&& quotas.wildcardKind().id().equals("wildcard"), "Expected one wildcard");
		for (int i = 0; i < TYPES.size(); i++) {
			helper.assertTrue(TYPES.get(i).is(quotas.kinds().get(i).tag()) && TYPES.get(i).is(SinnerQuotas.SINNERS),
					"Missing " + IDS.get(i) + " or aggregate sinner tag");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void a2ClassifySinners(GameTestHelper helper) {
		helper.assertTrue(TYPES.stream().map(type -> SinnerQuotas.kindOf(type).orElseThrow().id()).toList().equals(IDS),
				"Each sinner must match its kind");
		helper.assertTrue(SinnerQuotas.kindOf(EntityType.ZOMBIE).isEmpty(), "Zombie matched a sinner kind");
		SinnerQuotas.Kind robber = SinnerQuotas.current().kind("robber").orElseThrow();
		SinnerQuotas.Kind overlap = new SinnerQuotas.Kind("overlap", robber.tag(), 0, true,
				robber.name(), robber.crime(), robber.where());
		var ordered = new SinnerQuotas.Quotas(robber.count(), List.of(overlap, robber));
		helper.assertTrue(ordered.kindOf(EntityType.PILLAGER).orElseThrow().equals(robber), "Wildcard took priority");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void a3CreditAndFullKind(GameTestHelper helper) {
		ItemStack vessel = new ItemStack(Items.BOOK);
		var pillager = EntityType.PILLAGER.create(helper.getLevel());
		var illusioner = EntityType.ILLUSIONER.create(helper.getLevel());
		var zombie = EntityType.ZOMBIE.create(helper.getLevel());
		helper.assertTrue(SinnerSoulLedger.credit(vessel, pillager) == Result.CREDITED_KIND && count(vessel, "robber") == 1,
				"First pillager did not give one robber soul");
		helper.assertTrue(SinnerSoulLedger.credit(vessel, illusioner) == Result.CREDITED_WILDCARD && souls(vessel).wildcard() == 1,
				"Illusioner did not give a wildcard soul");
		helper.assertTrue(SinnerSoulLedger.credit(vessel, zombie) == Result.NOT_SINNER, "Zombie was credited");
		for (int kill = 2; kill <= 12; kill++) {
			helper.assertTrue(SinnerSoulLedger.credit(vessel, pillager) == Result.CREDITED_KIND, "Pillager kill " + kill);
		}
		helper.assertTrue(SinnerSoulLedger.credit(vessel, pillager) == Result.KIND_FULL && count(vessel, "robber") == 12,
				"Thirteenth pillager bypassed its quota");
		SinnerSoulLedger.addWildcard(vessel, 36);
		helper.assertTrue(SinnerSoulLedger.credit(vessel, pillager) == Result.ALREADY_COMPLETE, "Full vessel took a credit");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void a4CompletionAndProgressRows(GameTestHelper helper) {
		ItemStack vessel = new ItemStack(Items.BOOK);
		vessel.set(ModItemDataComponents.SINNER_SOULS.get(), new SinnerSouls(
				Map.of("robber", 12, "murderer", 10, "poisoner", 8, "cult_leader", 5), 0));
		helper.assertTrue(!SinnerSoulLedger.isComplete(vessel) && SinnerSoulLedger.effective(vessel) == 35, "Expected 35");
		SinnerSoulLedger.addWildcard(vessel, 1);
		helper.assertTrue(SinnerSoulLedger.isComplete(vessel) && SinnerSoulLedger.effective(vessel) == 36,
				"Expected completion with one wildcard");
		var rows = SinnerSoulLedger.describe(vessel);
		helper.assertTrue(rows.stream().map(SinnerSoulLedger.Row::id).toList().equals(IDS)
				&& rows.get(3).have() == 5 && rows.get(3).need() == 6 && rows.get(4).have() == 1
				&& rows.get(3).where().equals("jojo_ripples.sinner.cult_leader.where"), "Diary progress rows");
		vessel.set(ModItemDataComponents.SINNER_SOULS.get(), new SinnerSouls(Map.of(), 36));
		helper.assertTrue(SinnerSoulLedger.isComplete(vessel), "36 wildcards did not complete");
		vessel.set(ModItemDataComponents.SINNER_SOULS.get(), new SinnerSouls(Map.of("robber", 36), 0));
		helper.assertTrue(!SinnerSoulLedger.isComplete(vessel) && SinnerSoulLedger.effective(vessel) == 12,
				"36 of one kind bypassed its quota");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void a5TopPackWinsAndInvalidKeepsPrevious(GameTestHelper helper) {
		ResourceManager active = helper.getLevel().getServer().getResourceManager();
		SinnerQuotas.Quotas original = SinnerQuotas.current();
		var json = SinnerQuotas.Quotas.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow().getAsJsonObject();
		String shipped = json.toString();
		json.addProperty("total", 10);
		int[] counts = {4, 3, 2, 1, 0};
		for (int i = 0; i < counts.length; i++) {
			json.getAsJsonArray("kinds").get(i).getAsJsonObject().addProperty("count", counts[i]);
		}
		String valid = json.toString();
		json.addProperty("total", 11);
		try {
			reloadPack(shipped, valid);
			helper.assertTrue(SinnerQuotas.current().total() == 10, "Top-pack total did not load");
			reloadPack(shipped, json.toString());
			helper.assertTrue(SinnerQuotas.current().total() == 10, "Invalid total replaced the previous quotas");
			helper.succeed();
		}
		finally {
			reload(active);
		}
	}

	@GameTest(template = "empty")
	public static void a6ComponentCodecsPreserveStoredProgress(GameTestHelper helper) {
		SinnerSouls data = new SinnerSouls(Map.of("robber", 3, "legacy_kind", 7), 2);
		var encoded = SinnerSouls.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
		helper.assertTrue(SinnerSouls.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow().equals(data), "Persistent round trip");
		var excessive = new SinnerSouls(Map.of("robber", 800, "poisoner", -2, "legacy_kind", 31), 900);
		encoded = SinnerSouls.CODEC.encodeStart(JsonOps.INSTANCE, excessive).getOrThrow();
		helper.assertTrue(SinnerSouls.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow().equals(excessive), "Persistent codec discarded saved progress");
		ByteBuf buffer = Unpooled.buffer();
		try {
			SinnerSouls.STREAM_CODEC.encode(buffer, data);
			helper.assertTrue(SinnerSouls.STREAM_CODEC.decode(buffer).equals(data), "Stream round trip");
			SinnerSouls.STREAM_CODEC.encode(buffer, excessive);
			var onClient = SinnerSouls.STREAM_CODEC.decode(buffer);
			helper.assertTrue(onClient.equals(excessive), "Client decode lost progress before receiving quotas");
			SinnerSouls.STREAM_CODEC.encode(buffer, onClient);
			helper.assertTrue(SinnerSouls.STREAM_CODEC.decode(buffer).equals(excessive),
					"Creative slot round trip lost progress");
		}
		finally {
			buffer.release();
		}
		ItemStack vessel = new ItemStack(Items.BOOK);
		vessel.set(ModItemDataComponents.SINNER_SOULS.get(), data);
		helper.assertTrue(souls(vessel).kinds().get("legacy_kind") == 7 && SinnerSoulLedger.effective(vessel) == 5,
				"Unknown kind was discarded or counted");
		vessel.set(ModItemDataComponents.SINNER_SOULS.get(), excessive);
		var rows = SinnerSoulLedger.describe(vessel);
		helper.assertTrue(rows.get(0).have() == 12 && rows.get(2).have() == 0 && rows.get(4).have() == 36
				&& SinnerSoulLedger.effective(vessel) == 36 && souls(vessel).equals(excessive),
				"Displayed progress must be bounded without changing stored counts");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void a7QuotaPacketRoundTrip(GameTestHelper helper) {
		var wildcard = SinnerQuotas.current().wildcardKind();
		var payload = new SinnerQuotasPayload(new SinnerQuotas.Quotas(0, List.of(wildcard)));
		ByteBuf buffer = Unpooled.buffer();
		try {
			SinnerQuotasPayload.STREAM_CODEC.encode(buffer, payload);
			helper.assertTrue(SinnerQuotasPayload.STREAM_CODEC.decode(buffer).equals(payload) && !buffer.isReadable(),
					"Quota payload round trip");
		}
		finally {
			buffer.release();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void a8FirstVesselAndKillAttribution(GameTestHelper helper) {
		registerTestVessels();
		ServerLevel level = helper.getLevel();
		FakePlayer player = FakePlayerFactory.get(level, new GameProfile(VESSEL_PLAYER, "SinnerVesselTest"));
		ItemStack diary = new ItemStack(Items.BOOK);
		ItemStack bone = new ItemStack(Items.BONE);
		player.getInventory().setItem(0, diary);
		player.getInventory().setItem(1, bone);
		player.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
		level.addFreshEntity(player);
		List<SinnerSoulCreditedEvent> events = new ArrayList<>();
		Consumer<SinnerSoulCreditedEvent> listener = event -> {
			if (event.killer() == player) {
				events.add(event);
			}
		};
		NeoForge.EVENT_BUS.addListener(listener);
		StandPower power = PowerClass.STAND.attachGet(player);
		try {
			var type = ModStands.THE_WORLD.get();
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Mock Stand grant");
			helper.assertTrue(type.summon(player, power), "Mock Stand summon");
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.getUser() == player, "Mock Stand ownership");
			var victim = EntityType.PILLAGER.create(level);
			checkCredit(helper, victim, player.damageSources().playerAttack(player), events, diary, 1);
			checkCredit(helper, victim, stand.damageSources().mobAttack(stand), events, diary, 2);

			Arrow arrow = new Arrow(level, player, new ItemStack(Items.ARROW), null);
			checkCredit(helper, victim, level.damageSources().arrow(arrow, player), events, diary, 3);
			arrow.setOwner(stand);
			checkCredit(helper, victim, level.damageSources().arrow(arrow, stand), events, diary, 4);

			var zombie = EntityType.ZOMBIE.create(level);
			CommonHooks.onLivingDeath(victim, zombie.damageSources().mobAttack(zombie));
			helper.assertTrue(events.size() == 4 && count(diary, "robber") == 4 && count(bone, "robber") == 0,
					"Mob kill received credit or second vessel was credited");
			helper.succeed();
		}
		finally {
			NeoForge.EVENT_BUS.unregister(listener);
			if (power.isSummoned()) {
				ModStands.THE_WORLD.get().forceUnsummon(player, power);
			}
			player.getInventory().clearContent();
			player.discard();
		}
	}

	@GameTest(template = "empty")
	public static void a9LegacyWildcardMigration(GameTestHelper helper) {
		ItemStack twenty = new ItemStack(Items.BONE);
		ItemStack ninetyNine = new ItemStack(Items.BONE);
		SinnerSoulLedger.migrateLegacyCount(twenty, 20);
		SinnerSoulLedger.migrateLegacyCount(ninetyNine, 99);
		helper.assertTrue(souls(twenty).wildcard() == 20 && souls(ninetyNine).wildcard() == 36, "Legacy migration");
		helper.succeed();
	}

	private static SinnerSouls souls(ItemStack stack) {
		return stack.getOrDefault(ModItemDataComponents.SINNER_SOULS.get(), SinnerSouls.EMPTY);
	}

	private static int count(ItemStack stack, String id) {
		return souls(stack).kinds().getOrDefault(id, 0);
	}

	private static void checkCredit(GameTestHelper helper, LivingEntity victim, DamageSource source,
			List<SinnerSoulCreditedEvent> events, ItemStack vessel, int expected) {
		CommonHooks.onLivingDeath(victim, source);
		helper.assertTrue(events.size() == expected && count(vessel, "robber") == expected,
				"Wrong credit count for " + source + ": expected " + expected);
		var last = events.getLast();
		helper.assertTrue(last.victim() == victim && last.stack() == vessel && last.kind().id().equals("robber")
				&& last.result() == Result.CREDITED_KIND, "Wrong credit event for " + source);
	}

	private static void registerTestVessels() {
		if (!testVesselsRegistered) {
			SinnerVessels.register(JojoMod.resLoc("sinner_test_bone"), 0, (player, victim) ->
					player.getUUID().equals(VESSEL_PLAYER) ? player.getInventory().getItem(1) : ItemStack.EMPTY);
			SinnerVessels.register(JojoMod.resLoc("sinner_test_diary"), 100, (player, victim) ->
					player.getUUID().equals(VESSEL_PLAYER) ? player.getInventory().getItem(0) : ItemStack.EMPTY);
			testVesselsRegistered = true;
		}
	}

	private static void reloadPack(String base, String override) {
		try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA,
				List.of(new QuotaPack("base_test_pack", base), new QuotaPack("override_test_pack", override)))) {
			reload(resources);
		}
	}

	private static void reload(ResourceManager resources) {
		var barrier = new PreparableReloadListener.PreparationBarrier() {
			@Override
			public <T> CompletableFuture<T> wait(T prepared) {
				return CompletableFuture.completedFuture(prepared);
			}
		};
		new SinnerQuotas.Loader().reload(barrier, resources, InactiveProfiler.INSTANCE, InactiveProfiler.INSTANCE,
				Runnable::run, Runnable::run).join();
	}

	private record QuotaPack(String id, String text) implements PackResources {
		@Override public IoSupplier<InputStream> getRootResource(String... elements) { return null; }

		@Override
		public IoSupplier<InputStream> getResource(PackType type, ResourceLocation location) {
			return type == PackType.SERVER_DATA && location.equals(SinnerQuotas.FILE)
					? () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)) : null;
		}

		@Override public void listResources(PackType type, String namespace, String path, ResourceOutput output) {}

		@Override public Set<String> getNamespaces(PackType type) { return Set.of(JojoMod.MOD_ID); }

		@Override public <T> T getMetadataSection(MetadataSectionSerializer<T> serializer) { return null; }

		@Override public PackLocationInfo location() {
			return new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty());
		}

		@Override public void close() {}
	}
}
