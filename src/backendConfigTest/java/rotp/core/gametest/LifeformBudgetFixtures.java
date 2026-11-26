package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class LifeformBudgetFixtures {
	static final String NAMESPACE = "budget_fixture";
	private record Type(EntityType<? extends Mob> value, Supplier<AttributeSupplier.Builder> attributes) {}
	private static final Map<ResourceLocation, Type> TYPES = new LinkedHashMap<>();

	private LifeformBudgetFixtures() {}

	static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(NAMESPACE, name); }
	static EntityType<?> type(String name) { return BuiltInRegistries.ENTITY_TYPE.getOptional(id(name)).orElseThrow(); }

	@SubscribeEvent
	public static void register(RegisterEvent event) {
		if (!enabled() || !event.getRegistryKey().equals(Registries.ENTITY_TYPE)) return;
		add("narrow_wolf", Wolf::new, MobCategory.CREATURE, 0.6F, 1.55F, Wolf::createAttributes, true);
		add("wide_wolf", Wolf::new, MobCategory.CREATURE, 0.9F, 1.95F, Wolf::createAttributes, true);
		add("npc", StoryMob::new, MobCategory.CREATURE, 0.6F, 0.6F, Rabbit::createAttributes, true);
		add("plain_humanoid", PlainMob::new, MobCategory.CREATURE, 0.6F, 1.8F, Mob::createMobAttributes, true);
		add("plain_humanoid_open", PlainMob::new, MobCategory.CREATURE, 0.6F, 1.8F, Mob::createMobAttributes, true);
		add("hostile_humanoid", HostileMob::new, MobCategory.MONSTER, 0.6F, 1.8F, Monster::createMonsterAttributes, true);
		add("hostile_ordinary", HostileMob::new, MobCategory.MONSTER, 0.6F, 1.8F, Monster::createMonsterAttributes, true);
		add("golem_shape", IronGolem::new, MobCategory.CREATURE, 0.6F, 1.8F, IronGolem::createAttributes, true);
		add("animal_shape", Rabbit::new, MobCategory.CREATURE, 0.6F, 1.8F, Rabbit::createAttributes, true);
		add("rule_kind", Rabbit::new, MobCategory.CREATURE, 0.4F, 0.5F, Rabbit::createAttributes, true);
		add("construct", Rabbit::new, MobCategory.MISC, 0.4F, 0.5F, Rabbit::createAttributes, true);
		add("no_summon", Rabbit::new, MobCategory.CREATURE, 0.4F, 0.5F, Rabbit::createAttributes, false);
		add("powered_at_birth", PoweredMob::new, MobCategory.CREATURE, 0.4F, 0.5F, Rabbit::createAttributes, true);
		add("working_villager", WorkingVillager::new, MobCategory.CREATURE, 0.6F, 1.95F, Villager::createAttributes, true);
		add("fixed", Rabbit::new, MobCategory.CREATURE, 0.4F, 0.5F, Rabbit::createAttributes, true);
		add("huge", IronGolem::new, MobCategory.CREATURE, 10, 11, IronGolem::createAttributes, true);
		event.register(Registries.ENTITY_TYPE, registry -> TYPES.forEach((id, type) -> registry.register(id, type.value())));
	}

	private static <T extends Mob> void add(String name, EntityType.EntityFactory<T> factory, MobCategory category,
			float width, float height, Supplier<AttributeSupplier.Builder> attributes, boolean summonable) {
		EntityType.Builder<T> type = EntityType.Builder.of(factory, category).sized(width, height);
		if (!summonable) type.noSummon();
		ResourceLocation id = id(name);
		TYPES.put(id, new Type(type.build(id.toString()), attributes));
	}

	@SubscribeEvent
	public static void attributes(EntityAttributeCreationEvent event) {
		TYPES.values().forEach(type -> event.put(type.value(), type.attributes().get().build()));
	}

	@SubscribeEvent
	public static void packs(AddPackFindersEvent event) {
		if (enabled()) event.addPackFinders(JojoMod.resLoc("lifeform-budget-fixtures"), PackType.SERVER_DATA,
				Component.literal("Lifeform budget fixtures"), PackSource.BUILT_IN, true, Pack.Position.TOP);
	}

	private static boolean enabled() {
		return Boolean.getBoolean("neoforge.gameTestServer") && JojoMod.MOD_ID.equals(System.getProperty("neoforge.enabledGameTestNamespaces"));
	}

	private static final class PlainMob extends PathfinderMob {
		PlainMob(EntityType<? extends PathfinderMob> type, Level level) { super(type, level); }
	}

	private static final class HostileMob extends Monster {
		HostileMob(EntityType<? extends Monster> type, Level level) { super(type, level); }
	}

	private static final class StoryMob extends Rabbit implements Npc {
		StoryMob(EntityType<? extends Rabbit> type, Level level) { super(type, level); }
	}

	private static final class PoweredMob extends Rabbit {
		PoweredMob(EntityType<? extends Rabbit> type, Level level) { super(type, level); }
		@Override
		public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType source, SpawnGroupData data) {
			SpawnGroupData actual = super.finalizeSpawn(level, difficulty, source, data);
			PowerClass.PLAYER_POWER.attachGet(this).setPowerType(ModPlayerPowers.HAMON.get());
			return actual;
		}
	}

	private static final class WorkingVillager extends Villager {
		WorkingVillager(EntityType<? extends Villager> type, Level level) { super(type, level); }
		@Override
		public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType source, SpawnGroupData data) {
			SpawnGroupData actual = super.finalizeSpawn(level, difficulty, source, data);
			setVillagerData(getVillagerData().setProfession(VillagerProfession.FARMER).setLevel(3));
			overrideXp(15);
			return actual;
		}
	}
}
