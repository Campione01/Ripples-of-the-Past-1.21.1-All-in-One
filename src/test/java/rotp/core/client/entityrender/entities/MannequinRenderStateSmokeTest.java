package rotp.core.client.entityrender.entities;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R775 live re-check CLOTHES-1: as official does, a mannequin draws with its own render state, filled from the
 * mannequin and pushed for the whole draw, so its model and its clothes are not posed from another entity's state.
 */
public final class MannequinRenderStateSmokeTest {
	private static final Path RENDERER = Path.of("src/main/java/rotp/core/client/entityrender/entities/MannequinRenderer.java");

	private MannequinRenderStateSmokeTest() {}

	public static void main(String[] args) throws IOException {
		String code = Files.readString(RENDERER).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
		int render = code.indexOf("public void render(MannequinEntity entity,");
		check(render >= 0, "MannequinRenderer must override render");
		String body = code.substring(render, code.indexOf("\n\t}", render));
		int fresh = body.indexOf("HumanoidRenderState reusedState = new HumanoidRenderState();");
		int living = body.indexOf("LivingEntityRenderState.extract(entity, reusedState, this, entityRenderDispatcher, partialTick);");
		int humanoid = body.indexOf("HumanoidRenderState.extractHumanoidRenderState(entity, reusedState, partialTick);");
		int ripples = body.indexOf("RipplesPlayerRenderState.extract(entity, reusedState, ");
		int push = body.indexOf("RenderStateCrutches.Snapshot previous = RenderStateCrutches.pushEntity(reusedState);");
		int draw = body.indexOf("super.render(entity, entityYaw, partialTick, matrixStack, bufferSource, light);");
		int restore = body.indexOf("RenderStateCrutches.restore(previous);");
		check(fresh >= 0 && living > fresh && humanoid > living && ripples > humanoid,
				"a mannequin must fill its own render state from the mannequin");
		check(push > ripples && draw > push, "the mannequin's render state must be pushed before the mannequin is drawn");
		check(restore > draw && body.lastIndexOf("finally", restore) > draw,
				"the previous render state must come back after the mannequin, even when its draw throws");
		System.out.println("Mannequin render state smoke test passed: own state, pushed for the draw, restored after.");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
