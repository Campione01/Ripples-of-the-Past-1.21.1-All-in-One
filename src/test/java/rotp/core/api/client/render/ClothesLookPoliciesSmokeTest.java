package rotp.core.api.client.render;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import rotp.core.compat.v1_21_4.renderstate.ExtractRSExtensionManually;
import rotp.core.mechanics.clothes.client.layer.HumanoidClothesRSExtension;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

import net.minecraft.SharedConstants;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;

/**
 * A disguise says whose clothes its wearer is drawn in. Without that the clothes layer drew the wearer's own clothes over
 * the disguise, since flat clothes stand in front of any body.
 */
public final class ClothesLookPoliciesSmokeTest {
	private ClothesLookPoliciesSmokeTest() {}

	public static void main(String[] args) throws IOException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		ClothesLookPolicies.resetForTests();
		ClothesLook others = new ClothesLook(null, true);
		HumanoidClothesRSExtension clothes = HumanoidClothesRSExtension.reusedInstance;

		check(ClothesLookPolicies.resolve(null, false) == null, "a wearer nobody disguises keeps his own clothes");
		try (var failing = ClothesLookPolicies.register(id("failing"), (wearer, firstPerson) -> {
					throw new IllegalStateException("expected smoke failure");
				});
				var silent = ClothesLookPolicies.register(id("silent"), (wearer, firstPerson) -> null);
				var sleeve = ClothesLookPolicies.register(id("sleeve"), (wearer, firstPerson) -> firstPerson ? others : null)) {
			check(ClothesLookPolicies.resolve(null, false) == null, "a policy without an answer leaves the wearer as he is");
			check(ClothesLookPolicies.resolve(null, true) == others, "the first answer decides, after a failing policy too");
			clothes.hasClothesComponent = true;
			// No attachment type is registered here, so reading what this wearer has on would throw.
			ExtractRSExtensionManually.extractClothes(wearer(), true);
			check(HumanoidClothesRSExtension.getCurRenderData() == null, "a look without an owner shows no clothes, the last wearer's neither");
			try {
				ClothesLookPolicies.register(id("sleeve"), (wearer, firstPerson) -> null);
				throw new AssertionError("a second policy of one owner must be refused");
			}
			catch (IllegalStateException expected) {
				// the owner is taken
			}
			sleeve.close();
			check(ClothesLookPolicies.resolve(null, true) == null, "a closed policy no longer answers");
		}

		check(ClothesLookPolicies.covered(null, false).isEmpty(), "without a suit nothing covers the clothes");
		ClothesLookPolicies.registerCover(id("failing"), (wearer, firstPerson) -> {
			throw new IllegalStateException("expected smoke failure");
		});
		ClothesLookPolicies.registerCover(id("boots"), (wearer, firstPerson) -> firstPerson ? Set.of() : Set.of(ClothesSlotType.FEET));
		ClothesLookPolicies.registerCover(id("shirt"), (wearer, firstPerson) -> Set.of(ClothesSlotType.CHEST));
		check(ClothesLookPolicies.covered(null, false).equals(Set.of(ClothesSlotType.FEET, ClothesSlotType.CHEST))
				&& ClothesLookPolicies.covered(null, true).equals(Set.of(ClothesSlotType.CHEST)),
				"every suit covers its own slots, after a failing policy too, and the first-person arm is asked as such");
		try (var disguised = ClothesLookPolicies.register(id("disguised"), (wearer, firstPerson) -> others)) {
			check(ClothesLookPolicies.covered(null, false).isEmpty(), "a disguise keeps the clothes it wears");
		}

		clothes.items.put(ClothesSlotType.CHEST, new ItemStack(Items.STICK));
		PlayerModel<?> disguise = new PlayerModel<>(LayerDefinition.create(
				PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64).bakeRoot(), false);
		ClothesLookPolicies.hideCoveredOuterLayer(disguise);
		check(disguise.jacket.visible, "without clothes drawn a disguise keeps its outer skin layer");
		clothes.hasClothesComponent = true;
		ClothesLookPolicies.hideCoveredOuterLayer(disguise);
		check(!disguise.jacket.visible && !disguise.leftSleeve.visible && !disguise.rightSleeve.visible && disguise.hat.visible
				&& disguise.leftPants.visible && disguise.body.visible, "a shirt must hide the disguise's jacket and sleeves, nothing else");

		clothes.hasClothesComponent = false;
		disguise.setAllVisible(true);
		ScopedHumanoidArmorVisibility.hidePartsForCurrentRender(wearer(), ScopedHumanoidArmorVisibility.Part.LEFT_LEG,
				ScopedHumanoidArmorVisibility.Part.RIGHT_ARM);
		ClothesLookPolicies.hideCoveredOuterLayer(disguise);
		check(!disguise.leftLeg.visible && !disguise.leftPants.visible && !disguise.rightArm.visible && !disguise.rightSleeve.visible,
				"a part away from the wearer's body must be missing on the disguise, its outer layer too");
		check(disguise.head.visible && disguise.hat.visible && disguise.body.visible && disguise.jacket.visible
				&& disguise.leftArm.visible && disguise.leftSleeve.visible && disguise.rightLeg.visible && disguise.rightPants.visible,
				"the disguise must keep every other part");
		ScopedHumanoidArmorVisibility.clearCurrentRender();
		disguise.setAllVisible(true);
		ClothesLookPolicies.hideCoveredOuterLayer(disguise);
		check(disguise.leftLeg.visible && disguise.leftPants.visible && disguise.rightArm.visible && disguise.rightSleeve.visible,
				"a part that is back must be on the disguise again");

		Path main = Path.of(args[0]);
		check(others.player() == null && ClothesLook.NONE.player() == null, "a look without a player must name none");
		check(code(main.resolve("api/client/render/ClothesLook.java")).contains(
				"LivingEntityowner=level!=null&&player!=null?level.getPlayerByUUID(player):null;returnnewClothesLook(owner,slimArms,player);"),
				"a player this client does not see must leave the disguise without clothes, but still be named");
		check(code(main.resolve("api/client/render/ClothesLookPolicies.java")).contains(
				"returnshown!=null?shown.getSkin():wearer.getSkin();"), "without a disguise the skin shown must be the wearer's own");
		String extract = code(main.resolve("compat/v1_21_4/renderstate/ExtractRSExtensionManually.java"));
		check(extract.contains("else if(clothes.extract(look.owner())){clothes.slimModel=look.slimArms();}"),
				"another's clothes must lie on the arms they are drawn on");
		check(code(main.resolve("mechanics/clothes/client/layer/HumanoidClothesLayer.java")).contains(
				"ExtractRSExtensionManually.extractClothes(event.getEntity());"), "the body must be drawn in the clothes of its look");
		check(code(main.resolve("mechanics/clothes/client/layer/HumanoidClothesLayer.java")).contains(
				"ExtractRSExtensionManually.extractClothes(entity,true);"), "the first-person sleeve must be asked as such");
		check(code(main.resolve("mixin/client/firstperson/PlayerRendererMixin.java")).contains(
				"ExtractRSExtensionManually.extractClothes(player,true);"), "the arm's outer layer must follow the sleeve drawn on it");
		check(code(main.resolve("mixin/client/HumanoidArmorLayerMixin.java")).contains(
				"showsArmor(ClothesLookPolicies.shownOwner(entity),slot)"), "clothes that are not drawn must not hide the armor");
		System.out.println("Clothes look policies smoke test passed: a disguise decides whose clothes are drawn.");
	}

	private static LivingEntity wearer() {
		try {
			Class<?> unsafe = Class.forName("sun.misc.Unsafe");
			Field instance = unsafe.getDeclaredField("theUnsafe");
			instance.setAccessible(true);
			return (LivingEntity) unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), ArmorStand.class);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError(error);
		}
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("smoke", path);
	}

	private static String code(Path path) throws IOException {
		return Files.readString(path).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "").replaceAll("\\s+", "")
				.replace("elseif", "else if");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
