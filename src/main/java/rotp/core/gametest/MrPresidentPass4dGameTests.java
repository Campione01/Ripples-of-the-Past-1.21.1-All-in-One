package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandVirusMobGiver;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.api.stand.StandVirusMobGivers;
import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandVirusActualEffect;
import rotp.core.mrpresident.MrPresidentPlayerRooms;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** R773 pass 4d: Mr. President's Remove Key (C10) and the Coco Jumbo's awakening and Stand (C2-PF8). */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MrPresidentPass4dGameTests {
	@GameTest(template = "empty", batch = "room_multipart")
	public static void turtleRoomNeverTransfersAnExposedDragonHead(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Vec3 pos = helper.absoluteVec(new Vec3(0.5, 8, 0.5));
		var turtle = new CocoJumboTurtleEntity(level);
		var dragon = EntityType.ENDER_DRAGON.create(level);
		var pig = EntityType.PIG.create(level);
		try {
			turtle.setPos(pos);
			dragon.setPos(pos.add(0, 12, 0));
			pig.setPos(pos.add(0, 0.5, 0));
			helper.assertTrue(level.addFreshEntity(dragon) && level.addFreshEntity(pig), "Room entry setup failed");
			for (var part : dragon.getSubEntities()) part.setPos(dragon.position());
			dragon.head.setPos(pig.position());
			var guests = CocoJumboTurtleEntity.findTargets(turtle, entity -> true);
			helper.assertTrue(guests.contains(pig) && !guests.contains(dragon.head) && !guests.contains(dragon),
					"Only the pig should enter the turtle room, found " + guests);
		}
		finally {
			pig.discard();
			dragon.discard();
			turtle.discard();
		}
		helper.succeed();
	}

	private static final ResourceLocation GREEDY_GIVER = JojoMod.resLoc("gametest_pass4d_greedy_mob_giver");
	private static final String GREEDY_TAG = "rotp_gametest_pass4d_greedy_giver";

	static {
		// an add-on's generic mob giver (as Stand-Bearing Creatures' GenericMobStandGiver): it would take any mob, gives nothing
		if (StandVirusMobGivers.get(GREEDY_GIVER).isEmpty()) {
			StandVirusMobGivers.register(GREEDY_GIVER, new StandVirusMobGiver() {
				@Override
				public boolean matches(LivingEntity target) {
					return target.getTags().contains(GREEDY_TAG);
				}

				@Override
				public float survivalChance(StandVirusMobGiverContext context) {
					return 0.0F;
				}

				@Override
				public boolean giveStand(StandVirusMobGiverContext context) {
					return false;
				}

				@Override
				public float stopHealth(StandVirusMobGiverContext context) {
					return 2.5F;
				}
			});
		}
	}

	private MrPresidentPass4dGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCocoJumboNeverTakesAnotherStand(GameTestHelper helper) {
		LivingEntity turtle = helper.spawn(ModEntityTypes.COCO_JUMBO_TURTLE.get(), new BlockPos(2, 2, 2));
		try {
			StandPower power = PowerClass.STAND.attachGet(turtle);
			power.setStand(ModStands.HIEROPHANT_GREEN.get());
			helper.assertTrue(!power.hasPower(), "A Coco Jumbo took Hierophant Green: " + power.getPowerType());
			power.setStand(ModStands.MR_PRESIDENT.get());
			helper.assertTrue(power.getPowerType() == ModStands.MR_PRESIDENT.get(), "A Coco Jumbo could not take Mr. President");
		}
		finally {
			turtle.discard();
		}
		helper.succeed();
	}

	// a summoned Stand-free Coco Jumbo, Virus Inhibition III, and an add-on mob giver that would take it over
	@GameTest(template = "empty", timeoutTicks = 900, batch = "rotp_pass4d_coco_awakening")
	public static void anInhibitedArrowAwakensASummonedCocoJumbo(GameTestHelper helper) {
		LivingEntity turtle = helper.spawn(ModEntityTypes.COCO_JUMBO_TURTLE.get(), new BlockPos(2, 2, 2));
		turtle.addTag(GREEDY_TAG);
		helper.assertTrue(!PowerClass.STAND.attachGet(turtle).hasPower(), "setup: the turtle already has a Stand");
		ItemStack arrow = new ItemStack(ModItems.STAND_ARROW.get());
		arrow.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
				.getHolderOrThrow(StandVirusActualEffect.VIRUS_INHIBITION), 3);
		helper.assertTrue(StandArrowItem.onPiercedByArrow(turtle, arrow, helper.getLevel(), Optional.empty()),
				"The Arrow did not infect the Coco Jumbo");
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(!turtle.hasEffect(ModStatusEffects.STAND_VIRUS) || !turtle.isAlive(),
						"The virus is still running"))
				.thenExecute(() -> {
					StandPower power = PowerClass.STAND.attachGet(turtle);
					helper.assertTrue(turtle.isAlive() && power.getPowerType() == ModStands.MR_PRESIDENT.get(),
							"An inhibited Coco Jumbo came out of the virus " + (turtle.isAlive() ? "alive" : "dead") + " at "
									+ turtle.getHealth() + " hp with " + power.getPowerType() + ", not Mr. President");
					turtle.discard();
				})
				.thenSucceed();
	}

	// pass 4d: the friend came out of the room inside the user who took the key out
	@GameTest(template = "empty", timeoutTicks = 60)
	public static void removeKeyPutsTheFriendOutBesideTheUser(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		Map<UUID, ServerPlayer> byUuid = playersByUuid(server.getPlayerList());
		FakePlayer owner = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "MrPresidentKeyOwner"));
		try {
			Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			owner.moveTo(at.x, at.y, at.z, 0, 0);
			helper.assertTrue(helper.getLevel().addFreshEntity(owner), "Could not add the owner");
			byUuid.put(owner.getUUID(), owner);
			helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(owner), new StandInstance(ModStands.MR_PRESIDENT.get()))
					.status() == StandPowerTransitions.Status.APPLIED, "Could not give Mr. President");
			Pig pig = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 2));
			UUID pigId = pig.getUUID();
			try (var fixture = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), pigId, 2)) {
				helper.assertTrue(MrPresidentPlayerRooms.kidnap(owner, pig), "The kidnap was refused");
				MrPresidentRoomStateOwner rooms = MrPresidentRoomStateOwner.get(server);
				Entity friend = live(server, pigId);
				helper.assertTrue(friend != null && friend.level() == fixture.level
						&& rooms.isInRoom(server, owner.getUUID(), friend), "The pig is not in the room");

				MrPresidentPlayerRooms.expel(server, owner.getUUID(), false);
				friend = live(server, pigId);
				helper.assertTrue(friend != null && !rooms.isInRoom(server, owner.getUUID(), friend), "The pig was not put out");
				helper.assertTrue(!friend.getBoundingBox().intersects(owner.getBoundingBox()),
						"The pig came out inside its owner at " + friend.position() + ", owner at " + owner.position());
				helper.assertTrue(friend.level() == owner.level() && friend.distanceTo(owner) <= 3.5F,
						"The pig did not come out next to its owner: " + friend.distanceTo(owner) + " blocks");
				helper.assertTrue(friend.level().noCollision(friend, friend.getBoundingBox()), "The pig came out inside a block");
			}
		}
		finally {
			byUuid.remove(owner.getUUID());
			owner.discard();
		}
		helper.succeed();
	}

	private static Entity live(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(id);
			if (entity != null && entity.isAlive()) {
				return entity;
			}
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	private static Map<UUID, ServerPlayer> playersByUuid(PlayerList list) {
		try {
			Field field = PlayerList.class.getDeclaredField("playersByUUID");
			field.setAccessible(true);
			return (Map<UUID, ServerPlayer>) field.get(list);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not reach PlayerList.playersByUUID", error);
		}
	}
}
