package rotp.core.client.rendertype;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rotp.core.api.client.render.SkinOverlays;

import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;

/**
 * The stone form, the zombie skin, the frost and the vampire's eyes draw on the player's own model after the clothes, and so do the
 * wind cloak and the Hamon protection on the first-person arm. Flat clothes stand two depth steps off the skin, so an
 * overlay without a bias of its own vanished behind them; a slope bias would pull it through raised clothes. The add-ons
 * draw theirs through SkinOverlays. rotp-d4c finds the overlay and the clothes type by their names for its dried textures.
 */
public final class SkinOverlayRenderTypeSmokeTest {
	private static final String[] LAYERS = {
			"impl/powers/pillarman/client/PillarmanStoneFormLayer.java", "impl/powers/zombie/client/ZombieLayer.java"};

	private SkinOverlayRenderTypeSmokeTest() {}

	public static void main(String[] args) throws IOException {
		Path main = Path.of(args[0]);
		for (String path : LAYERS) {
			String name = path.substring(path.lastIndexOf('/') + 1);
			String layer = code(main.resolve(path));
			check(layer.contains("bufferSource.getBuffer(CustomRenderType.skinOverlay(TEXTURE))"),
					name + " must cover flat clothes in third person");
			check(layer.contains("model, CustomRenderType.skinOverlay(TEXTURE), partialTick, 0xFFFFFFFF);"),
					name + " must cover flat sleeves on the first-person arm");
			check(!layer.contains("RenderType.entity"), name + " draws through a type without the depth bias");
		}
		for (String eyes : new String[] {"VampireEyesLayer", "SRSEEyesLayer"}) {
			String layer = code(main.resolve("impl/powers/vampirism/client/" + eyes + ".java"));
			check(layer.contains("bufferSource.getBuffer(CustomRenderType.skinOverlay(TEXTURE))") && !layer.contains("RenderType.entity"),
					eyes + " must cover clothes lying flat on the face");
		}
		String frost = code(main.resolve("client/layer/FrozenLayer.java"));
		check(frost.contains("buffer.getBuffer(CustomRenderType.skinOverlay(texture))")
				&& frost.contains("model, CustomRenderType.skinOverlay(texture), partialTick, 0xFFFFFFFF);")
				&& !frost.contains("RenderType.entity"),
				"the frost, drawn after the stone form and the zombie skin, must cover them and flat clothes, on the arm too");
		for (String cloak : new String[] {"hamon/client/HamonProtectionLayer", "pillarman/client/WindCloakLayer"}) {
			String layer = code(main.resolve("impl/powers/" + cloak + ".java"));
			check(layer.substring(layer.indexOf("public void renderHandFirstPerson("))
					.contains("buffer.getBuffer(CustomRenderType.skinOverlaySwirl(TEXTURE, xOffset(tick), tick * 0.01F))"),
					cloak + " must cover flat sleeves on the first-person arm, where it lies level with the skin");
		}

		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		ResourceLocation texture = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/entity/biped/sated_zombie.png");
		String overlay = CustomRenderType.skinOverlay(texture).toString();
		check(overlay.contains("jojo_skin_overlay_depth_bias"), "the skin overlay must carry its own depth bias: " + overlay);
		check(overlay.startsWith("RenderType[jojo_skin_overlay:"), "rotp-d4c knows the skin overlay by its name: " + overlay);
		check(overlay.replace("jojo_skin_overlay_depth_bias", "no_layering").replace("jojo_skin_overlay", "entity_translucent")
				.equals(RenderType.entityTranslucent(texture).toString()),
				"the skin overlay must be the vanilla translucent entity type plus the bias: " + overlay);

		biased("the glow", CustomRenderType.skinOverlayGlow(texture), RenderType.eyes(texture));
		biased("the swirl", CustomRenderType.skinOverlaySwirl(texture, 0.25F, 0.5F), RenderType.energySwirl(texture, 0.25F, 0.5F));
		check(SkinOverlays.translucent(texture) == CustomRenderType.skinOverlay(texture)
				&& SkinOverlays.glow(texture) == CustomRenderType.skinOverlayGlow(texture), "the add-ons must get the core's own types");
		stand("stand", SkinOverlays.stand(texture), ModRenderTypes.standTranslucent(texture));
		stand("stand without outline", SkinOverlays.stand(texture, false), ModRenderTypes.standTranslucent(texture, false));
		stand("standCull", SkinOverlays.standCull(texture), ModRenderTypes.standTranslucentCull(texture));
		stand("standEmissiveNoDepthWrite", SkinOverlays.standEmissiveNoDepthWrite(texture),
				ModRenderTypes.standEmissiveNoDepthWrite(texture));

		String types = code(main.resolve("client/rendertype/CustomRenderType.java"));
		check(types.contains("RenderSystem.polygonOffset(0.0F, SKIN_OVERLAY_UNITS);"), "the skin overlay's bias must have no slope factor");
		check(Pattern.compile("\\(\\) -> \\{\\s*RenderSystem\\.polygonOffset\\(0\\.0F, 0\\.0F\\);\\s*RenderSystem\\.disablePolygonOffset\\(\\);\\s*\\}")
				.matcher(types).find(), "the skin overlay's bias must be cleared after the draw");
		String clothes = code(main.resolve("mechanics/clothes/client/layer/ClothesRenderType.java"));
		check(clothes.contains("\"jojo_clothes\", DefaultVertexFormat.NEW_ENTITY"), "rotp-d4c knows the clothes by the name jojo_clothes");
		check(units(types, "SKIN_OVERLAY_UNITS") == 2 * units(clothes, "DEPTH_BIAS_UNITS"),
				"the skin overlay must stand two depth steps in front of flat clothes, like the add-ons' overlays");
		System.out.println("Skin overlay render type smoke test passed: every core overlay, both draws, the plain types' state, bias of four.");
	}

	private static void biased(String what, RenderType overlay, RenderType plain) {
		check(unbiased(overlay).equals(plain.toString()) && overlay.toString().contains("jojo_skin_overlay_depth_bias"),
				what + " must be the plain type under its own name plus the bias: " + overlay + " / " + plain);
	}

	private static void stand(String what, RenderType overlay, RenderType plain) {
		for (String material : new String[] {"surfaceMaterial", "ordinaryMaterial", "fallbackMaterial"}) {
			biased(what + "'s " + material, material(overlay, material), material(plain, material));
		}
		check(overlay.canConsolidateConsecutiveGeometry() == plain.canConsolidateConsecutiveGeometry(),
				what + " must go through the Stand queue as the plain type does");
	}

	private static RenderType material(RenderType type, String name) {
		try {
			Field field = type.getClass().getDeclaredField(name);
			field.setAccessible(true);
			return (RenderType) field.get(type);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError(error);
		}
	}

	private static String unbiased(RenderType type) {
		return type.toString().replace("jojo_skin_overlay_depth_bias", "no_layering").replaceFirst("_skin_overlay:", ":");
	}

	private static double units(String code, String constant) {
		Matcher units = Pattern.compile("static final float " + constant + " = (-?\\d+(?:\\.\\d+)?)F;").matcher(code);
		check(units.find(), "no constant " + constant);
		return Double.parseDouble(units.group(1));
	}

	private static String code(Path path) throws IOException {
		return Files.readString(path).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
