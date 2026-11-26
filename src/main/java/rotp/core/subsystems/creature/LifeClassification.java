package rotp.core.subsystems.creature;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.trading.Merchant;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import rotp.core.JojoModConfig;
import rotp.core.api.creature.LifeformKindRule;
import rotp.core.api.creature.LifeformKindRules;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.entity.Humanoids;
import rotp.core.api.entity.LifeClassifier.Signs;
import rotp.core.api.entity.LifeClassifier.Verdict;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.powersystem.standpower.datapack.DataDrivenStandsLoader;
import rotp.core.powersystem.standpower.type.SummonedStand;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class LifeClassification {

	public static final TagKey<EntityType<?>> ORDINARY_SPAWN = TagKey.create(
			Registries.ENTITY_TYPE, JojoMod.resLoc("gold_experience_ordinary_spawn"));
	private static final Set<ResourceLocation> SCARY_DINOSAURS = Set.of(
			ResourceLocation.parse("scary_monsters:dinosaur"),
			ResourceLocation.parse("scary_monsters:flying_dinosaur"),
			ResourceLocation.parse("scary_monsters:aquatic_dinosaur"));
	private static final AtomicLong REVISION = new AtomicLong();
	private static final Set<String> WARNED_UNKNOWN = new HashSet<>();
	private static final Set<String> LIFE_SIGNS = Set.of("5", "7", "8", "9", "11");
	private static Snapshot snapshot;

	private LifeClassification() {}

	public static void invalidate() {
		REVISION.incrementAndGet();
	}

	public static long revision() {
		return REVISION.get();
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onServerStarted(ServerStartedEvent event) {
		data(event.getServer().overworld());
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		snapshot = null;
		WARNED_UNKNOWN.clear();
	}

	@SubscribeEvent
	public static void onTagsUpdated(TagsUpdatedEvent event) {
		if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
			invalidate();
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDatapackSync(OnDatapackSyncEvent event) {
		if (event.getPlayer() == null) {
			invalidate();
			data(event.getPlayerList().getServer().overworld());
		}
	}

	public static Verdict classify(Entity entity) {
		if (!(entity.level() instanceof ServerLevel level)) {
			throw new IllegalArgumentException("Life classification requires a server entity");
		}
		if (!(entity instanceof LivingEntity)) {
			return entity instanceof PartEntity<?> part ? classify(part.getParent()) : Verdict.NOT_LIVING;
		}
		if (entity instanceof Player) {
			return Verdict.PLAYER;
		}
		if (entity instanceof SummonedStand) {
			return Verdict.STAND;
		}
		if (entity.hasCustomName() || entity instanceof Mob mob && mob.isLeashed()) {
			return Verdict.LIFE;
		}
		Entry entry = entry(entity.getType(), level);
		if (entry.individualRule() != null) {
			return entry.individualRule().isCreature(entity) ? Verdict.LIFE : Verdict.CONSTRUCT;
		}
		return entry.livingVerdict();
	}

	public static Signs signs(EntityType<?> type, ServerLevel level) {
		return entry(type, level).signs();
	}

	private static Entry entry(EntityType<?> type, ServerLevel level) {
		Entry entry = data(level).entries().get(type);
		if (entry == null) {
			throw new IllegalArgumentException("Life classification requires a registered entity type");
		}
		return entry;
	}

	private static Snapshot data(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long revision = REVISION.get();
		if (snapshot == null || snapshot.server() != server || snapshot.revision() != revision) {
			snapshot = build(server, revision);
		}
		return snapshot;
	}

	private static Snapshot build(MinecraftServer server, long revision) {
		ServerLevel level = server.overworld();
		Set<EntityType<?>> naturalSpawns = biomeSpawns(level);
		level.registryAccess().registryOrThrow(Registries.STRUCTURE).forEach(structure ->
				structure.getModifiedStructureSettings().spawnOverrides().values().forEach(override ->
						override.spawns().unwrap().forEach(spawn -> naturalSpawns.add(spawn.type))));
		Set<String> standNamespaces = new HashSet<>();
		JojoRegistries.DEFAULT_STANDS_REG.keySet().forEach(id -> standNamespaces.add(id.getNamespace()));
		DataDrivenStandsLoader.serverDatapackStandIds().forEach(id -> standNamespaces.add(id.getNamespace()));
		standNamespaces.remove("minecraft");

		Set<EntityType<?>> summons = new HashSet<>();
		Map<ResourceLocation, Integer> summonTagSizes = new HashMap<>();
		BuiltInRegistries.ENTITY_TYPE.getTags()
				.filter(pair -> pair.getFirst().location().getPath().equals("summons"))
				.forEach(pair -> {
					List<EntityType<?>> members = activeMembers(pair.getSecond()).toList();
					summons.addAll(members);
					summonTagSizes.put(pair.getFirst().location(), members.size());
				});
		Exceptions exceptions = readExceptions();
		boolean scaryReady = SCARY_DINOSAURS.stream().allMatch(id -> BuiltInRegistries.ENTITY_TYPE.getOptional(id)
				.map(LifeformKindRules::ruleFor).isPresent());
		Map<EntityType<?>, Entry> entries = new HashMap<>();
		for (var registered : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
			ResourceLocation id = registered.getKey().location();
			EntityType<?> type = registered.getValue();
			boolean pendingDinosaur = !scaryReady && SCARY_DINOSAURS.contains(id);
			entries.put(type, inspect(type, level, exceptions, summons.contains(type), naturalSpawns.contains(type),
					standNamespaces.contains(id.getNamespace()), pendingDinosaur));
		}
		return new Snapshot(server, revision, Map.copyOf(entries), Map.copyOf(summonTagSizes));
	}

	private static Entry inspect(EntityType<?> type, ServerLevel level, Exceptions exceptions,
			boolean summon, boolean naturalSpawn, boolean standNamespace, boolean pendingDinosaur) {
		Entity probe = type == EntityType.PLAYER ? null : EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), level);
		LifeformKindRule kindRule = LifeformKindRules.ruleFor(type);
		List<Row> matches = new ArrayList<>();
		match(matches, Row.FORCE_LIFE, exceptions.life().contains(type));
		match(matches, Row.FORCE_CONSTRUCT, exceptions.constructs().contains(type));
		match(matches, Row.DECLARED, kindRule != null);
		match(matches, Row.SUMMONS, summon);
		match(matches, Row.EGG, SpawnEggItem.byId(type) != null);
		match(matches, Row.NATURAL, naturalSpawn || type.is(ORDINARY_SPAWN));
		match(matches, Row.STAND_NAMESPACE, standNamespace);
		match(matches, Row.LIFE_FALLBACK, BossLikeEntities.is(type) || type.is(EntityTypeTags.UNDEAD)
				|| type.getCategory() != MobCategory.MISC || isCreatureClass(probe));

		Row winner = livingRow(type, probe, pendingDinosaur, matches);
		boolean living = type == EntityType.PLAYER || probe instanceof LivingEntity
				|| probe == null && DefaultAttributes.hasSupplier(type);
		Row typeRow = living ? winner : Row.NON_LIVING;
		return new Entry(new Signs(typeRow.verdict, typeRow.label, matches.stream().map(row -> row.label).toList()),
				winner.verdict, winner == Row.DECLARED ? kindRule : null);
	}

	private static Row livingRow(EntityType<?> type, @Nullable Entity probe, boolean pendingDinosaur, List<Row> matches) {
		if (type == EntityType.PLAYER) {
			return Row.PLAYER;
		}
		if (probe instanceof SummonedStand) {
			return Row.STAND;
		}
		// Guard all three types together so a partial Scary Monsters port still protects possessed dinosaurs.
		if (pendingDinosaur) {
			return Row.SCARY_PENDING;
		}
		return matches.isEmpty() ? Row.CONSTRUCT_FALLBACK : matches.getFirst();
	}

	private static boolean isCreatureClass(@Nullable Entity probe) {
		return probe instanceof Npc || probe instanceof Merchant || probe instanceof AbstractGolem;
	}

	private static void match(List<Row> matches, Row row, boolean holds) {
		if (holds) {
			matches.add(row);
		}
	}

	public static Set<EntityType<?>> biomeSpawns(ServerLevel level) {
		Set<EntityType<?>> types = new HashSet<>();
		level.registryAccess().registryOrThrow(Registries.BIOME).forEach(biome -> {
			for (MobCategory category : MobCategory.values()) {
				biome.getMobSettings().getMobs(category).unwrap().forEach(spawn -> types.add(spawn.type));
			}
		});
		return types;
	}

	public static boolean validException(Object value) {
		return value instanceof String entry && ConfigTarget.parse(entry) != null;
	}

	private static Exceptions readExceptions() {
		Set<EntityType<?>> life = new HashSet<>();
		Set<EntityType<?>> constructs = new HashSet<>();
		for (String entry : JojoModConfig.getCommonConfigInstance(false).lifeClassifierExceptions.get()) {
			ConfigTarget target = ConfigTarget.parse(entry);
			if (target == null) {
				continue;
			}
			Set<EntityType<?>> matches = target.life() ? life : constructs;
			if (target.tag()) {
				BuiltInRegistries.ENTITY_TYPE.getTag(TagKey.create(Registries.ENTITY_TYPE, target.id())).ifPresentOrElse(
						tag -> activeMembers(tag).forEach(matches::add), () -> warnUnknown("#" + target.id()));
			}
			else {
				BuiltInRegistries.ENTITY_TYPE.getOptional(target.id()).ifPresentOrElse(matches::add,
						() -> warnUnknown(target.id().toString()));
			}
		}
		return new Exceptions(life, constructs);
	}

	private static Stream<EntityType<?>> activeMembers(HolderSet.Named<EntityType<?>> tag) {
		// A tag removed by reload can keep its old named set; the holders get the new memberships.
		return tag.stream().filter(holder -> holder.is(tag.key())).map(Holder::value);
	}

	private static void warnUnknown(String id) {
		if (WARNED_UNKNOWN.add(id)) {
			JojoMod.getLogger().warn("Unresolved lifeClassifierExceptions target {}; ignoring it", id);
		}
	}

	public static String report(ServerLevel level) {
		Snapshot current = data(level);
		StringBuilder text = new StringBuilder("# C11 life classification (type level)\n");
		long stands = current.entries().values().stream().filter(entry -> entry.signs().verdict() == Verdict.STAND).count();
		text.append("# STAND bodies: ").append(stands).append('\n');
		current.summonTagSizes().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
				text.append("# SUMMONS tag ").append(entry.getKey()).append('\t').append(entry.getValue()).append('\n'));
		text.append("# type\tverdict\tdeciding_row\tmatching_rows\treview_flags\tadmission\thumanoid\tinnate_ability\tpoints\n");
		BuiltInRegistries.ENTITY_TYPE.entrySet().stream()
				.sorted(Comparator.comparing(entry -> entry.getKey().location().toString()))
				.forEach(entry -> appendReportRow(text, EntitySubtype.base(entry.getValue()), current.entries().get(entry.getValue()).signs(), level));
		GoldExperienceLifeforms.ensureExtraEntitySubtypesRegistered();
		EntitySubtype.values().filter(kind -> kind.getId().getSubtypeId() != null)
				.sorted(Comparator.comparing(kind -> kind.getId().toString()))
				.forEach(kind -> appendReportRow(text, kind, current.entries().get(kind.vanillaType).signs(), level));
		return text.toString();
	}

	private static void appendReportRow(StringBuilder text, EntitySubtype<?> kind, Signs signs, ServerLevel level) {
		if (signs.verdict() == Verdict.STAND) {
			return;
		}
		EntityType<?> type = kind.vanillaType;
		List<String> flags = new ArrayList<>();
		boolean hasEgg = signs.matchingRows().contains(Row.EGG.label);
		if (signs.decisiveRow().equals(Row.STAND_NAMESPACE.label) && type.getCategory() != MobCategory.MISC) {
			flags.add("ROW_10_NON_MISC");
		}
		if (signs.decisiveRow().equals(Row.SUMMONS.label) && (hasEgg || signs.matchingRows().contains(Row.NATURAL.label))) {
			flags.add("ROW_7B_WITH_SPAWN");
		}
		if (signs.verdict() != Verdict.NOT_LIVING && type.getCategory() == MobCategory.MISC && !hasEgg && type.canSummon()) {
			flags.add("MISC_SUMMONABLE_NO_EGG");
		}
		if (signs.verdict() == Verdict.LIFE && signs.matchingRows().stream().filter(LIFE_SIGNS::contains).count() == 1) {
			flags.add("LIFE_ONE_SIGN");
		}
		if (Humanoids.unclassifiedHostile(type, level)) flags.add("HUMANOID_CANDIDATE");
		text.append(kind.getId()).append('\t').append(signs.verdict()).append('\t').append(signs.decisiveRow())
				.append('\t').append(signs.matchingRows().isEmpty() ? "-" : String.join(",", signs.matchingRows()))
				.append('\t').append(flags.isEmpty() ? "-" : String.join(",", flags));
		if (signs.verdict() == Verdict.NOT_LIVING) {
			text.append("\t-\t-\t-\t-\n");
			return;
		}
		text.append('\t').append(GoldExperienceLifeforms.admission(kind, level)).append('\t').append(Humanoids.signal(kind, level))
				.append('\t').append(GoldExperienceLifeforms.innateAbility(kind, level)).append('\t');
		if (EntityTypeToInstance.getEntityInstance(kind, level) instanceof Mob) text.append(LifeformPoints.of(kind, level));
		else text.append('-');
		text.append('\n');
	}

	private enum Row {
		NON_LIVING("1", Verdict.NOT_LIVING),
		PLAYER("2", Verdict.PLAYER),
		STAND("3", Verdict.STAND),
		SCARY_PENDING("SCARY_PENDING", Verdict.LIFE),
		FORCE_LIFE("5", Verdict.LIFE),
		FORCE_CONSTRUCT("6", Verdict.CONSTRUCT),
		DECLARED("7", Verdict.LIFE),
		SUMMONS("7b", Verdict.CONSTRUCT),
		EGG("8", Verdict.LIFE),
		NATURAL("9", Verdict.LIFE),
		STAND_NAMESPACE("10", Verdict.CONSTRUCT),
		LIFE_FALLBACK("11", Verdict.LIFE),
		CONSTRUCT_FALLBACK("12", Verdict.CONSTRUCT);

		private final String label;
		private final Verdict verdict;

		Row(String label, Verdict verdict) {
			this.label = label;
			this.verdict = verdict;
		}
	}

	private record Entry(Signs signs, Verdict livingVerdict, @Nullable LifeformKindRule individualRule) {}
	private record Snapshot(MinecraftServer server, long revision, Map<EntityType<?>, Entry> entries,
			Map<ResourceLocation, Integer> summonTagSizes) {}
	private record Exceptions(Set<EntityType<?>> life, Set<EntityType<?>> constructs) {}

	private record ConfigTarget(boolean life, boolean tag, ResourceLocation id) {
		@Nullable
		static ConfigTarget parse(String entry) {
			if (entry.length() < 2 || (entry.charAt(0) != '+' && entry.charAt(0) != '-')) {
				return null;
			}
			boolean tag = entry.charAt(1) == '#';
			ResourceLocation id = ResourceLocation.tryParse(entry.substring(tag ? 2 : 1));
			return id != null && !id.getPath().isEmpty() ? new ConfigTarget(entry.charAt(0) == '+', tag, id) : null;
		}
	}
}
