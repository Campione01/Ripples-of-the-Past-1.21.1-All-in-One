package rotp.core.client.entityrender.stand;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A Stand is drawn where it really is, the same in every view: official 1.21.1 moves or hides nothing of it for its user's
 * own camera, and neither does the core (owner, 12-20).
 */
public final class StandViewParitySmokeTest {
	private static final List<String> FAULTS = new ArrayList<>();

	private StandViewParitySmokeTest() {}

	public static void main(String[] args) {
		runChecks();
		System.out.println("Stand view parity checks passed");
	}

	public static void runChecks() {
		FAULTS.clear();
		Path stand = Path.of(System.getProperty("user.dir"), "src/main/java/rotp/core/client/entityrender/stand");
		heldItemsAtTheHand(stand);
		ownStandDrawnWhileRecalled(stand);
		oneTranslucentMaterialInEveryView(stand);
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("Stand view parity: " + String.join("; ", FAULTS));
		}
	}

	// R775 live re-check GER-HAND: a held block was pushed down its user's first-person view, at any distance, to the feet.
	private static void heldItemsAtTheHand(Path stand) {
		String layer = read(stand.resolve("StandItemInHandLayer.java"));
		if (layer == null) {
			return;
		}
		for (String moved : List.of("HeldBlockViewClearance", "keepOutOfUsersCrosshair", "getCameraType", "getMainCamera",
				"getCameraEntity", "translateLocal", "BlockItem")) {
			check(!layer.contains(moved), "StandItemInHandLayer moves a held item by the view: " + moved);
		}
		check(compact(layer).contains("poseStack.translate((leftArm?-1.0F:1.0F)/16.0F,0.125F,-0.625F);"
						+ "itemInHandRenderer.renderItem(entity,itemStack,displayContext,leftArm,poseStack,buffer,packedLight);"),
				"a held item is drawn right at its hand's anchor");
		check(!Files.exists(stand.resolve("HeldBlockViewClearance.java")), "HeldBlockViewClearance is still there");
	}

	// R775 view-tweak audit R2: the user's own Stand was left undrawn while recalled through his first-person camera.
	private static void ownStandDrawnWhileRecalled(Path stand) {
		String renderer = read(stand.resolve("StandEntityRenderer.java"));
		if (renderer == null) {
			return;
		}
		check(!renderer.contains("isOwnRecallInsideCamera") && !renderer.contains("STAND_UNSUMMON"),
				"StandEntityRenderer hides its user's own Stand while it is recalled");
		check(compact(renderer).contains("MultiBufferSourcebufferSource,intlight,booleandisplayFire){"
						+ "RenderStateCrutches.SnapshotcrutchSnapshot=preRender(renderState);"),
				"a Stand is drawn from the start of render, wherever the camera is");
	}

	// R775 view-tweak audit R3: in first person the Stand's translucent body was drawn with back faces culled.
	private static void oneTranslucentMaterialInEveryView(Path stand) {
		String renderer = read(stand.resolve("StandEntityRenderer.java"));
		if (renderer == null) {
			return;
		}
		String compact = compact(renderer);
		check(compact.contains("protectedRenderTypestandTranslucentRenderType(ResourceLocationtexture){"
						+ "returnModRenderTypes.standTranslucent(texture);}"),
				"a Stand's translucent body uses one material in every view");
		check(compact.contains("ModRenderTypes.standSurfaceDiagnostic(texture,false,viewDepth,entity.getId(),"),
				"a Stand's surface body culls no faces in any view");
		check(!renderer.contains("standTranslucentCull("), "StandEntityRenderer culls the Stand's back faces by the view");
		int readings = renderer.split("getCameraType\\(\\)", -1).length - 1;
		check(readings == 1 && compact.contains("StringcameraType=Minecraft.getInstance().options.getCameraType().name();"),
				"StandEntityRenderer reads the camera type only for its state log: " + readings + " reads");
	}

	private static String compact(String source) {
		return source.replaceAll("\\s+", "");
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			FAULTS.add("cannot read " + path + ": " + error);
			return null;
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			FAULTS.add(message);
		}
	}
}
