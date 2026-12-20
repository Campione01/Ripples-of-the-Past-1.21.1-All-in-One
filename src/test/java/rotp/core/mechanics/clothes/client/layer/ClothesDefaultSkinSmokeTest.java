package rotp.core.mechanics.clothes.client.layer;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.neoforged.fml.loading.LoadingModList;
import rotp.core.compat.v1_21_4.missingmethods.EquipmentAssets;
import rotp.core.mechanics.clothes.itemdata.ClothesPiece;

/**
 * R775 live re-check CLOTHES-1: as in official, a clothes piece may leave out asset_id and then wears the core's
 * skin-shaped model jojo_ripples:default_skin, which ships in our model path.
 */
public final class ClothesDefaultSkinSmokeTest {
	private static final ResourceLocation DEFAULT_SKIN = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "default_skin");
	private static final String[][] PARTS_AND_SLOTS = {
			{ "head", "slot0" }, { "body", "slot1_body" },
			{ "right_arm", "slot1_rArm" }, { "right_arm_slim", "slot1_rArm2" },
			{ "left_arm", "slot1_lArm" }, { "left_arm_slim", "slot1_lArm2" },
			{ "right_leg", "slot2_rLeg" }, { "right_leg", "slot3_rLeg" },
			{ "left_leg", "slot2_lLeg" }, { "left_leg", "slot3_lLeg" } };

	private ClothesDefaultSkinSmokeTest() {}

	public static void main(String[] args) throws Exception {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		ResourceKey<?> defaultKey = ResourceKey.create(EquipmentAssets.ROOT_ID, DEFAULT_SKIN);

		ClothesPiece shirt = decode(ClothesPiece.CODEC, """
				{"texture_id": "my_pack:shirt", "item_model": "my_pack:shirt", "item_name": {"translate": "item.my_pack.shirt"}}
				""", "a piece without asset_id must decode to the default skin model");
		check(shirt.modelId.equals(defaultKey), "a piece without asset_id must wear jojo_ripples:default_skin, got " + shirt.modelId);
		check(shirt.textureActualPath.equals(ResourceLocation.fromNamespaceAndPath("my_pack", "textures/clothes/shirt.png")),
				"a piece without asset_id must still take its texture_id, got " + shirt.textureActualPath);
		check(ClothesPiece.class.getField("DEFAULT_SKIN_MODEL").get(null).equals(defaultKey),
				"ClothesPiece.DEFAULT_SKIN_MODEL must name jojo_ripples:default_skin");

		ClothesPiece coat = decode(ClothesPiece.CODEC, """
				{"asset_id": "my_pack:coat", "item_model": "my_pack:coat", "item_name": {"translate": "item.my_pack.coat"},
				 "split_into": {
				   "top": {"texture_id": "my_pack:coat_top", "item_model": "my_pack:coat_top", "item_name": "top"},
				   "bottom": {"asset_id": "my_pack:coat_bottom", "item_model": "my_pack:coat_bottom", "item_name": "bottom"}}}
				""", "a split piece whose part leaves out asset_id must decode");
		check(coat.modelId.location().equals(ResourceLocation.fromNamespaceAndPath("my_pack", "coat")),
				"a given asset_id must still name the model");
		check(coat.getSubPiece(ClothesPiece.SubClothingPiece.TOP).modelId.equals(defaultKey),
				"a split part without asset_id must wear the default skin model");
		check(coat.getSubPiece(ClothesPiece.SubClothingPiece.BOTTOM).modelId.location()
				.equals(ResourceLocation.fromNamespaceAndPath("my_pack", "coat_bottom")),
				"a split part with asset_id must keep its own model");

		JsonElement encoded = ClothesPiece.CODEC.encodeStart(JsonOps.INSTANCE, shirt).getOrThrow(AssertionError::new);
		check(decode(ClothesPiece.CODEC, encoded.toString(), "an encoded default-model piece must decode again")
				.modelId.equals(defaultKey), "a default-model piece must keep its model through encode and decode");

		LayerDefinition model = loadBundledDefaultSkin().get(DEFAULT_SKIN);
		check(model != null, "the clothes loader must find jojo_ripples:default_skin in geo/clothes");
		ModelPart root = model.bakeRoot();
		for (String[] partAndSlot : PARTS_AND_SLOTS) {
			check(root.hasChild(partAndSlot[0]) && root.getChild(partAndSlot[0]).hasChild(partAndSlot[1])
					&& root.getChild(partAndSlot[0]).getChild(partAndSlot[1]).cubes.size() == 2,
					"the default skin model must carry " + partAndSlot[1] + " under " + partAndSlot[0]
					+ " with a skin cube and an outer layer cube");
		}

		String guide = Files.readString(Path.of(args[0]));
		check(guide.contains("it is optional: without it the piece uses the core's skin-shaped model `jojo_ripples:default_skin`"),
				"CLOTHES_PACKS.md must say that asset_id is optional and names the default model");
		System.out.println("Clothes default skin smoke test passed: optional asset_id, split parts, round trip, bundled model, guide.");
	}

	private static ClothesPiece decode(com.mojang.serialization.Codec<ClothesPiece> codec, String json, String message) {
		return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).result()
				.orElseThrow(() -> new AssertionError(message + ": " + codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json))));
	}

	@SuppressWarnings("unchecked")
	private static Map<ResourceLocation, LayerDefinition> loadBundledDefaultSkin() {
		PackResources pack = (PackResources) Proxy.newProxyInstance(
				PackResources.class.getClassLoader(), new Class<?>[] { PackResources.class },
				(proxy, method, arguments) -> {
					if (method.getName().equals("packId")) return "bundled-default-skin-test";
					throw new UnsupportedOperationException(method.getName());
				});
		Resource resource = new Resource(pack, () -> {
			var stream = ClothesDefaultSkinSmokeTest.class.getResourceAsStream("/assets/jojo_ripples/geo/clothes/default_skin.geo.json");
			if (stream == null) throw new IOException("the default skin clothes model is not bundled in geo/clothes");
			return stream;
		});
		Map<ResourceLocation, Resource> resources = Map.of(
				ResourceLocation.fromNamespaceAndPath("jojo_ripples", "geo/clothes/default_skin.geo.json"), resource);
		ResourceManager manager = (ResourceManager) Proxy.newProxyInstance(
				ResourceManager.class.getClassLoader(), new Class<?>[] { ResourceManager.class },
				(proxy, method, arguments) -> {
					if (!method.getName().equals("listResources")) throw new UnsupportedOperationException(method.getName());
					String prefix = arguments[0] + "/";
					Predicate<ResourceLocation> filter = (Predicate<ResourceLocation>) arguments[1];
					Map<ResourceLocation, Resource> found = new LinkedHashMap<>();
					resources.forEach((path, entry) -> {
						if (path.getPath().startsWith(prefix) && filter.test(path)) found.put(path, entry);
					});
					return found;
				});
		return new ClothesModelLoader().prepare(manager, InactiveProfiler.INSTANCE);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
