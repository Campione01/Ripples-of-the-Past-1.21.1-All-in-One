package rotp.core.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions.Result;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.mechanics.standdisc.StandDiscEject;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A disc that holds a Stand reaches the world or its holder, or the Stand does not leave. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandDiscDeliveryGameTests {
	private static final ResourceLocation SILVER = JojoMod.resLoc("silver_chariot");
	private static final ResourceLocation MAGICIAN = JojoMod.resLoc("magicians_red");
	private static final ResourceLocation CRAZY = JojoMod.resLoc("crazy_diamond");

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void ejectWithNoRoomKeepsTheStandWhenItsDiscIsRefused(GameTestHelper helper) {
		try (Scene s = new Scene(helper, "DiscRefusedEject")) {
			for (int slot = 0; slot < s.player.getInventory().items.size(); slot++) {
				s.player.getInventory().items.set(slot, new ItemStack(Items.STONE));
			}
			StandPower power = PowerClass.STAND.attachGet(s.player);
			power.setStand(s.type(SILVER));
			int before = s.holders.getOnDisc(SILVER);
			TransitionContext context = new TransitionContext(JojoMod.resLoc("disc_delivery_test"), s.player);
			s.refuseDiscEntities();
			Result refused = StandDiscEject.eject(power, s.player, context);
			s.allow();
			helper.assertTrue(!refused.applied() && power.getPowerType() == s.type(SILVER)
					&& s.holders.getOnDisc(SILVER) == before && s.discs().isEmpty(),
					"A refused disc took the Stand with it: applied " + refused.applied() + ", on discs "
							+ s.holders.getOnDisc(SILVER) + " (was " + before + ")");
			Result ejected = StandDiscEject.eject(power, s.player, context);
			List<ItemEntity> discs = s.discs();
			helper.assertTrue(ejected.applied() && !power.hasPower() && s.holders.getOnDisc(SILVER) == before + 1
					&& discs.size() == 1 && StandDiscItem.isPutOut(discs.getFirst().getItem()),
					"With no inventory room the disc did not drop");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void refusedTossKeepsTheOldStandsDisc(GameTestHelper helper) {
		for (boolean tossCancelled : new boolean[] { true, false }) {
			try (Scene s = new Scene(helper, "DiscRefusedToss")) {
				StandPower power = PowerClass.STAND.attachGet(s.player);
				power.setStand(s.type(MAGICIAN));
				int before = s.holders.getOnDisc(MAGICIAN);
				ItemStack disc = StandDiscItem.withStand(new StandInstance(s.type(SILVER)));
				s.player.setItemInHand(InteractionHand.MAIN_HAND, disc);
				if (tossCancelled) {
					s.cancelTosses();
				}
				else {
					s.refuseDiscEntities();
				}
				// as the server does it: the hand then holds what use() returned
				boolean used = s.player.gameMode.useItem(s.player, s.level, disc, InteractionHand.MAIN_HAND).consumesAction();
				s.allow();
				ItemStack inHand = s.player.getMainHandItem();
				StandInstance kept = StandDiscItem.getStandInstance(inHand);
				helper.assertTrue(used && power.getPowerType() == s.type(SILVER) && kept != null
						&& MAGICIAN.equals(kept.getStandId()) && StandDiscItem.isPutOut(inHand)
						&& s.holders.getOnDisc(MAGICIAN) == before + 1 && s.discs().isEmpty(),
						(tossCancelled ? "A cancelled toss" : "A refused item entity") + " lost the old Stand's disc: hand "
								+ inHand + ", on discs " + s.holders.getOnDisc(MAGICIAN) + " (was " + before + ")");
				StandDiscItem.takePutOut(s.player, inHand);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void deathDiscWaitsForTheDeathAndItsEntity(GameTestHelper helper) {
		ModConfigSpec.BooleanValue keep = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Keep Powers After Death", "keepStandOnDeath"));
		ModConfigSpec.BooleanValue drop = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Keep Powers After Death", "dropStandDisc"));
		boolean kept = keep.get();
		boolean dropped = drop.get();
		try (Scene s = new Scene(helper, "DiscDeath")) {
			keep.set(false);
			drop.set(true);
			Pig mob = EntityType.PIG.create(s.level);
			mob.moveTo(s.at.x, s.at.y, s.at.z);
			PowerClass.STAND.attachGet(mob).setStand(s.type(CRAZY));
			int before = s.holders.getOnDisc(CRAZY);
			Consumer<LivingDeathEvent> rescue = event -> {
				if (event.getEntity() == mob) event.setCanceled(true);
			};
			NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, rescue);
			try {
				helper.assertTrue(!GameTestDeaths.die(mob, mob.damageSources().generic()), "Fixture: the death was not cancelled");
			}
			finally {
				NeoForge.EVENT_BUS.unregister(rescue);
			}
			helper.assertTrue(s.discs().isEmpty() && s.holders.getOnDisc(CRAZY) == before,
					"A cancelled death dropped the Stand's disc");
			s.refuseDiscEntities();
			GameTestDeaths.die(mob, mob.damageSources().generic());
			s.allow();
			helper.assertTrue(s.discs().isEmpty() && s.holders.getOnDisc(CRAZY) == before,
					"A refused death disc stayed reserved: on discs " + s.holders.getOnDisc(CRAZY) + " (was " + before + ")");
			GameTestDeaths.die(mob, mob.damageSources().generic());
			List<ItemEntity> discs = s.discs();
			helper.assertTrue(discs.size() == 1 && StandDiscItem.isPutOut(discs.getFirst().getItem())
					&& s.holders.getOnDisc(CRAZY) == before + 1, "An accepted death dropped no disc");
			mob.discard();
		}
		finally {
			keep.set(kept);
			drop.set(dropped);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aDeathWithoutDropsStillLeavesTheDisc(GameTestHelper helper) {
		ModConfigSpec.BooleanValue keep = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Keep Powers After Death", "keepStandOnDeath"));
		ModConfigSpec.BooleanValue drop = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Keep Powers After Death", "dropStandDisc"));
		boolean kept = keep.get();
		boolean dropped = drop.get();
		Scene s = new Scene(helper, "DiscDeathNoDrops");
		Pig fallen = EntityType.PIG.create(s.level);
		Pig spared = EntityType.PIG.create(s.level);
		Runnable cleanup = () -> {
			fallen.discard();
			spared.discard();
			s.close();
		};
		try {
			keep.set(false);
			drop.set(true);
			fallen.moveTo(s.at.x, s.at.y, s.at.z);
			spared.moveTo(s.at.x, s.at.y, s.at.z);
			PowerClass.STAND.attachGet(fallen).setStand(s.type(CRAZY));
			PowerClass.STAND.attachGet(spared).setStand(s.type(SILVER));
			int crazyBefore = s.holders.getOnDisc(CRAZY);
			int silverBefore = s.holders.getOnDisc(SILVER);
			Consumer<LivingDeathEvent> rescue = event -> {
				if (event.getEntity() == spared) event.setCanceled(true);
			};
			NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, rescue);
			try {
				NeoForge.EVENT_BUS.post(new LivingDeathEvent(spared, spared.damageSources().generic()));
			}
			finally {
				NeoForge.EVENT_BUS.unregister(rescue);
			}
			// as a spectator's death or a death its killer turns into a conversion: no drops follow
			fallen.setHealth(0);
			NeoForge.EVENT_BUS.post(new LivingDeathEvent(fallen, fallen.damageSources().generic()));
			keep.set(kept);
			drop.set(dropped);
			helper.runAfterDelay(2, () -> {
				try {
					List<ItemEntity> discs = s.discs();
					StandInstance onDisc = discs.size() == 1 ? StandDiscItem.getStandInstance(discs.getFirst().getItem()) : null;
					helper.assertTrue(onDisc != null && CRAZY.equals(onDisc.getStandId())
							&& StandDiscItem.isPutOut(discs.getFirst().getItem()) && s.holders.getOnDisc(CRAZY) == crazyBefore + 1
							&& s.holders.getOnDisc(SILVER) == silverBefore,
							"A death without drops left " + discs.size() + " discs, " + onDisc + "; on discs "
									+ s.holders.getOnDisc(CRAZY) + "/" + s.holders.getOnDisc(SILVER));
					helper.succeed();
				}
				finally {
					cleanup.run();
				}
			});
		}
		catch (RuntimeException failure) {
			keep.set(kept);
			drop.set(dropped);
			cleanup.run();
			throw failure;
		}
	}

	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final ServerLevel level;
		final Vec3 at;
		final FakePlayer player;
		final StandHolders holders;
		final ModConfigSpec.ConfigValue<Boolean> unique;
		final boolean wasUnique;
		final List<ItemEntity> prior;
		Consumer<EntityJoinLevelEvent> refuseJoin;
		Consumer<ItemTossEvent> cancelToss;

		Scene(GameTestHelper helper, String name) {
			this.helper = helper;
			level = helper.getLevel();
			at = helper.absoluteVec(new Vec3(2.5, 2, 2.5));
			prior = level.getEntitiesOfClass(ItemEntity.class, area());
			player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
			player.moveTo(at.x, at.y, at.z);
			player.getAbilities().instabuild = false;
			holders = StandHolders.get(level.getServer());
			unique = JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "Stand uniqueness", "uniquePlayerStands"));
			wasUnique = unique.get();
			// Other tests' players may hold these Stands: only delivery is under test here.
			unique.set(false);
		}

		StandType type(ResourceLocation id) {
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(id);
			helper.assertTrue(type != null, "Missing registered Stand " + id);
			return type;
		}

		void refuseDiscEntities() {
			refuseJoin = event -> {
				if (event.getEntity() instanceof ItemEntity item && item.getItem().getItem() instanceof StandDiscItem
						&& area().contains(item.position())) {
					event.setCanceled(true);
				}
			};
			NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, refuseJoin);
		}

		void cancelTosses() {
			cancelToss = event -> {
				if (event.getPlayer() == player) event.setCanceled(true);
			};
			NeoForge.EVENT_BUS.addListener(ItemTossEvent.class, cancelToss);
		}

		void allow() {
			if (refuseJoin != null) NeoForge.EVENT_BUS.unregister(refuseJoin);
			if (cancelToss != null) NeoForge.EVENT_BUS.unregister(cancelToss);
			refuseJoin = null;
			cancelToss = null;
		}

		AABB area() {
			return new AABB(at, at).inflate(3);
		}

		List<ItemEntity> discs() {
			return level.getEntitiesOfClass(ItemEntity.class, area(),
					item -> !prior.contains(item) && item.getItem().getItem() instanceof StandDiscItem);
		}

		@Override
		public void close() {
			allow();
			StandPower power = StandPower.get(player);
			if (power != null) power.setStand(null);
			player.getInventory().clearContent();
			holders.setHeld(player.getUUID(), null);
			player.discard();
			discs().forEach(ItemEntity::kill);
			unique.set(wasUnique);
		}
	}
}
