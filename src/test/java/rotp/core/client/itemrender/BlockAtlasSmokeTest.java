package rotp.core.client.itemrender;

import java.io.IOException;
import java.io.Reader;
import java.net.JarURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSources;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;

/**
 * Every texture that a model of the core names is in the block atlas by the core's own atlas file and the game's. Neither
 * takes in all of textures/entity: a picture from there needs a line of its own.
 */
public final class BlockAtlasSmokeTest {
	private static final ResourceLocation ATLAS_FILE = ResourceLocation.withDefaultNamespace("atlases/blocks.json");
	/** Only the game has this file, so it tells the game's resources from every other mod's. */
	private static final String FILE_OF_THE_GAME = "assets/minecraft/atlases/decorated_pot.json";

	private BlockAtlasSmokeTest() {}

	public static void main(String[] args) throws IOException {
		int models = 0;
		int textures = 0;
		try (PackResources game = new FilePackResources.FileResourcesSupplier(gameResources()).openPrimary(info("game"));
				PackResources core = new PathPackResources(info("core"), Path.of("src/main/resources"));
				MultiPackResourceManager both = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, List.of(game, core));
				MultiPackResourceManager ours = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, List.of(core))) {
			Set<ResourceLocation> atlas = spritesOf(both);
			for (Map.Entry<ResourceLocation, Resource> model : ours.listResources("models", file -> file.getPath().endsWith(".json")).entrySet()) {
				models++;
				JsonObject named = json(model.getValue()).getAsJsonObject("textures");
				if (named == null) {
					continue;
				}
				for (Map.Entry<String, JsonElement> texture : named.entrySet()) {
					String name = texture.getValue().getAsString();
					if (name.startsWith("#")) {
						continue;
					}
					textures++;
					check(atlas.contains(ResourceLocation.parse(name)),
							model.getKey() + " names " + name + " as \"" + texture.getKey() + "\", which is not in the block atlas");
				}
			}
		}
		check(models > 0 && textures > 0, "no model of the core was read");
		System.out.println("Block atlas smoke test passed (" + models + " models, " + textures + " textures)");
	}

	/** As SpriteSourceList.load and list, which add up the files of all packs, but without loading a picture. */
	private static Set<ResourceLocation> spritesOf(MultiPackResourceManager resources) throws IOException {
		Set<ResourceLocation> sprites = new HashSet<>();
		SpriteSource.Output output = new SpriteSource.Output() {
			@Override
			public void add(ResourceLocation sprite, SpriteSource.SpriteSupplier picture) {
				sprites.add(sprite);
			}

			@Override
			public void removeAll(Predicate<ResourceLocation> removed) {
				sprites.removeIf(removed);
			}
		};
		List<Resource> files = resources.getResourceStack(ATLAS_FILE);
		check(files.size() == 2, "the game and the core have an atlas file each, found " + files.size());
		for (Resource file : files) {
			for (SpriteSource source : SpriteSources.FILE_CODEC.parse(JsonOps.INSTANCE, json(file)).getOrThrow()) {
				source.run(resources, output);
			}
		}
		return sprites;
	}

	private static JsonObject json(Resource file) throws IOException {
		try (Reader reader = file.openAsReader()) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		}
	}

	private static Path gameResources() throws IOException {
		List<URL> found = Collections.list(BlockAtlasSmokeTest.class.getClassLoader().getResources(FILE_OF_THE_GAME));
		Set<URI> jars = new HashSet<>();
		for (URL url : found) {
			jars.add(URI.create(((JarURLConnection) url.openConnection()).getJarFileURL().toString()));
		}
		check(jars.size() == 1, "one jar has the game's resources, found " + jars);
		return Path.of(jars.iterator().next());
	}

	private static PackLocationInfo info(String id) {
		return new PackLocationInfo(id, Component.literal(id), PackSource.BUILT_IN, Optional.empty());
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
