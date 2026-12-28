package rotp.core.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import rotp.core.JojoModConfig;
import rotp.core.adventure.npc.DummyStuff;
import rotp.core.adventure.npc.PowerUserMobEntity;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.item.ItemExpireEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandDiscLifecycleGameTests {
	private static final ResourceLocation STAR = JojoMod.resLoc("star_platinum");
	private static final ResourceLocation WORLD = JojoMod.resLoc("the_world");

	@GameTest(template = "empty", timeoutTicks = 30)
	public static void discIdentitySurvivesReloadAndRetiresOnce(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			ItemStack first = f.marked();
			ItemStack second = f.marked();
			StandDiscItem.markPutOut(f.player, first);
			ItemStack copy = ItemStack.parse(f.level.registryAccess(), first.save(f.level.registryAccess())).orElseThrow();
			CompoundTag tag = copy.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
			helper.assertTrue(tag.hasUUID(StandDiscItem.PUT_OUT_TAG), "A transferred disc needs its own saved UUID");
			String key = tag.getUUID(StandDiscItem.PUT_OUT_TAG).toString();
			StandHolders loaded = StandHolders.load(f.save(), f.level.registryAccess());
			helper.assertTrue(loaded.getOnDisc(STAR) == f.starBefore + 2
					&& loaded.save(new CompoundTag(), f.level.registryAccess()).equals(f.save())
					&& STAR.toString().equals(f.save().getCompound("OnDisc").getString(key)),
					"Two extractions must survive reload as separate records");
			helper.assertTrue(StandDiscItem.giveStandFromDisc(f.mob, copy) && !StandDiscItem.isPutOut(copy),
					"A mob could not take a saved disc");
			helper.assertTrue(!f.save().getCompound("OnDisc").contains(key)
					&& f.holders.getOnDisc(STAR) == f.starBefore + 1, "Insertion retired the wrong disc");
			helper.assertTrue(!StandDiscItem.giveStandFromDisc(f.mob, second) && StandDiscItem.isPutOut(second),
					"Refused insertion must leave the disc intact");
			StandDiscItem.takePutOut(f.player, first);
			StandDiscItem.takePutOut(f.player, disc(STAR));
			helper.assertTrue(f.holders.getOnDisc(STAR) == f.starBefore + 1,
					"A stale copy or unmarked disc spent another disc's record");
			f.player.getAbilities().instabuild = true;
			f.player.setItemInHand(InteractionHand.MAIN_HAND, second);
			helper.assertTrue(second.use(f.level, f.player, InteractionHand.MAIN_HAND).getResult().consumesAction()
					&& second.getCount() == 1 && !StandDiscItem.isPutOut(second)
					&& f.holders.getOnDisc(STAR) == f.starBefore, "Creative reuse left a reservation");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 30)
	public static void droppedDiscsRetireOnlyOnDestruction(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			ItemStack carried = f.marked();
			for (Entity.RemovalReason reason : List.of(Entity.RemovalReason.UNLOADED_TO_CHUNK,
					Entity.RemovalReason.CHANGED_DIMENSION, Entity.RemovalReason.DISCARDED)) {
				f.drop(carried.copy()).remove(reason);
				f.checkOne("Transfer " + reason);
			}
			ItemEntity pickup = f.drop(carried);
			pickup.playerTouch(f.player);
			helper.assertTrue(pickup.isRemoved() && StandDiscItem.isPutOut(f.player.getInventory().getItem(0)),
					"Pickup did not transfer the marked disc");
			f.checkOne("Pickup");
			var sources = f.level.damageSources();
			for (DamageSource source : List.of(sources.inFire(), sources.lava(), sources.cactus(), sources.explosion(null, null))) {
				ItemEntity dropped = f.drop(f.marked());
				dropped.hurt(source, 1);
				helper.assertTrue(!dropped.isRemoved() && f.holders.getOnDisc(STAR) == f.starBefore + 2,
						"Nonfatal damage retired a disc");
				dropped.hurt(source, 10);
				helper.assertTrue(dropped.isRemoved(), "Damage failed to destroy a disc");
				f.checkOne("Lethal " + source);
			}
			f.drop(f.marked()).kill();
			f.checkOne("Kill");
			ItemEntity lost = f.drop(f.marked());
			lost.setPos(lost.getX(), f.level.getMinBuildHeight() - 65, lost.getZ());
			lost.checkBelowWorld();
			f.checkOne("Void");
			ItemEntity old = f.drop(f.marked());
			old.lifespan = 1;
			Consumer<ItemExpireEvent> extend = event -> {
				if (event.getEntity() == old) event.addExtraLife(1);
			};
			NeoForge.EVENT_BUS.addListener(ItemExpireEvent.class, extend);
			try {
				old.tick();
				helper.assertTrue(!old.isRemoved() && f.holders.getOnDisc(STAR) == f.starBefore + 2,
						"An extended lifetime spent a record");
			}
			finally {
				NeoForge.EVENT_BUS.unregister(extend);
			}
			old.tick();
			helper.assertTrue(old.isRemoved(), "Expiry did not discard the disc");
			f.checkOne("Expiry");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 30)
	public static void discsInLostContainersRetire(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
			shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(f.marked())));
			f.drop(shulker.copy()).discard();
			helper.assertTrue(f.holders.getOnDisc(STAR) == f.starBefore + 1, "A picked-up shulker box gave up its disc");
			f.drop(shulker).kill();
			helper.assertTrue(f.holders.getOnDisc(STAR) == f.starBefore, "A killed shulker box kept its disc reserved");
			ItemStack inner = new ItemStack(Items.BUNDLE);
			inner.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(f.marked())));
			ItemStack outer = new ItemStack(Items.BUNDLE);
			outer.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(inner)));
			ItemEntity old = f.drop(outer);
			old.lifespan = 1;
			old.tick();
			helper.assertTrue(old.isRemoved() && f.holders.getOnDisc(STAR) == f.starBefore,
					"An expired bundle in a bundle kept its disc reserved");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 30)
	public static void mobDeathDiscStaysTakenUntilDestroyed(GameTestHelper helper) {
		ModConfigSpec.BooleanValue keep = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Keep Powers After Death", "keepStandOnDeath"));
		ModConfigSpec.BooleanValue drop = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Keep Powers After Death", "dropStandDisc"));
		boolean kept = keep.get();
		boolean dropped = drop.get();
		try (Fixture f = new Fixture(helper)) {
			keep.set(false);
			drop.set(true);
			f.power.setStand(JojoRegistries.DEFAULT_STANDS_REG.get(STAR));
			GameTestDeaths.die(f.mob, f.mob.damageSources().generic());
			ItemEntity item = f.onlyDrop();
			f.checkOne("A mob's death disc");
			item.kill();
			helper.assertTrue(f.holders.getOnDisc(STAR) == f.starBefore, "Death disc survived destruction");
		}
		finally {
			keep.set(kept);
			drop.set(dropped);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 30)
	public static void dummySwapTransfersOnlyOnSuccess(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			f.power.setStand(JojoRegistries.DEFAULT_STANDS_REG.get(STAR));
			f.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.STAND_DISC.get()));
			helper.assertTrue(DummyStuff.mobInteract(f.mob, f.player, InteractionHand.MAIN_HAND) == InteractionResult.FAIL
					&& f.drops().isEmpty(), "A refused swap duplicated the dummy's Stand");
			ItemStack replacement = disc(WORLD);
			StandDiscItem.markPutOut(f.player, replacement);
			f.player.setItemInHand(InteractionHand.MAIN_HAND, replacement);
			helper.assertTrue(DummyStuff.mobInteract(f.mob, f.player, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS
					&& replacement.isEmpty() && f.holders.getOnDisc(WORLD) == f.worldBefore
					&& f.power.getPowerType() == JojoRegistries.DEFAULT_STANDS_REG.get(WORLD),
					"The dummy did not retire the incoming disc");
			f.checkOne("Dummy swap");
			f.onlyDrop().kill();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void survivalDummySwapLeavesTheOldDiscToThePlayer(GameTestHelper helper) {
		Fixture f = new Fixture(helper);
		PowerUserMobEntity dummy = helper.spawn(ModEntityTypes.CHARACTER.get(), new Vec3(2.5, 2, 2.5));
		try {
			dummy.setNoAi(true);
			PowerClass.STAND.attachGet(dummy).setStand(JojoRegistries.DEFAULT_STANDS_REG.get(STAR));
			ItemStack replacement = disc(WORLD);
			StandDiscItem.markPutOut(f.player, replacement);
			f.player.setItemInHand(InteractionHand.MAIN_HAND, replacement);
			helper.assertTrue(DummyStuff.mobInteract(dummy, f.player, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS,
					"The dummy refused the swap");
			ItemEntity old = f.onlyDrop();
			helper.assertTrue(f.player.getUUID().equals(old.getTarget()),
					"The swapped-out disc is not left to the player who swapped");
			old.setPos(dummy.getX(), dummy.getY(), dummy.getZ());
			old.setDeltaMovement(Vec3.ZERO);
			helper.runAfterDelay(50, () -> {
				try {
					old.playerTouch(dummy.asPlayer());
					helper.assertTrue(!old.isRemoved() && old.isAddedToLevel()
							&& !dummy.asPlayer().getInventory().contains(stack -> stack.is(ModItems.STAND_DISC.get())),
							"The dummy picked up the disc it swapped out");
					helper.assertTrue(StandDiscItem.isPutOut(old.getItem()) && f.holders.getOnDisc(STAR) == f.starBefore + 1,
							"The swapped-out disc is no longer the one on the ground");
					old.kill();
				}
				finally {
					dummy.discard();
					f.close();
				}
				helper.succeed();
			});
		}
		catch (RuntimeException | Error error) {
			dummy.discard();
			f.close();
			throw error;
		}
	}

	@GameTest(template = "empty", timeoutTicks = 30)
	public static void creativeDummySwapMakesNoReplacementDisc(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper)) {
			f.power.setStand(JojoRegistries.DEFAULT_STANDS_REG.get(STAR));
			f.player.getAbilities().instabuild = true;
			ItemStack replacement = disc(WORLD);
			StandDiscItem.markPutOut(f.player, replacement);
			f.player.setItemInHand(InteractionHand.MAIN_HAND, replacement);
			helper.assertTrue(DummyStuff.mobInteract(f.mob, f.player, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS
					&& f.power.getPowerType() == JojoRegistries.DEFAULT_STANDS_REG.get(WORLD),
					"Creative could not replace the dummy's Stand");
			helper.assertTrue(replacement.getCount() == 1 && !StandDiscItem.isPutOut(replacement)
					&& f.holders.getOnDisc(WORLD) == f.worldBefore,
					"Creative did not keep an unmarked copy of the incoming disc");
			helper.assertTrue(f.drops().isEmpty() && f.holders.getOnDisc(STAR) == f.starBefore,
					"Creative issued a disc for the dummy's previous Stand");

			f.player.getAbilities().instabuild = false;
			f.player.setItemInHand(InteractionHand.MAIN_HAND, f.marked());
			helper.assertTrue(DummyStuff.mobInteract(f.mob, f.player, InteractionHand.MAIN_HAND) == InteractionResult.SUCCESS
					&& f.player.getMainHandItem().isEmpty() && f.holders.getOnDisc(WORLD) == f.worldBefore + 1,
					"Survival failed to exchange discs with the dummy");
			f.onlyDrop().kill();
		}
		helper.succeed();
	}

	private static ItemStack disc(ResourceLocation id) {
		return StandDiscItem.withStand(new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(id)));
	}

	private static final class Fixture implements AutoCloseable {
		final GameTestHelper helper;
		final ServerLevel level;
		final Vec3 at;
		final FakePlayer player;
		final Pig mob;
		final StandPower power;
		final StandHolders holders;
		final int starBefore;
		final int worldBefore;
		final int takenBefore;
		final List<ItemEntity> prior;

		Fixture(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			at = helper.absoluteVec(new Vec3(2.5, 2, 2.5));
			prior = level.getEntitiesOfClass(ItemEntity.class, area());
			player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "DiscLifecycle"));
			player.moveTo(at.x, at.y, at.z);
			player.getAbilities().instabuild = false;
			mob = EntityType.PIG.create(level);
			mob.moveTo(at.x, at.y, at.z);
			power = PowerClass.STAND.attachGet(mob);
			holders = StandHolders.get(level.getServer());
			starBefore = holders.getOnDisc(STAR);
			worldBefore = holders.getOnDisc(WORLD);
			takenBefore = holders.counter.getSeenOnServer(STAR);
		}

		CompoundTag save() {
			return holders.save(new CompoundTag(), level.registryAccess());
		}

		ItemStack marked() {
			ItemStack stack = disc(STAR);
			StandDiscItem.markPutOut(player, stack);
			return stack;
		}

		void checkOne(String event) {
			helper.assertTrue(holders.getOnDisc(STAR) == starBefore + 1
					&& holders.counter.getSeenOnServer(STAR) == takenBefore + 1,
					event + " left an incorrect disc or server count");
		}

		ItemEntity drop(ItemStack stack) {
			ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack);
			helper.assertTrue(level.addFreshEntity(item), "Could not spawn disc");
			return item;
		}

		AABB area() {
			return new AABB(at, at).inflate(3);
		}

		List<ItemEntity> drops() {
			return level.getEntitiesOfClass(ItemEntity.class, area(),
					item -> !prior.contains(item) && item.getItem().is(ModItems.STAND_DISC.get()));
		}

		ItemEntity onlyDrop() {
			List<ItemEntity> items = drops();
			helper.assertTrue(items.size() == 1 && StandDiscItem.isPutOut(items.getFirst().getItem()),
					"Expected one marked disc after extraction");
			return items.getFirst();
		}

		@Override
		public void close() {
			player.getAbilities().instabuild = false;
			player.getInventory().clearContent();
			holders.setHeld(player.getUUID(), null);
			player.discard();
			mob.discard();
			drops().forEach(ItemEntity::kill);
			while (holders.getOnDisc(STAR) > starBefore && holders.takeFromDisc(STAR)) {
			}
			while (holders.getOnDisc(WORLD) > worldBefore && holders.takeFromDisc(WORLD)) {
			}
		}
	}
}
