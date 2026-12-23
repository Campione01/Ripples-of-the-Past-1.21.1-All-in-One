package rotp.core.client.standskin;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

import rotp.core.api.client.render.StandSkinOverrides;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;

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
	private static int providerCalls;

	private StandSkinIndexSmokeTest() {}

	/** With "borrowed" only the check that needs the game's registries, in a JVM of its own. */
	public static void main(String[] args) {
		if (args.length > 0 && args[0].equals("borrowed")) {
			LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
			SharedConstants.tryDetectVersion();
			Bootstrap.bootStrap();
			aBorrowedAbilityIsNamedByItsOwnStandsSkin();
			System.out.println("Borrowed ability name smoke test passed");
			return;
		}
		run();
	}

	public static void run() {
		StandSkinOverrides.register(PROVIDER, 1000, stand -> {
			providerCalls++;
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
		int callsBefore = providerCalls;
		check(index.forEntity(null, STAND, Optional.of(PICKED)) == picked,
				"the user's own loaded skin did not win over the provider's");
		check(providerCalls == callsBefore, "the providers were asked although the user's own skin is loaded");
		check(index.forEntity(null, STAND, Optional.of(id("rotp_test", "absent"))) == hidden
				&& providerCalls == callsBefore + 1, "a selected skin this client lacks did not ask the providers once");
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

		// D4C's damage layer writes its renderer's bound factory anew on every draw: the model is baked once all the same
		LayerConsumer harmLayer = new LayerConsumer();
		for (int draw = 0; draw < 5; draw++) {
			harmLayer.draw(withPart, part);
		}
		check(harmLayer.bakes == 1, "a factory written anew for every draw baked the model " + harmLayer.bakes + " times");
		LayerConsumer otherLayer = new LayerConsumer();
		otherLayer.draw(withPart, part);
		check(otherLayer.bakes == 0, "a second consumer of the same call site baked its own model again");
		check(withPart.createdModelsCache.get(part).size() == 3, "the per-draw factory filled the cache with "
				+ withPart.createdModelsCache.get(part).size() + " entries, not one more");
	}

	private static final class LayerConsumer {
		int bakes;

		void draw(StandSkin skin, ResourceLocation part) {
			skin.getModel(part, this::bake);
		}

		private net.minecraft.client.model.Model bake(LayerDefinition definition) {
			bakes++;
			return null;
		}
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

	/** Ability.getName: Boy II Man's stolen ability, whose name its own Stand has only in its skin. */
	private static void aBorrowedAbilityIsNamedByItsOwnStandsSkin() {
		StandSkin own = new StandSkin(STAND, STAND, OptionalInt.empty(), Optional.empty()) {
			@Override
			protected String getTranslation(String key) {
				return "rotp_test.ability.only_in_skin".equals(key) ? "Only in the skin" : null;
			}
		};
		Ability borrowed = new AbilityType<>(id("rotp_test", "only_in_skin"), Ability::new)
				.createInstance(new AbilityId(null, id("jojo_ripples", "holder_stand"), "only_in_skin")).borrowFrom(STAND);
		StandPower holder = allocate(StandPower.class);
		StandSkinsLoader loader = allocate(StandSkinsLoader.class);
		StandSkinIndex index = new StandSkinIndex();
		index.rebuild(List.of(own));
		Object loaderBefore = StandSkinsLoader.getInstance();
		setField(loader, "index", index);
		setField(null, "instance", loader);
		try {
			String name = borrowed.getName(holder).getString();
			check("Only in the skin".equals(name), "a borrowed ability was named " + name);
		}
		finally {
			setField(null, "instance", loaderBefore);
		}
	}

	private static void setField(StandSkinsLoader loader, String name, Object value) {
		try {
			Field field = StandSkinsLoader.class.getDeclaredField(name);
			field.setAccessible(true);
			field.set(loader, value);
		}
		catch (ReflectiveOperationException e) {
			throw new AssertionError("could not set StandSkinsLoader." + name, e);
		}
	}

	private static <T> T allocate(Class<T> type) {
		try {
			Class<?> unsafe = Class.forName("sun.misc.Unsafe");
			Field instance = unsafe.getDeclaredField("theUnsafe");
			instance.setAccessible(true);
			return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
		}
		catch (ReflectiveOperationException e) {
			throw new AssertionError("could not allocate " + type.getSimpleName(), e);
		}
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
