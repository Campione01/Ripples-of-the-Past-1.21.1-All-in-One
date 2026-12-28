package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standdisc.PlayerStandEject;
import rotp.core.mechanics.standdisc.PlayerStandEject.Outcome;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A player's own eject from the Stand info page (PlayerStandEject, JojoModConfig playersCanEjectStandDisc): the server's
 * checks, and the disc that comes of it, which is the Stand Eject item's (StandDiscEject). Every test gives its Stand and
 * takes it back in the same tick and leaves the taken-Stand records as it found them.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerStandEjectGameTests {
	private static final ResourceLocation STAND_ID = JojoMod.resLoc("magicians_red");
	private static final ResourceLocation OTHER_ID = JojoMod.resLoc("the_world");
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_player_eject");
	private static final ThreadLocal<Boolean> VETO = new ThreadLocal<>();

	static {
		StandPowerTransitions.registerVeto(SOURCE, query ->
				query.context().source().equals(PlayerStandEject.SOURCE) && Boolean.TRUE.equals(VETO.get()));
	}

	private PlayerStandEjectGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void withTheSettingOffTheStandStays(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, false)) {
			FakePlayer player = scene.player("EjectSettingOff");
			StandPower power = scene.giveStand(player);
			StandInstance before = power.getStandInstance().orElseThrow().copy();
			Outcome outcome = PlayerStandEject.request(player, STAND_ID);
			helper.assertTrue(outcome == Outcome.DISABLED, "With the setting off the eject answered " + outcome);
			helper.assertTrue(power.getStandInstance().filter(before::equals).isPresent() && scene.discs(player) == 0,
					"With the setting off the Stand left or a disc came: " + power.getStandInstance() + ", " + scene.discs(player));
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void anEjectPutsTheExactStandOnADisc(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, true)) {
			FakePlayer player = scene.player("EjectExact");
			StandPower power = scene.giveStand(player);
			StandType type = power.getPowerType();
			StandInstance before = power.getStandInstance().orElseThrow().copy();
			CompoundTag progress = power.getCurTypeData().serializeNBT(player.registryAccess());
			int seen = scene.holders.counter.getSeenOnServer(STAND_ID);
			int onDisc = scene.holders.getOnDisc(STAND_ID);

			Outcome outcome = PlayerStandEject.request(player, STAND_ID);
			helper.assertTrue(outcome == Outcome.EJECTED, "The eject answered " + outcome);
			ItemStack disc = scene.discInInventory(player);
			helper.assertTrue(!disc.isEmpty() && before.equals(StandDiscItem.getStandInstance(disc)),
					"The disc in the inventory does not hold the exact Stand: " + StandDiscItem.getStandInstance(disc) + ", not " + before);
			helper.assertTrue(!power.hasPower() && power.getStandInstance().isEmpty(), "The Stand stayed after the eject");
			helper.assertTrue(StandDiscItem.isPutOut(disc), "The disc is not marked as holding a taken Stand");
			helper.assertTrue(scene.holders.counter.getSeenOnServer(STAND_ID) == seen && scene.holders.getOnDisc(STAND_ID) == onDisc + 1
							&& scene.holders.getHeld(player.getUUID()) == null,
					"The Stand on the disc is not counted as held: seen " + scene.holders.counter.getSeenOnServer(STAND_ID)
							+ " (was " + seen + "), on discs " + scene.holders.getOnDisc(STAND_ID) + " (was " + onDisc + ")");
			helper.assertTrue(progress.equals(((StandTypePersistentData) power.getPowerTypeData(type)).serializeNBT(player.registryAccess())),
					"The Stand's progress did not stay with the player");

			Outcome repeat = PlayerStandEject.request(player, STAND_ID);
			helper.assertTrue(repeat == Outcome.REPEATED, "A second request at once was not dropped: " + repeat);
		}
		helper.succeed();
	}

	// the client reads the server's setting from the synced config to show the button
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theSettingReachesTheClientsCopy(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, true)) {
			for (boolean allowed : new boolean[] { true, false }) {
				scene.setAllowed(allowed);
				RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
				new JojoModConfig.Common.SyncedValues(JojoModConfig.getCommonConfigInstance(false)).writeToBuf(buf);
				JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(buf));
				helper.assertTrue(JojoModConfig.getCommonConfigInstance(true).playersCanEjectStandDisc.get() == allowed,
						"The client's copy of the setting is not the server's " + allowed);
			}
		}
		finally {
			JojoModConfig.resetSyncedConfig();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theDiscGivesTheSameStandBack(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, true)) {
			FakePlayer player = scene.player("EjectBack");
			StandPower power = scene.giveStand(player);
			StandInstance before = power.getStandInstance().orElseThrow().copy();
			CompoundTag progress = power.getCurTypeData().serializeNBT(player.registryAccess());
			int seen = scene.holders.counter.getSeenOnServer(STAND_ID);
			int onDisc = scene.holders.getOnDisc(STAND_ID);
			helper.assertTrue(PlayerStandEject.request(player, STAND_ID) == Outcome.EJECTED, "Fixture: the eject was refused");

			ItemStack disc = scene.discInInventory(player);
			player.setItemInHand(InteractionHand.MAIN_HAND, disc);
			helper.assertTrue(disc.use(helper.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction(),
					"The ejected disc could not be used");
			helper.assertTrue(power.getStandInstance().filter(before::equals).isPresent(),
					"The disc did not give the same Stand back: " + power.getStandInstance() + ", not " + before);
			helper.assertTrue(progress.equals(power.getCurTypeData().serializeNBT(player.registryAccess())),
					"The Stand came back without its progress");
			helper.assertTrue(scene.holders.counter.getSeenOnServer(STAND_ID) == seen && scene.holders.getOnDisc(STAND_ID) == onDisc
							&& STAND_ID.equals(scene.holders.getHeld(player.getUUID())),
					"Using the disc counted the Stand again or left it on a disc");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aFullInventoryDropsTheDiscAtTheFeet(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, true)) {
			for (boolean creative : new boolean[] { false, true }) {
				FakePlayer player = scene.player(creative ? "EjectFullCreative" : "EjectFull");
				player.getAbilities().instabuild = creative;
				StandPower power = scene.giveStand(player);
				StandInstance before = power.getStandInstance().orElseThrow().copy();
				Inventory inventory = player.getInventory();
				for (int slot = 0; slot < inventory.items.size(); slot++) {
					inventory.items.set(slot, new ItemStack(Items.DIRT));
				}
				Outcome outcome = PlayerStandEject.request(player, STAND_ID);
				helper.assertTrue(outcome == Outcome.EJECTED, "With a full inventory the eject answered " + outcome);
				List<ItemEntity> dropped = scene.droppedDiscs(player);
				helper.assertTrue(scene.discInInventory(player).isEmpty() && dropped.size() == 1
								&& before.equals(StandDiscItem.getStandInstance(dropped.get(0).getItem()))
								&& StandDiscItem.isPutOut(dropped.get(0).getItem()),
						(creative ? "Creative: " : "") + "a full inventory did not drop the exact disc at the feet: " + dropped.size());
				dropped.forEach(item -> {
					item.discard();
					scene.holders.takeFromDisc(STAND_ID);
				});
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aBorrowedStandIsNotEjected(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, true)) {
			FakePlayer player = scene.player("EjectLoan");
			StandPower power = scene.giveStand(player);
			TransitionContext context = new TransitionContext(SOURCE, player);
			var loan = StandPowerTransitions.beginTemporaryLoan(power, new StandInstance(scene.type(OTHER_ID)), context);
			helper.assertTrue(loan.applied() && loan.token() != null, "Fixture: the loan did not begin: " + loan.status());
			StandInstance borrowed = power.getStandInstance().orElseThrow().copy();
			try {
				Outcome outcome = PlayerStandEject.request(player, OTHER_ID);
				helper.assertTrue(outcome == Outcome.LOAN, "A borrowed Stand's eject answered " + outcome);
				helper.assertTrue(power.getStandInstance().filter(borrowed::equals).isPresent()
								&& StandPowerTransitions.isTemporaryLoanActive(power, loan.token()) && scene.discs(player) == 0,
						"A borrowed Stand left, the loan ended or a disc came");
			}
			finally {
				helper.assertTrue(StandPowerTransitions.restoreTemporaryLoan(power, loan.token(), context).applied(),
						"Fixture: the loan was not restored");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = GameTestBatches.TIME_STOP)
	public static void aPlayerFrozenInStoppedTimeKeepsHisStand(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, true)) {
			FakePlayer player = scene.player("EjectFrozen");
			StandPower power = scene.giveStand(player);
			StandInstance before = power.getStandInstance().orElseThrow().copy();
			GameTestTimeStops.Held stop = GameTestTimeStops.hold(helper, new ChunkPos(player.blockPosition()), 1, 20);
			try {
				helper.assertTrue(TimeStopState.shouldFreezeOnServer(player), "Fixture: the stop does not hold the player");
				Outcome outcome = PlayerStandEject.request(player, STAND_ID);
				helper.assertTrue(outcome == Outcome.FROZEN, "A frozen player's eject answered " + outcome);
				helper.assertTrue(power.getStandInstance().filter(before::equals).isPresent() && scene.discs(player) == 0,
						"A frozen player's Stand left or a disc came");
			}
			finally {
				stop.release();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aVetoedEjectKeepsTheStand(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, true)) {
			FakePlayer player = scene.player("EjectVetoed");
			StandPower power = scene.giveStand(player);
			StandInstance before = power.getStandInstance().orElseThrow().copy();
			VETO.set(true);
			try {
				Outcome outcome = PlayerStandEject.request(player, STAND_ID);
				helper.assertTrue(outcome == Outcome.HELD, "A vetoed eject answered " + outcome);
				helper.assertTrue(outcome.message() != null, "A vetoed eject tells the player nothing");
				helper.assertTrue(power.getStandInstance().filter(before::equals).isPresent() && scene.discs(player) == 0,
						"A vetoed eject took the Stand or gave a disc");
			}
			finally {
				VETO.remove();
			}
		}
		helper.succeed();
	}

	// the Stand the page showed has changed, there is none, the player is dead: nothing is taken
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aRequestThatNoLongerFitsTakesNothing(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, true)) {
			FakePlayer changed = scene.player("EjectChanged");
			StandPower power = scene.giveStand(changed);
			StandInstance before = power.getStandInstance().orElseThrow().copy();
			Outcome outcome = PlayerStandEject.request(changed, OTHER_ID);
			helper.assertTrue(outcome == Outcome.CHANGED && power.getStandInstance().filter(before::equals).isPresent()
							&& scene.discs(changed) == 0,
					"A request for a Stand the player no longer has answered " + outcome);

			FakePlayer none = scene.player("EjectNoStand");
			PowerClass.STAND.attachGet(none);
			outcome = PlayerStandEject.request(none, STAND_ID);
			helper.assertTrue(outcome == Outcome.NO_STAND && scene.discs(none) == 0, "With no Stand the eject answered " + outcome);

			FakePlayer dead = scene.player("EjectDead");
			StandPower deadPower = scene.giveStand(dead);
			dead.setHealth(0.0F);
			outcome = PlayerStandEject.request(dead, STAND_ID);
			helper.assertTrue(outcome == Outcome.DEAD && deadPower.hasPower() && scene.discs(dead) == 0,
					"A dead player's eject answered " + outcome);
		}
		helper.succeed();
	}

	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final ServerLevel level;
		final StandHolders holders;
		private final CompoundTag holdersBefore;
		private final ModConfigSpec.BooleanValue allow;
		private final boolean allowedBefore;
		private final List<FakePlayer> players = new ArrayList<>();
		private final Vec3 at;

		Scene(GameTestHelper helper, boolean allowed) {
			this.helper = helper;
			level = helper.getLevel();
			holders = StandHolders.get(level.getServer());
			holdersBefore = holders.save(new CompoundTag(), level.registryAccess());
			allow = (ModConfigSpec.BooleanValue) JojoModConfig.COMMON_SPEC.getValues()
					.get(List.of("Stand settings", "playersCanEjectStandDisc"));
			allowedBefore = allow.get();
			allow.set(allowed);
			at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
		}

		void setAllowed(boolean allowed) {
			allow.set(allowed);
		}

		FakePlayer player(String name) {
			FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
			player.moveTo(at.x, at.y, at.z, 0, 0);
			player.getAbilities().instabuild = false;
			players.add(player);
			return player;
		}

		StandType type(ResourceLocation id) {
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(id);
			helper.assertTrue(type != null, "Missing registered Stand " + id);
			return type;
		}

		// not a plain new Stand: a part gone, a skin of its own and progress, so that a copy that loses any shows
		StandPower giveStand(FakePlayer player) {
			StandPower power = PowerClass.STAND.attachGet(player);
			StandInstance stand = new StandInstance(type(STAND_ID));
			stand.removePart(StandPart.LEGS);
			stand.setCustomSkin(Optional.of(JojoMod.resLoc("gametest_eject_skin")));
			helper.assertTrue(StandPowerTransitions.insert(power, stand).applied(), "Fixture: could not give Magician's Red");
			power.skipProgression();
			power.setResolveLevel(2);
			return power;
		}

		ItemStack discInInventory(FakePlayer player) {
			Inventory inventory = player.getInventory();
			for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
				if (inventory.getItem(slot).is(ModItems.STAND_DISC.get())) {
					return inventory.getItem(slot);
				}
			}
			return ItemStack.EMPTY;
		}

		List<ItemEntity> droppedDiscs(FakePlayer player) {
			return level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4.0D),
					item -> item.isAlive() && item.getItem().is(ModItems.STAND_DISC.get()));
		}

		int discs(FakePlayer player) {
			return (discInInventory(player).isEmpty() ? 0 : 1) + droppedDiscs(player).size();
		}

		@Override
		public void close() {
			allow.set(allowedBefore);
			for (FakePlayer player : players) {
				player.getAbilities().instabuild = false;
				if (!discInInventory(player).isEmpty() && StandDiscItem.isPutOut(discInInventory(player))) {
					holders.takeFromDisc(STAND_ID);
				}
				droppedDiscs(player).forEach(item -> {
					if (StandDiscItem.isPutOut(item.getItem())) {
						holders.takeFromDisc(STAND_ID);
					}
					item.discard();
				});
				PowerClass.STAND.attachGet(player).setStand(null);
				holders.setHeld(player.getUUID(), null);
				player.getInventory().clearContent();
				player.discard();
			}
			helper.assertTrue(holders.save(new CompoundTag(), level.registryAccess()).equals(holdersBefore),
					"The taken-Stand records were not left as they were");
		}
	}
}
