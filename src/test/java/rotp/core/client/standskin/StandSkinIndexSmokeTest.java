package rotp.core.client.standskin;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import rotp.core.api.client.render.StandSkinOverrides;

import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.resources.ResourceLocation;

/**
 * StandSkinsLoader's own lookup (StandSkinIndex, as getSkin(StandEntity) and every type lookup use it, and as each
 * resource reload rebuilds it), with real StandSkin objects and a real StandSkinOverrides provider: a loaded selection
 * skipping the providers, a provider's hidden skin, a provider's own lookup getting the ordinary skin, a reload
 * replacing or removing a skin at once; and the two client crash paths of a skin shown by a foreign Stand: the model
 * cache handing one renderer's model to another (either order, inherited models too), and a hidden skin with no
 * default skin of its own (model, generic model and sound fallbacks). The entity is null here: the provider looks
 * only at the test's state.
 */
public final class StandSkinIndexSmokeTest {
	private static final ResourceLocation STAND = id("rotp_test", "form_stand");
	private static final ResourceLocation PICKED = id("rotp_test", "form_stand_gold");
	private static final ResourceLocation HIDDEN = id("rotp_test", "form_stand_act_2");
	private static final ResourceLocation ORPHAN = id("rotp_test", "form_alt");
	private static final ResourceLocation ORPHAN_STAND = id("rotp_test", "unregistered_form");
	private static final ResourceLocation PROVIDER = id("rotp_test", "index_forms");
	private static ResourceLocation wanted;
	private static StandSkinIndex nestedIndex;
	private static StandSkin nestedAnswer;

	private StandSkinIndexSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		StandSkinOverrides.register(PROVIDER, 1000, stand -> {
			if (nestedIndex != null) {
				StandSkinIndex index = nestedIndex;
				nestedIndex = null;
				nestedAnswer = index.forEntity(null, STAND, Optional.empty());
			}
			return wanted;
		});
		try {
			lookupOrder();
			reloadReplacesTheIndex();
			eachRendererGetsItsOwnModel();
			aHiddenSkinWithoutADefaultFallsBackSafely();
		}
		finally {
			wanted = null;
			nestedIndex = null;
		}
		System.out.println("Stand skin index smoke test passed: lookup order, reload, per-renderer models, "
				+ "hidden skins without a default");
	}

	private static void lookupOrder() {
		StandSkin base = skin(STAND, STAND);
		StandSkin picked = skin(PICKED, STAND);
		StandSkin hidden = skin(HIDDEN, HIDDEN);
		StandSkinIndex index = new StandSkinIndex();
		index.rebuild(List.of(base, picked, hidden));

		wanted = null;
		check(index.forEntity(null, STAND, Optional.empty()) == base,
				"with no selection and no provider skin the default skin was not chosen");
		check(index.fromId(STAND, Optional.of(PICKED)) == picked, "the type lookup lost the selected skin");
		check(index.byId(HIDDEN) == hidden, "the id index lost a skin of another Stand id");
		check(index.skinsOf(STAND).equals(List.of(base, picked)), "the type's skin list changed: " + index.skinsOf(STAND));
		check(picked.defaultSkin == base && hidden.defaultSkin == hidden, "the rebuild did not link the default skins");

		wanted = HIDDEN;
		check(index.forEntity(null, STAND, Optional.empty()) == hidden,
				"the provider's hidden skin did not replace the default skin");
		check(index.forEntity(null, STAND, Optional.of(PICKED)) == picked,
				"the user's own loaded skin did not win over the provider's");
		check(index.forEntity(null, STAND, Optional.of(id("rotp_test", "absent"))) == hidden,
				"a selected skin this client lacks did not leave the choice to the provider");
		check(index.fromId(STAND, Optional.empty()) == base, "the type lookup asked the providers");
		check(index.forEntity(null, null, Optional.empty()) == null, "an entity with no Stand type got a skin");

		nestedIndex = index;
		check(index.forEntity(null, STAND, Optional.empty()) == hidden, "the nesting lookup lost the provider's skin");
		check(nestedAnswer == base, "a provider's own lookup did not get the ordinary default skin: " + nestedAnswer);

		wanted = id("rotp_test", "never_loaded");
		check(index.forEntity(null, STAND, Optional.empty()) == base,
				"a provider naming an unloaded skin did not fall through to the default skin");
		wanted = null;
	}

	private static void reloadReplacesTheIndex() {
		StandSkinIndex index = new StandSkinIndex();
		StandSkin base = skin(STAND, STAND);
		StandSkin hidden = skin(HIDDEN, HIDDEN);
		index.rebuild(List.of(base, hidden));
		wanted = HIDDEN;
		check(index.forEntity(null, STAND, Optional.empty()) == hidden, "the first load did not resolve the hidden skin");

		StandSkin reloadedBase = skin(STAND, STAND);
		StandSkin reloadedHidden = skin(HIDDEN, HIDDEN);
		index.rebuild(List.of(reloadedBase, reloadedHidden));
		check(index.forEntity(null, STAND, Optional.empty()) == reloadedHidden,
				"a reload kept the old hidden skin object instead of its replacement");
		check(index.byId(HIDDEN) == reloadedHidden && index.defaultSkin(STAND) == reloadedBase,
				"a reload kept old objects in the id or default index");

		index.rebuild(List.of(reloadedBase));
		check(index.byId(HIDDEN) == null, "a removed pack's skin stayed in the id index");
		check(index.forEntity(null, STAND, Optional.empty()) == reloadedBase,
				"a removed pack's skin did not fall through to the default skin at once");

		index.rebuild(List.of());
		check(index.forEntity(null, STAND, Optional.empty()) == null && index.standCount() == 0,
				"an empty reload left skins behind");
		wanted = null;
	}

	private static void eachRendererGetsItsOwnModel() {
		LayerDefinition geometry = LayerDefinition.create(new MeshDefinition(), 16, 16);
		Object first = new Object();
		Object second = new Object();

		StandSkin base = skin(STAND, STAND);
		base.withModels(Map.of(STAND, geometry));
		StandSkin inheriting = skin(PICKED, STAND);
		StandSkinIndex index = new StandSkinIndex();
		index.rebuild(List.of(base, inheriting));

		String firstModel = base.standModelFor(first, def -> "first");
		String secondModel = base.standModelFor(second, def -> "second");
		check("first".equals(firstModel) && "second".equals(secondModel),
				"a second renderer got the first renderer's model: " + secondModel);
		check("first".equals(base.standModelFor(first, def -> "first again")),
				"a renderer's own model was not cached for it");

		String inheritedSecond = inheriting.standModelFor(second, def -> "second inherited");
		String inheritedFirst = inheriting.standModelFor(first, def -> "first inherited");
		check("second".equals(inheritedSecond) && "first".equals(inheritedFirst),
				"an inherited model was not the consuming renderer's own: " + inheritedSecond + ", " + inheritedFirst);

		StandSkin reversed = skin(STAND, STAND);
		reversed.withModels(Map.of(STAND, geometry));
		check("second".equals(reversed.standModelFor(second, def -> "second"))
				&& "first".equals(reversed.standModelFor(first, def -> "first")),
				"the renderers' order changed which model each got");

		ResourceLocation part = id("rotp_test", "form_part");
		StandSkin withPart = skin(STAND, STAND);
		withPart.withModels(Map.of(part, geometry));
		java.util.function.Function<LayerDefinition, net.minecraft.client.model.Model> noModel = def -> null;
		java.util.function.Function<LayerDefinition, net.minecraft.client.model.Model> alsoNoModel = def -> null;
		withPart.getModel(part, noModel);
		check(withPart.createdModelsCache.get(part).size() == 1 && withPart.getModel(part, alsoNoModel) == null
				&& withPart.createdModelsCache.get(part).size() == 2,
				"a generic model was not cached per model factory");
	}

	private static void aHiddenSkinWithoutADefaultFallsBackSafely() {
		StandSkin orphan = skin(ORPHAN, ORPHAN_STAND);
		StandSkinIndex index = new StandSkinIndex();
		index.rebuild(List.of(orphan));
		check(orphan.defaultSkin == null && index.byId(ORPHAN) == orphan,
				"the hidden skin is not loaded without a default of its own");

		wanted = ORPHAN;
		check(index.forEntity(null, STAND, Optional.empty()) == orphan, "the provider could not pick the hidden skin");
		wanted = null;

		check(orphan.standModelFor(new Object(), def -> "unexpected") == null,
				"a hidden skin with no geometry and no default did not leave the missing-skin model to the renderer");
		check(orphan.getModel(id("rotp_test", "form_part"), def -> null) == null,
				"a hidden skin with no default failed its generic model fallback");
		Sound cry = new Sound(id("rotp_test", "cry"), random -> 1.0F, random -> 1.0F, 1,
				Sound.Type.FILE, false, false, 16);
		check(orphan.overrideSound(cry) == null, "a hidden skin with no default failed its sound fallback");
		check(orphan.getSoundEvent(id("rotp_test", "cry")) == null, "a hidden skin with no default found a sound event");
	}

	private static StandSkin skin(ResourceLocation skinId, ResourceLocation standId) {
		return new StandSkin(skinId, standId, OptionalInt.empty(), Optional.empty());
	}

	private static ResourceLocation id(String namespace, String path) {
		return ResourceLocation.fromNamespaceAndPath(namespace, path);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
