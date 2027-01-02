package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.api.creature.CreatureTurnedEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.creature.CreatureTurning;
import rotp.core.subsystems.uniqueness.CreatureStandRegistry;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureReplacementGameTests {
	private static final String BATCH = "jojo_ripples_creature_replacement_";
	private static final String COOLDOWN = "gametest_turning_cooldown";
	private final WorldHistoryScene scene;
	private final GameTestHelper helper;
	private final List<LivingEntity> turns = new ArrayList<>();

	private CreatureReplacementGameTests(GameTestHelper helper) {
		this.helper = helper;
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		scene.afterTest(GameTestStandUsers.counted(scene.server)::close);
		Consumer<CreatureTurnedEvent> report = event -> turns.add(event.getInto());
		NeoForge.EVENT_BUS.addListener(CreatureTurnedEvent.class, report);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(report));
	}

	@GameTest(template = "empty", batch = BATCH + "powder")
	public static void thePowderChangesTheMountTwiceAndLeavesOneStand(GameTestHelper helper) {
		CreatureReplacementGameTests test = new CreatureReplacementGameTests(helper);
		Horse horse = helper.spawnWithNoFreeWill(EntityType.HORSE, 2, 2, 2);
		ServerPlayer rider = test.scene.player(1.5, 2, 2.5);
		horse.tameWithName(rider);
		helper.assertTrue(rider.startRiding(horse, true), "Fixture: the rider is mounted");
		StandInstance stand = give(horse, ModStands.THE_WORLD.get());
		StandPower power = StandPower.get(horse);
		helper.assertTrue(((EntityStandType) power.getPowerType()).summon(horse, power, entity -> {}, true),
				"Fixture: the Stand is out");
		StandEntity out = power.getSummonedStandEntity();
		Donkey donkey = test.powder(horse, EntityType.DONKEY);
		test.requireOnly(donkey, stand);
		helper.assertTrue(out.isRemoved() && !power.hasAnythingToHandOver(), "the old mount has called its Stand back and let go");
		Horse back = test.powder(donkey, EntityType.HORSE);
		EventHooks.onLivingConvert(horse, donkey);
		test.requireOnly(back, stand);
		helper.assertTrue(test.turns.equals(List.of(donkey, back)) && !StandPower.get(donkey).hasAnythingToHandOver(),
				"each turn is told once and the donkey has let go");
		helper.assertTrue(rider.getVehicle() == back && rider.getUUID().equals(back.getOwnerUUID()), "the rider still owns and rides it");
		helper.runAfterDelay(2, () -> {
			test.requireOnly(back, stand);
			int remaining = StandPower.get(back).getAbilityCooldown(COOLDOWN);
			helper.assertTrue(remaining > 0 && remaining < 100, "the power still ticks: " + remaining);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH + "own")
	public static void thePowderRespectsTheNewBodysOwnStandAndALaterLoad(GameTestHelper helper) {
		CreatureReplacementGameTests test = new CreatureReplacementGameTests(helper);
		Mob cow = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 2);
		give(cow, ModStands.THE_WORLD.get());
		List<StandInstance> own = new ArrayList<>();
		Consumer<EntityJoinLevelEvent> roll = event -> {
			if (event.getEntity() instanceof Mob mob && mob.getType() == EntityType.PIG && mob.level() == test.scene.level) {
				own.add(give(mob, ModStands.STAR_PLATINUM.get()));
			}
		};
		NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, roll);
		test.scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(roll));
		Mob pig = test.powder(cow, EntityType.PIG);
		test.requireOnly(pig, own.getFirst());
		StandPower.get(pig).setResolveLevel(1);
		pig.load(pig.saveWithoutId(new CompoundTag()));
		EventHooks.onLivingConvert(cow, pig);
		helper.assertTrue(StandPower.get(pig).getPowerType() == ModStands.STAR_PLATINUM.get()
				&& StandPower.get(pig).getResolveLevel() == 1 && test.turns.equals(List.of(pig)),
				"a later load stands and the same pair is not told again");
		helper.succeed();
	}

	// The transformation powder saves both bodies into one tag, restores the new id and seats the riders before Post.
	// To be run with Twilight Forest in the server's mods as well: then it is the powder's own.
	@SuppressWarnings("unchecked")
	private <T extends Mob> T powder(Mob from, EntityType<T> type) {
		if (ModList.get().isLoaded("twilightforest")) {
			try {
				helper.assertTrue((boolean) Class.forName("twilightforest.util.entities.EntityUtil")
						.getMethod("convertEntity", LivingEntity.class, EntityType.class).invoke(null, from, type), "the powder changes it");
			}
			catch (ReflectiveOperationException failure) {
				throw new AssertionError("The powder is another one now", failure);
			}
			return (T) turns.getLast();
		}
		helper.assertTrue(EventHooks.canLivingConvert(from, type, ticks -> {}), "Fixture: the turn is allowed");
		List<Entity> passengers = from.getPassengers();
		T body = from.convertTo(type, true);
		UUID id = body.getUUID();
		helper.assertTrue(!id.equals(from.getUUID()) && body.isAddedToLevel(), "Fixture: the new body entered under its own id");
		body.load(from.saveWithoutId(body.saveWithoutId(new CompoundTag())));
		helper.assertTrue(body.getUUID().equals(from.getUUID()), "Fixture: the old body's data was loaded");
		body.setUUID(id);
		body.setHealth(body.getMaxHealth());
		passengers.forEach(rider -> rider.startRiding(body, true));
		EventHooks.onLivingConvert(from, body);
		return body;
	}

	@GameTest(template = "empty", batch = BATCH + "villager")
	public static void aVillagerThatKeepsItsIdKeepsItsStandThroughInfectionAndCure(GameTestHelper helper) {
		CreatureReplacementGameTests test = new CreatureReplacementGameTests(helper);
		Villager villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 2, 2, 2);
		StandInstance stand = give(villager, ModStands.SILVER_CHARIOT.get());
		ZombieVillager infected = test.replace(villager, EntityType.ZOMBIE_VILLAGER);
		test.requireOnly(infected, stand);
		Villager cured = test.replace(infected, EntityType.VILLAGER);
		EventHooks.onLivingConvert(infected, cured);
		test.requireOnly(cured, stand);
		helper.assertTrue(test.turns.equals(List.of(infected, cured)), "one turn each way, including the cure followed by Post");
		helper.succeed();
	}

	// To be run with MCA in the server's mods: nothing to see without it.
	@SuppressWarnings("unchecked")
	@GameTest(template = "empty", batch = BATCH + "mca")
	public static void aVillagerOfMcaKeepsItsStandThroughInfectionAndCure(GameTestHelper helper) {
		var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("mca", "male_villager"));
		if (type.isEmpty()) {
			helper.assertFalse(ModList.get().isLoaded("mca"), "MCA is there without its villager");
			helper.succeed();
			return;
		}
		CreatureReplacementGameTests test = new CreatureReplacementGameTests(helper);
		Mob villager = helper.spawnWithNoFreeWill((EntityType<? extends Mob>) type.get(), 2, 2, 2);
		StandInstance stand = give(villager, ModStands.SILVER_CHARIOT.get());
		Mob infected = villager.convertTo(EntityType.ZOMBIE_VILLAGER, false);
		helper.assertTrue(infected != null && infected.getUUID().equals(villager.getUUID()), "Fixture: MCA changes the body under the same id");
		test.requireOnly(infected, stand);
		Mob cured = infected.convertTo(EntityType.VILLAGER, false);
		EventHooks.onLivingConvert(infected, cured);
		test.requireOnly(cured, stand);
		helper.assertTrue(test.turns.equals(List.of(infected, cured)), "one turn each way: " + test.turns);
		helper.succeed();
	}

	private <T extends Mob> T replace(Mob from, EntityType<T> type) {
		T body = type.create(scene.level);
		body.copyPosition(from);
		body.setUUID(from.getUUID());
		helper.assertTrue(scene.level.getEntity(body.getUUID()) == from, "Fixture: the old body still holds the id");
		from.discard();
		helper.assertTrue(scene.level.addFreshEntity(body), "Fixture: the replacement was admitted");
		CreatureTurning.convertedTo(from, body);
		helper.assertTrue(!StandPower.get(from).hasAnythingToHandOver(), "the former body has let go");
		return body;
	}

	private static StandInstance give(Mob user, StandType type) {
		StandPower power = PowerClass.STAND.attachGet(user);
		power.setStand(type);
		power.setResolveLevel(2);
		power.restoreAbilityCooldown(COOLDOWN, 100);
		return power.getStandInstance().orElseThrow();
	}

	private void requireOnly(Mob body, StandInstance stand) {
		StandPower power = StandPower.get(body);
		helper.assertTrue(power != null && power.getStandInstance().orElse(null) == stand
				&& power.getUser() == body && power.getResolveLevel() == 2 && !power.isSummoned(),
				"the same level 2 Stand belongs to " + body + ", found " + StandPower.getOptional(body).flatMap(StandPower::getStandInstance));
		var rows = CreatureStandRegistry.get(scene.server).rows();
		UUID id = body.getUUID();
		helper.assertTrue(scene.level.getEntity(id) == body && rows.keySet().equals(Set.of(id))
				&& rows.get(id).stands().equals(Set.of(stand.getStandId())) && rows.get(id).kind().equals(EntityType.getKey(body.getType()))
				&& StandHolders.get(scene.server).getHeld(id) == null, "only the current creature is on record: " + rows);
		List<Mob> users = scene.level.getEntitiesOfClass(Mob.class, new AABB(scene.at(2, 2, 2)).inflate(8),
				mob -> mob.isAlive() && StandPower.getOptional(mob).flatMap(StandPower::getStandInstance).isPresent());
		helper.assertTrue(users.equals(List.of(body)) && scene.itemsAround() == 0, "one user and nothing on the ground: " + users);
	}
}
