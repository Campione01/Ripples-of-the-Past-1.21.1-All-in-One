package rotp.core.powersystem.standpower.datapack;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.network.s2c.DatapackStandsPacket;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.functions.JSONUtil;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

public class DataDrivenStandsLoader {
	private static DatapackStandsMap clientReceivedStands;
	private static DataPackStandsServerManager serverLoadedStands;
	
	public static PreparableReloadListener getDatapackStandsLoader() {
		if (serverLoadedStands == null) {
			serverLoadedStands = new DataPackStandsServerManager();
		}
		return (PreparableReloadListener) serverLoadedStands;
	}
	
	
	@Nullable
	public static StandType getDatapackStand(ResourceLocation standId) {
		DatapackStandsMap map = standsMap();
		StandType stand = map != null ? map.datapackStands().get(standId) : null;
		if (stand != null && !stand.isEnabled()) {
			stand = null;
		}
		return stand;
	}
	
	/** A Stand the server knows by this id: a registered one, or one its data packs created at their last load. */
	public static boolean isKnownStandId(ResourceLocation standId) {
		if (JojoRegistries.DEFAULT_STANDS_REG.containsKey(standId)) {
			return true;
		}
		StandType stand = serverLoadedStands != null ? serverLoadedStands.datapackStands().get(standId) : null;
		return stand != null && stand.isEnabled();
	}
	
	@Nullable
	public static Stream<StandType> getAllDatapackStands() {
		DatapackStandsMap map = standsMap();
		if (map == null) {
			// the title screen: no world has been joined, so no Stand list has come from a server yet
			return Stream.empty();
		}
		return map.datapackStands().entrySet().stream()
				.filter(entry -> entry.getValue().isEnabled()).map(entry -> entry.getValue());
	}

	public static Stream<ResourceLocation> serverDatapackStandIds() {
		return serverLoadedStands == null ? Stream.empty() : serverLoadedStands.datapackStands().entrySet().stream()
				.filter(entry -> entry.getValue().isEnabled()).map(Map.Entry::getKey);
	}
	
	/** Null before any world is joined: a client has received no map yet and has no server of its own running. */
	@Nullable
	private static DatapackStandsMap standsMap() {
		if (clientReceivedStands != null) return clientReceivedStands;
		// if we haven't received a clientbound packet with a map, we're a dedicated server
		return serverLoadedStands;
	}
	
	protected static interface DatapackStandsMap {
		Map<ResourceLocation, StandType> datapackStands();
	}
	
	// Data resource loading
	
	public static final String DIRECTORY = "jojostandpowers";
	public static final String FILE_EXT = ".json";
	public static class DataPackStandsServerManager extends SimplePreparableReloadListener<Map<ResourceLocation, JsonObject>> implements DatapackStandsMap {
		private final Map<ResourceLocation, StandType> datapackStands = new HashMap<>();
		private Map<ResourceLocation, JsonObject> loadedConfigsData = new HashMap<>();

		@Override
		protected Map<ResourceLocation, JsonObject> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
			Map<ResourceLocation, JsonObject> map = new TreeMap<>();
			
			Map<ResourceLocation, Resource> resources = resourceManager.listResources(DIRECTORY, rl -> rl.getPath().endsWith(FILE_EXT));
			Map<ResourceLocation, StitchedStandDataFiles> grouped = StitchedStandDataFiles.groupResources(resources);
			
			for (var entry : grouped.entrySet()) {
				ResourceLocation standId = entry.getKey();
				StitchedStandDataFiles resource = entry.getValue();
				try {
					JsonObject fullJson = resource.stitchJson(standId);
					if (fullJson != null) {
						map.put(standId, fullJson);
					}
				} catch (Exception e) {
					JojoMod.getLogger().error("Failed to parse JSON data for Stand {}", standId, e);
				}
			}
			
			return map;
		}

		@Override
		protected void apply(Map<ResourceLocation, JsonObject> object, ResourceManager resourceManager, ProfilerFiller profiler) {
			this.loadedConfigsData = object;
			applyData(this.datapackStands, this.loadedConfigsData.entrySet());
			
			JojoMod.getLogger().info("Loaded {} Stand data pack entries (created {} new Stands)", 
					object.size(), datapackStands.values().stream().filter(StandType::isEnabled).count());
		}
		
		
		@Override
		public Map<ResourceLocation, StandType> datapackStands() {
			return datapackStands;
		}

	}
	
	// Apply the datapack (configure existing Stands, create new ones)
	
	private static void applyData(Map<ResourceLocation, StandType> datapackStands, Collection<Map.Entry<ResourceLocation, JsonObject>> loadedConfigsData) {
		// If the stand still exists in the datapack, it will be re-enabled.
		// It's made so that, if a player has a Stand of that type already, the reference points to the same object after datapack reload.
		datapackStands.values().forEach(stand -> stand.setEnabled(false));
		
		Registry<StandType> hardcodedStands = JojoRegistries.DEFAULT_STANDS_REG;
		hardcodedStands.entrySet().forEach(entry -> entry.getValue().restoreDefaults());
		
		for (var dataEntry : loadedConfigsData) {
			ResourceLocation standId = dataEntry.getKey();
			JsonObject json = dataEntry.getValue();
			if (hardcodedStands.containsKey(standId)) {
				// Configure one of the registered Stands.
				configureOrDefaults(hardcodedStands.get(standId), standId, json);
			}
			else {
				// Create a data-driven Stand.
				try {
					createDatapackStand(datapackStands, hardcodedStands, standId, json);
				}
				catch (RuntimeException | LinkageError e) {
					JojoMod.getLogger().error("Failed to create Stand {} from data pack", standId, e);
				}
			}
		}
	}

	/** Whether the Stand took the settings. If one of them cannot be read it takes none, and the log names the Stand. */
	private static boolean configureOrDefaults(StandType stand, ResourceLocation standId, JsonObject json) {
		try {
			stand.applyConfig(json);
			return true;
		}
		catch (RuntimeException e) {
			stand.restoreDefaults();
			JojoMod.getLogger().error("Failed to configure Stand {} from data pack; it keeps its built-in settings", standId, e);
			return false;
		}
	}

	private static void createDatapackStand(Map<ResourceLocation, StandType> datapackStands, Registry<StandType> hardcodedStands,
			ResourceLocation standId, JsonObject json) {
		StandTypeClass<?> standTypeClass = null;
		StandType baseStand = null;
		ResourceLocation baseStandId = Optional.ofNullable(json.get("baseStand")).map(JsonElement::getAsString).map(ResourceLocation::parse).orElse(null);
		if (baseStandId != null) {
			// Use one of the existing Stands as a base.
			// Another json to configure the new Stand is created based on the baseStand's values.
			baseStand = hardcodedStands.get(baseStandId);
			if (baseStand != null) {
				try {
					standTypeClass = StandTypeClass.byClass(baseStand.getClass());
				} catch (ReflectiveOperationException e) {
					JojoMod.getLogger().error("Failed to create Stand {} from data pack (Stand {} can't be used as a base)", standId, baseStandId, e);
					return;
				}
				JsonObject baseStandConfig = baseStand.makeConfigTemplate();
				// The new Stand begins with a copy of the base's moves: named here, those its file disables would come back.
				baseStandConfig.remove("moveset");
				JSONUtil.merge(baseStandConfig, json);
				json = baseStandConfig;
			}
			else {
				JojoMod.getLogger().error("Failed to create Stand {} from data pack (base Stand {} is not present)", standId, baseStandId);
				return;
			}
		}

		if (standTypeClass == null) {
			String standClassAlias = StandTypeClass.getStandClassAlias(json);
			try {
				standTypeClass = StandTypeClass.byName(standClassAlias);
			} catch (ReflectiveOperationException | ClassCastException | LinkageError e) {
				JojoMod.getLogger().error("Failed to create Stand {} from data pack (Stand class {} does not exist or can't be instantiated)", standId, standClassAlias, e);
				return;
			}
		}

		// Create the new Stand using all the JSON data.
		StandType oldDatapackStand = datapackStands.get(standId);
		if (oldDatapackStand != null && oldDatapackStand.getClass() == standTypeClass.standTypeJavaClass
				&& oldDatapackStand.datapackBase == baseStand) {
			oldDatapackStand.restoreDefaults();
			oldDatapackStand.applyConfig(json);
			oldDatapackStand.setEnabled(true);
		}
		else {
			StandStats stats = Optional.ofNullable(json.getAsJsonObject("stats"))
					.map(StandStats::fromJson)
					.orElseGet(() -> new StandStats(0, 0, 0, 0, 0, 0));

			StandType newDatapackStand = standTypeClass.createStand(stats,
					baseStand != null ? baseStand.copyDefaultMoveset() : new MovesetBuilder(), standId);
			newDatapackStand.datapackBase = baseStand;
			if (baseStand != null && !(baseStand instanceof EntityStandType)) {
				newDatapackStand.nonEntityStandControlPolicy(baseStand.getStandControlType(), false, false);
			}
			newDatapackStand.applyConfig(json);
			newDatapackStand.discTooltipDatapack();
			datapackStands.put(standId, newDatapackStand);
		}
	}

	/**
	 * A registered Stand's files in the world's jojoconfig pack changed (the settings screen's Stands page): its config takes
	 * the edit as the next /reload reads the files, the Stand is configured again from it, and every player gets the packet
	 * and the re-application a reload sends. False when the server has no Stand data loaded or knows no such Stand, or when
	 * something in its files cannot be read, so that the Stand has its built-in settings.
	 */
	public static boolean applyEditedStand(MinecraftServer server, ResourceLocation standId, Consumer<JsonObject> edit) {
		StandType stand = JojoRegistries.DEFAULT_STANDS_REG.get(standId);
		if (serverLoadedStands == null || stand == null) {
			return false;
		}
		Map<ResourceLocation, JsonObject> loaded = serverLoadedStands.loadedConfigsData;
		JsonObject config = loaded.containsKey(standId) ? loaded.get(standId).deepCopy() : new JsonObject();
		edit.accept(config);
		if (config.isEmpty()) {
			loaded.remove(standId);
		}
		else {
			loaded.put(standId, config);
		}
		stand.restoreDefaults();
		boolean configured = configureOrDefaults(stand, standId, config);
		syncDatapackTo(server.getPlayerList().getPlayers().stream(), server);
		return configured;
	}

	private static void afterConfigApply(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			for (Entity entity : level.getAllEntities()) {
				if (entity instanceof LivingEntity living) {
					StandPower standPower = StandPower.get(living);
					if (standPower != null) {
						standPower.afterConfigApply();
					}
				}
			}
		}
	}
	
	// Sync to clients
	
	public static void syncDatapackTo(Stream<ServerPlayer> players, MinecraftServer server) {
		Collection<Map.Entry<ResourceLocation, JsonObject>> standEntries = null;
		if (serverLoadedStands != null) {
			var standsMap = serverLoadedStands.loadedConfigsData;
			if (standsMap != null) {
				standEntries = standsMap.entrySet();
			}
		}
		var packet = new DatapackStandsPacket(standEntries != null ? standEntries : Collections.emptySet());
		players.forEach(player -> PacketDistributor.sendToPlayer(player, packet));
		
		afterConfigApply(server);
	}
	
	public static void receivePacket(DatapackStandsPacket packet) {
		if (clientReceivedStands == null) {
			clientReceivedStands = new ClientsideWrapper();
		}
		applyData(clientReceivedStands.datapackStands(), packet.standData());
	}

	@ApiStatus.Internal
	public static class ClientsideWrapper implements DatapackStandsMap {
		private final Map<ResourceLocation, StandType> stands = new HashMap<>();

		@Override
		public Map<ResourceLocation, StandType> datapackStands() {
			return stands;
		}
		
	}
	
	// Generate the Stand config template
	
	// XXX (data-driven stands) a way generate the stand jsons (or only a part of them) on demand of the server admin (/jojoconfig)
	public static Map<String, JsonElement> standTypeToJsons(StandType standType) {
		JsonObject fullJson = standType.makeConfigTemplate();
		Map<String, JsonElement> separateFiles = new HashMap<>();
		separateFiles.put("stand", fullJson);
		return separateFiles;
	}
	
}
