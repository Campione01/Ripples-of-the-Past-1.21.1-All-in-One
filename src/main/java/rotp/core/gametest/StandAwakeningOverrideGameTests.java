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
import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandAwakeningOverrides;
import rotp.core.command.configpack.PlayerStandAssignmentConfig;
import rotp.core.core.JojoMod;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectsClass;
import rotp.core.init.ModDataAttachmentTypes;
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
import rotp.core.powersystem.standpower.StandUtil.StandRandomPoolFilter;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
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
	private static final String REFUSAL = "test.awakening_refused";

	private StandAwakeningOverrideGameTests() {}

	@GameTest(template = "empty")
	public static void awakeningOverridesSeeTheRollInOwnerIdOrder(GameTestHelper helper) {
		FakePlayer player = fakePlayer(helper, "AwakeningOrder");
		StandType starPlatinum = ModStands.STAR_PLATINUM.get();
		StandType theWorld = ModStands.THE_WORLD.get();
		ModConfigSpec.ConfigValue<StandRandomPoolFilter> mode = standSetting("standArrowMode");
		StandRandomPoolFilter previousMode = mode.get();
		List<ResourceLocation> called = new ArrayList<>();
		try (var discs = new DiscsOfOthers(helper.getLevel().getServer())) {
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
		try (var discs = new DiscsOfOthers(helper.getLevel().getServer())) {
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
		try (var discs = new DiscsOfOthers(server)) {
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
	public static void claimedHandArrowRefusesBeforeCosts(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<List<? extends String>> bans = standSetting("bannedStands");
		List<? extends String> previousBans = bans.get();
		try (ArrowPlayer player = new ArrowPlayer(helper, "AwakeningHand")) {
			StandType theWorld = ModStands.THE_WORLD.get();
			bans.set(List.of(theWorld.getId().toString()));
			StandAwakeningOverrides.register(CLAIM, REFUSAL, (user, rolled) -> theWorld);
			helper.assertTrue(StandUtil.unadjustedRandomStandOrError(player, RandomSource.create(1)).left().isPresent(),
					"The fixture needs an eligible ordinary fallback");
			ItemStack arrow = ModItems.STAND_ARROW.toStack();
			player.setItemInHand(InteractionHand.MAIN_HAND, arrow);
			player.experienceLevel = 3;
			float health = player.getHealth();

			InteractionResult result = arrow.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND).getResult();
			helper.assertTrue(result == InteractionResult.FAIL && player.getHealth() == health && player.experienceLevel == 3
					&& !player.hasEffect(ModStatusEffects.STAND_VIRUS) && !PowerClass.STAND.attachGet(player).hasPower()
					&& !arrow.isEmpty() && arrow.getDamageValue() == 0 && player.messages.equals(List.of(REFUSAL)),
					"A denied claim must refuse the hand Arrow with its own message before damage, virus, or wear");
		}
		finally {
			StandAwakeningOverrides.unregisterForTests(CLAIM);
			bans.set(previousBans);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void claimedShotArrowRefusesBeforeCosts(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<List<? extends String>> bans = standSetting("bannedStands");
		List<? extends String> previousBans = bans.get();
		try (ArrowPlayer player = new ArrowPlayer(helper, "AwakeningShot");
				ArrowPlayer shooter = new ArrowPlayer(helper, "AwakeningShooter")) {
			StandType theWorld = ModStands.THE_WORLD.get();
			bans.set(List.of(theWorld.getId().toString()));
			AtomicInteger callbacks = new AtomicInteger();
			StandAwakeningOverrides.register(CLAIM, REFUSAL, (user, rolled) -> {
				callbacks.incrementAndGet();
				return theWorld;
			});
			helper.assertTrue(StandUtil.unadjustedRandomStandOrError(player, RandomSource.create(1)).left().isPresent(),
					"The fixture needs an eligible ordinary fallback");
			ItemStack ammo = ModItems.STAND_ARROW.toStack();
			float health = player.getHealth();
			TestArrow arrow = new TestArrow(shooter, ammo);
			try {
				arrow.hit(player);
				helper.assertTrue(arrow.isRemoved() && player.getHealth() == health && !player.hasEffect(ModStatusEffects.STAND_VIRUS)
						&& !PowerClass.STAND.attachGet(player).hasPower() && player.messages.equals(List.of(REFUSAL))
						&& shooter.getInventory().contains(stack -> ItemStack.isSameItemSameComponents(stack, ammo))
						&& callbacks.get() == 1, "A denied shot must return the unworn Arrow and report its single refused claim");
			}
			finally {
				arrow.discard();
			}
		}
		finally {
			StandAwakeningOverrides.unregisterForTests(CLAIM);
			bans.set(previousBans);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void claimedArrowVirusRetainsItsStandAndRefusalAcrossSave(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		StandType theWorld = ModStands.THE_WORLD.get();
		PlayerStandRegistry registry = PlayerStandRegistry.get(server);
		CompoundTag registryBefore = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
		Map<UUID, ServerPlayer> players = playersByUuid(server.getPlayerList());
		ModConfigSpec.ConfigValue<Boolean> uniqueness = uniquenessSetting("uniquePlayerStands");
		ModConfigSpec.ConfigValue<Boolean> offline = uniquenessSetting("offlinePlayersHold");
		ModConfigSpec.ConfigValue<Boolean> refund = uniquenessSetting("refundArrowLevelsOnRefusal");
		ModConfigSpec.ConfigValue<Integer> xpCost = standSetting("standXpCostInitial");
		boolean previousUniqueness = uniqueness.get();
		boolean previousOffline = offline.get();
		boolean previousRefund = refund.get();
		int previousCost = xpCost.get();
		ArrowPlayer player = new ArrowPlayer(helper, "AwakeningHeld");
		try (player; var counted = GameTestStandUsers.playersCounted(); var discs = new DiscsOfOthers(server)) {
			uniqueness.set(true);
			offline.set(true);
			refund.set(true);
			xpCost.set(2);
			players.put(player.getUUID(), player);
			registry.readFrom(new CompoundTag());
			AtomicInteger callbacks = new AtomicInteger();
			StandAwakeningOverrides.register(CLAIM, REFUSAL, (user, rolled) -> {
				callbacks.incrementAndGet();
				return user.getOffhandItem().is(Items.BOOK) ? theWorld : null;
			});
			player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BOOK));
			player.experienceLevel = 3;
			helper.assertTrue(StandArrowItem.onPiercedByArrow(player, ModItems.STAND_ARROW.toStack(),
					helper.getLevel(), Optional.empty()), "The eligible claim should start the Arrow virus");
			tick(player, 10);
			helper.assertTrue(player.experienceLevel == 2 && player.hasEffect(ModStatusEffects.STAND_VIRUS),
					"The first virus tick must take a level before the grant");
			float health = player.getHealth();
			var effects = EntityCustomEffectsClass.getCustomEffects(player, false);
			CompoundTag savedVirus = effects.serializeNBT(player.registryAccess());
			effects.getEffects().clear();
			effects.deserializeNBT(player.registryAccess(), savedVirus);
			player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			registry.seedFrom(Map.of(UUID.randomUUID(), theWorld.getId()), id -> true, System.currentTimeMillis());
			helper.assertTrue(!StandUniqueness.canPlayerGain(player, theWorld.getId())
					&& StandUtil.unadjustedRandomStandOrError(player, RandomSource.create(1)).left().isPresent(),
					"The holder must deny the saved claim while an ordinary alternative remains available");
			tick(player, 10);
			helper.assertTrue(!player.hasEffect(ModStatusEffects.STAND_VIRUS) && !PowerClass.STAND.attachGet(player).hasPower()
					&& player.experienceLevel == 3 && player.getHealth() == health && callbacks.get() == 1
					&& StandVirusActualEffect.getStandsGotFromArrow(player) == 0 && player.messages.equals(List.of(REFUSAL)),
					"The restored claim must refuse once, refund levels and end the virus without rerolling or further damage");
		}
		finally {
			StandAwakeningOverrides.unregisterForTests(CLAIM);
			players.remove(player.getUUID(), player);
			registry.readFrom(registryBefore);
			uniqueness.set(previousUniqueness);
			offline.set(previousOffline);
			refund.set(previousRefund);
			xpCost.set(previousCost);
		}
		helper.succeed();
	}

	/** Another scene may have a Stand of these on a disc at any moment. Here one always does, and no draw heeds it. */
	private static final class DiscsOfOthers implements AutoCloseable {
		private final StandHolders holders;
		private final Map<UUID, ResourceLocation> discs = Map.of(UUID.randomUUID(), ModStands.STAR_PLATINUM.get().getId(),
				UUID.randomUUID(), ModStands.THE_WORLD.get().getId());
		private final ModConfigSpec.ConfigValue<Boolean> excluded = uniquenessSetting("excludeDiscStands");
		private final boolean excludedBefore = excluded.get();

		DiscsOfOthers(MinecraftServer server) {
			holders = StandHolders.get(server);
			discs.forEach(holders::putOnDisc);
			excluded.set(false);
		}

		@Override
		public void close() {
			excluded.set(excludedBefore);
			discs.forEach(holders::takeFromDisc);
		}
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

	private static void tick(ServerPlayer player, int ticks) {
		for (int i = 0; i < ticks; i++) {
			player.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get()).onTick();
		}
	}

	private static final class ArrowPlayer extends ServerPlayer implements AutoCloseable {
		private final List<String> messages = new ArrayList<>();
		private final EmbeddedChannel channel;

		ArrowPlayer(GameTestHelper helper, String name) {
			super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), name),
					ClientInformation.createDefault());
			Connection transport = new Connection(PacketFlow.SERVERBOUND);
			channel = new EmbeddedChannel(transport);
			this.connection = new ServerGamePacketListenerImpl(server, transport, this,
					CommonListenerCookie.createInitial(getGameProfile(), false)) {
				@Override
				public void send(Packet<?> packet, PacketSendListener listener) {}
			};
			setPos(helper.absoluteVec(new Vec3(1.5, 2.0, 1.5)));
		}

		@Override
		public void displayClientMessage(Component message, boolean actionBar) {
			if (actionBar && message.getContents() instanceof TranslatableContents text) {
				messages.add(text.getKey());
			}
		}

		@Override
		public void close() {
			discard();
			channel.finishAndReleaseAll();
		}
	}

	private static final class TestArrow extends StandArrowEntity {
		TestArrow(ServerPlayer shooter, ItemStack ammo) {
			super(shooter, shooter.serverLevel(), ammo.copy(), null);
			pickup = Pickup.ALLOWED;
			setBaseDamage(4);
			setDeltaMovement(1, 0, 0);
		}

		void hit(LivingEntity target) {
			onHitEntity(new EntityHitResult(target));
		}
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
