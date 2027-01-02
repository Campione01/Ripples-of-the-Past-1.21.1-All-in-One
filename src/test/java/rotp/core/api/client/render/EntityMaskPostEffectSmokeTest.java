package rotp.core.api.client.render;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.joml.Matrix4f;
import org.joml.Vector4f;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;

import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;

import rotp.core.client.rendertype.ModRenderTypes;

public final class EntityMaskPostEffectSmokeTest {
	private EntityMaskPostEffectSmokeTest() {}

	public static void run() {
		verifyOwnerLifecycle();
		verifyCaptureGuard();
		verifyCaptureRenderTypes();
		verifyMaskShader();
		verifyFailureEpisodeLatch();
		verifyUvMapping();
		verifyCaptureProjectionParity();
		verifyEntityInterpolation();
		verifyDepthWriteResetBetweenGroups();
		verifyAuraJoinsTheWorldBeforeTranslucentTerrain();
		verifyPremultipliedAuraTarget();
		verifyAuraOverAnIrisPack();
		verifyBlockScale();
		verifyMaskExtent();
		verifyDepthRange();
		verifyOutlineField();
		verifySourceBoundary();
		verifyStateNeutralPrivateCaptureBoundary();
	}

	public static void main(String[] args) {
		run();
		// the game's render types ask for its registries, which the add-on API's test, where run() stands too, goes without
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		verifyMaskFollowsThePicture();
	}

	private static void verifyOwnerLifecycle() {
		ResourceLocation first = id("first");
		ResourceLocation tied = id("tied");
		ResourceLocation last = id("last");
		try (EntityMaskPostEffect ignoredLast =
						EntityMaskPostEffect.register(
								last, 20, context -> {});
				EntityMaskPostEffect ignoredTied =
						EntityMaskPostEffect.register(
								tied, 0, context -> {});
				EntityMaskPostEffect ignoredFirst =
						EntityMaskPostEffect.register(
								first, 0, context -> {})) {
			check(EntityMaskPostEffect.registeredOwnersForTest()
							.equals(List.of(first, tied, last)),
					"entity mask owner order drifted");
			boolean duplicateRejected = false;
			try {
				EntityMaskPostEffect.register(
						first, 99, context -> {});
			}
			catch (IllegalStateException expected) {
				duplicateRejected = true;
			}
			check(duplicateRejected, "duplicate mask owner was accepted");
		}
		check(EntityMaskPostEffect.registeredOwnersForTest().isEmpty(),
				"closed entity mask effects remained registered");
	}

	private static void verifyCaptureGuard() {
		check(!EntityMaskPostEffect.isCapturePass(),
				"capture guard leaked before a capture");
		boolean failed = false;
		try {
			EntityMaskPostEffect.runCapturePassForTest(() -> {
				check(EntityMaskPostEffect.isCapturePass(),
						"capture guard was not visible");
				EntityMaskPostEffect.runCapturePassForTest(() ->
						check(EntityMaskPostEffect.isCapturePass(),
								"nested capture lost its guard"));
				throw new IllegalStateException("expected");
			});
		}
		catch (IllegalStateException expected) {
			failed = true;
		}
		check(failed, "capture exception did not propagate");
		check(!EntityMaskPostEffect.isCapturePass(),
				"capture guard leaked after an exception");

		AtomicBoolean visibleOnOtherThread =
				new AtomicBoolean(true);
		EntityMaskPostEffect.runCapturePassForTest(() -> {
			Thread otherThread = new Thread(
					() -> visibleOnOtherThread.set(
							EntityMaskPostEffect.isCapturePass()));
			otherThread.start();
			try {
				otherThread.join();
			}
			catch (InterruptedException error) {
				Thread.currentThread().interrupt();
				throw new AssertionError(
						"capture thread check was interrupted",
						error);
			}
		});
		check(!visibleOnOtherThread.get(),
				"capture guard escaped its render thread");
	}

	private static void verifyUvMapping() {
		check(EntityMaskPostEffect.clipCoordinate(0.0F) == -1.0F,
				"framebuffer U/V zero no longer maps to clip minus one");
		check(EntityMaskPostEffect.clipCoordinate(0.5F) == 0.0F,
				"framebuffer U/V midpoint no longer maps to clip zero");
		check(EntityMaskPostEffect.clipCoordinate(1.0F) == 1.0F,
				"framebuffer U/V one no longer maps to clip one");
	}

	private static void verifyCaptureRenderTypes() {
		check(EntityMaskPostEffect.supportsCaptureFormatForTest(
						DefaultVertexFormat.NEW_ENTITY),
				"NEW_ENTITY geometry is not captured");
		check(EntityMaskPostEffect.supportsCaptureFormatForTest(
						DefaultVertexFormat.BLOCK),
				"solid/translucent-moving BLOCK geometry is not captured");
		check(!EntityMaskPostEffect.supportsCaptureFormatForTest(
						DefaultVertexFormat.POSITION_COLOR_NORMAL),
				"unrelated line geometry entered the entity mask");
	}

	// Whoever held a flat item within an aura had a square of light round it: one white picture stood for every material's own,
	// so the see-through pixels of a face counted as body.
	private static void verifyMaskFollowsThePicture() {
		ResourceLocation skin = id("skin.png");
		ResourceLocation items = id("items.png");
		ResourceLocation white = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
		RenderType body = EntityMaskPostEffect.maskRenderType(RenderType.entityTranslucent(skin));
		RenderType item = EntityMaskPostEffect.maskRenderType(RenderType.entityCutout(items));
		List<String> faults = new ArrayList<>();
		if (body == item || !drawsWith(body, skin) || !drawsWith(item, items)) {
			faults.add("two pictures do not have a mask type each: " + body + " and " + item);
		}
		for (RenderType same : List.of(RenderType.entityCutoutNoCull(skin), RenderType.armorCutoutNoCull(skin),
				RenderType.eyes(skin), ModRenderTypes.standTranslucent(skin), ModRenderTypes.standEmissiveQuads(skin),
				ModRenderTypes.standSurfaceDiagnostic(skin, true))) {
			if (EntityMaskPostEffect.maskRenderType(same) != body) {
				faults.add(same + " has another mask type than the material with the same picture");
			}
		}
		if (!drawsWith(EntityMaskPostEffect.maskRenderType(RenderType.entitySolid(skin)), white)) {
			faults.add("a material that is drawn whole in the world is cut out in the mask");
		}
		RenderType swirl = RenderType.energySwirl(skin, 0.25F, 0.5F);
		RenderType swirlMask = EntityMaskPostEffect.maskRenderType(swirl);
		if (swirlMask == body || !String.valueOf(swirlMask).contains(swirl.toString())) {
			faults.add("a picture that moves is not drawn by its own state: " + swirlMask);
		}
		RenderType glint = RenderType.create("rotp_mask_test:glint", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
				256, false, false, RenderType.CompositeState.builder()
						.setTextureState(new RenderStateShard.TextureStateShard(skin, true, false))
						.setTransparencyState(RenderStateShard.GLINT_TRANSPARENCY)
						.createCompositeState(false));
		for (RenderType shine : List.of(glint, ModRenderTypes.standSurfaceOverlay(glint, () -> null, glint, glint))) {
			if (EntityMaskPostEffect.maskRenderType(shine) != null) {
				faults.add("a glint leaves its face in the mask: " + shine);
			}
		}
		check(faults.isEmpty(), "the mask does not follow the picture:\n  " + String.join("\n  ", faults));

		EntityMaskPostEffect.MaskBuffers buffers = new EntityMaskPostEffect.MaskBuffers();
		try {
			// a player in armour with trims, enchanted, a sword and a shield in hand; asked for twice, as two hands do
			List<RenderType> user = List.of(RenderType.entityTranslucent(skin), RenderType.armorCutoutNoCull(id("layer_1.png")),
					RenderType.armorCutoutNoCull(id("layer_2.png")), RenderType.armorCutoutNoCull(id("armor_trims.png")),
					RenderType.armorEntityGlint(), RenderType.glint(), RenderType.entityTranslucentCull(items),
					RenderType.entityGlintDirect(), RenderType.entitySolid(id("shields.png")));
			List<RenderType> stand = List.of(ModRenderTypes.standTranslucent(id("stand.png")));
			int userDraws = draws(buffers, user);
			int standDraws = draws(buffers, stand);
			System.out.println("entity mask draws: " + userDraws + " for a user in armour with a sword and a shield, "
					+ standDraws + " for a Stand of one picture");
			check(userDraws == 6 && standDraws == 1, "a mask is not one draw a picture");

			EntityMaskPostEffect.ForcedMaskBuffer capture =
					new EntityMaskPostEffect.ForcedMaskBuffer(buffers.begin(), buffers);
			VertexConsumer held = capture.getBuffer(RenderType.entityTranslucent(skin));
			capture.getBuffer(RenderType.entityCutout(items));
			// a consumer kept while another material is asked for, and an enchanted item in a format that has no mask
			held.addVertex(0, 0, 0, -1, 0, 0, 0, 0, 0, 1, 0);
			VertexMultiConsumer.create(capture.getBuffer(RenderType.glint()), capture.getBuffer(RenderType.lightning()));
		}
		finally {
			buffers.release();
		}
	}

	private static boolean drawsWith(RenderType maskRenderType, ResourceLocation picture) {
		return String.valueOf(maskRenderType).contains("texture[Optional[" + picture + "]");
	}

	/** Every buffer a group fills is one draw of its mask. */
	private static int draws(EntityMaskPostEffect.MaskBuffers buffers, List<RenderType> materials) {
		EntityMaskPostEffect.ForcedMaskBuffer capture = new EntityMaskPostEffect.ForcedMaskBuffer(buffers.begin(), buffers);
		Set<VertexConsumer> filled = Collections.newSetFromMap(new IdentityHashMap<>());
		for (int time = 0; time < 2; time++) {
			for (RenderType material : materials) {
				if (capture.getBuffer(material) instanceof BufferBuilder builder) {
					filled.add(builder);
				}
			}
		}
		return filled.size();
	}

	// But for the cut a mask is what the game's rendertype_entity_solid makes of a white picture, so a whole body's is what it was.
	private static void verifyMaskShader() {
		Path shaders = Path.of(System.getProperty("user.dir")).resolve("src/main/resources/assets/jojo_ripples/shaders/core");
		String fragment = read(shaders.resolve("entity_mask.fsh"));
		String vertex = read(shaders.resolve("entity_mask.vsh"));
		check(compact(fragment.substring(fragment.indexOf("void main()"))).equals("voidmain(){"
						+ "if(texture(Sampler0,texCoord0).a<0.1){discard;}"
						+ "vec4color=vertexColor*ColorModulator;"
						+ "color.rgb=mix(overlayColor.rgb,color.rgb,overlayColor.a);"
						+ "color*=lightMapColor;"
						+ "fragColor=linear_fog(color,vertexDistance,FogStart,FogEnd,FogColor);}"),
				"the mask is not cut where the picture is see-through, or a whole body's mask has changed");
		check(compact(vertex).contains("texCoord0=(TextureMat*vec4(UV0,0.0,1.0)).xy;"), "a moving picture stands still in the mask");
		Matcher declared = Pattern.compile("\"name\": \"([A-Za-z0-9_]+)\"").matcher(read(shaders.resolve("entity_mask.json")));
		int inputs = 0;
		while (declared.find()) {
			inputs++;
			check(Pattern.compile("uniform \\w+ " + declared.group(1) + ";").matcher(vertex + fragment).find(),
					"entity_mask does not take " + declared.group(1));
		}
		check(inputs == count(vertex + fragment, "\nuniform "), "entity_mask has an input its JSON lacks");
		String source = compact(read(Path.of(System.getProperty("user.dir")).resolve(
				"src/main/java/rotp/core/api/client/render/EntityMaskPostEffect.java")));
		check(source.contains("RenderSystem.resetTextureMatrix();compositeIntoWorld=worldTarget;"),
				"the mask's picture is moved by a texture matrix somebody left");
		check(source.contains("RenderSystem.setTextureMatrix(textureMatrix);"), "the texture matrix is not given back");
	}

	private static void verifyCaptureProjectionParity() {
		Vec3 camera = new Vec3(100.25D, 72.5D, -200.75D);
		Matrix4f parent = new Matrix4f().translation(0.125F, -0.0625F, 0.25F).rotateZ(0.12F);
		Matrix4f parentBefore = new Matrix4f(parent);
		Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), 16F / 9F, 0.05F, 1000F);
		for (float yaw : new float[] { 0, 70, -125 }) {
			for (float pitch : new float[] { 0, -25, 40 }) {
				Matrix4f cameraView = new Matrix4f().rotateX((float) Math.toRadians(pitch))
						.rotateY((float) Math.toRadians(yaw));
				Matrix4f cameraBefore = new Matrix4f(cameraView);
				Matrix4f captured = EntityMaskPostEffect.captureModelView(parent, cameraView);
				for (Vec3 point : List.of(new Vec3(101, 72, -207), new Vec3(99, 74, -203))) {
					Vector4f expected = new Vector4f((float) (point.x - camera.x),
							(float) (point.y - camera.y), (float) (point.z - camera.z), 1.0F);
					cameraView.transform(expected);
					parent.transform(expected);
					projection.transform(expected);
					Vector4f actual = EntityMaskPostEffect.projectPosition(
							point.x, point.y, point.z, camera, captured, projection);
					check(actual.equals(expected, 0.00001F),
							"mask and bounds differ from the normal parent * camera transform");
					if (actual.w > 0.001F && actual.z >= -actual.w && actual.z <= actual.w) {
						float u = actual.x / actual.w * 0.5F + 0.5F;
						float v = actual.y / actual.w * 0.5F + 0.5F;
						check(Math.abs(EntityMaskPostEffect.clipCoordinate(u) - expected.x / expected.w) < 0.00001F
								&& Math.abs(EntityMaskPostEffect.clipCoordinate(v) - expected.y / expected.w) < 0.00001F,
								"mask projection and framebuffer-quad coordinates disagree at yaw=" + yaw
										+ ", pitch=" + pitch + ", actual=" + actual + ", expected=" + expected);
					}
				}
				check(parent.equals(parentBefore) && cameraView.equals(cameraBefore),
						"capture matrix construction mutated its caller's matrices");
			}
		}
	}

	/** What the partial tick is for a held, slowed or paused body: HeldBodyPartialTickSmokeTest. */
	private static void verifyEntityInterpolation() {
		String mask = compact(read(Path.of("src/main/java/rotp/core/api/client/render/EntityMaskPostEffect.java")));
		check(mask.contains("prepareRequest(dispatcher,request,ClientUtil.partialTick(event.getPartialTick(),request.entity()));")
						&& mask.contains("entity,yaw,HitStop.partialTick(entity.getId(),entity.tickCount,partialTick),poseStack,forcedMask,")
						&& !mask.contains("PartialTick(!") && !mask.contains("getGameTimeDeltaPartialTick("),
				"the mask is not drawn with the partial tick the level draws its body with");
		String outline = compact(read(Path.of("src/main/java/rotp/core/client/render/creature/CreatureOutlineRenderer.java")));
		check(outline.contains("floatpartialTick=ClientUtil.partialTick(deltaTracker,entity);")
						&& outline.contains("HitStop.partialTick(entity.getId(),entity.tickCount,partialTick),pose,silhouette,")
						&& !outline.contains("getGameTimeDeltaPartialTick("),
				"a creature's outline is not drawn with the partial tick the level draws the creature with");
	}

	private static void verifyDepthWriteResetBetweenGroups() {
		String source = compact(read(Path.of("src/main/java/rotp/core/"
				+ "api/client/render/EntityMaskPostEffect.java")));
		int captureStart = source.indexOf("privatestaticvoidrenderGroupMaskGeometry(");
		int captureEnd = source.indexOf("privatestaticPreparedRequestprepareRequest(", captureStart);
		check(captureStart >= 0 && captureEnd > captureStart,
				"mask geometry capture boundary is missing");
		String capture = source.substring(captureStart, captureEnd);
		int writesEnabled = capture.indexOf("RenderSystem.depthMask(true);");
		int depthClear = capture.indexOf("clearUsedMask(currentMaskTarget);");
		int draw = capture.indexOf("delegate.endBatch();");
		check(writesEnabled >= 0 && writesEnabled < depthClear && depthClear < draw
				&& !capture.substring(writesEnabled, draw).contains("RenderSystem.depthMask(false)"),
				"each mask group must enable depth writes before clearing and drawing, even after a composite");
		// Only what the last group covered is cleared; all of it for a frame's first group and after a failed one.
		check(capture.contains("ScreenRectused=maskUsed;maskUsed=null;"
						+ "if(used==null){mask.clear(Minecraft.ON_OSX);return;}if(used.isEmpty()){return;}")
						&& capture.contains("RenderSystem.enableScissor(")
						&& capture.contains("try{mask.clear(Minecraft.ON_OSX);}finally{RenderSystem.disableScissor();}")
						&& source.contains("maskUsed=null;for(RenderGroupgroup:groups.values()){")
						&& source.contains("group.requests(),maskModelView);maskUsed=MASK_EXTENT.around(0.0F,aspect,"),
				"a mask group can be drawn over what an earlier one left");
		int composite = source.indexOf("staticvoiddrawComposite(");
		int compositeEnd = source.indexOf("privatestaticvoidblitAuraToMain(", composite);
		String drawComposite = source.substring(composite, compositeEnd);
		int worldBranch = drawComposite.indexOf("if(worldTarget!=null){");
		int screenBranch = drawComposite.indexOf("else{", worldBranch);
		check(worldBranch >= 0 && screenBranch > worldBranch
				&& drawComposite.substring(worldBranch, screenBranch).contains("RenderSystem.depthMask(true);")
				&& drawComposite.substring(screenBranch).startsWith(
						"else{RenderSystem.disableDepthTest();RenderSystem.depthMask(false);}"),
				"screen-space aura composition must remain depth-write disabled; only the in-world composite keeps depth");
	}

	// R773 stand-depth item 3: with Resolve on, Fabulous's transparency pass had cleared the main depth by AFTER_LEVEL, so the
	// aura showed through nearer entities; and an aura behind water vanished in every vanilla mode. Without a shader pack the
	// mask effects now join the world right before translucent terrain, after the Stand queue, and keep their entities' depth.
	static void verifyAuraJoinsTheWorldBeforeTranslucentTerrain() {
		Path root = Path.of(System.getProperty("user.dir"));
		String hook = compact(read(root.resolve(
				"src/main/java/rotp/core/mixin/client/standshader/StandTranslucencyLevelRendererMixin.java")));
		int stands = hook.indexOf("standTranslucencyFramebuffer.beforeTranslucentTerrain();");
		int auras = hook.indexOf("EntityMaskPostEffect.beforeTranslucentTerrain(levelRenderer,projectionMatrix);");
		int terrain = hook.indexOf("original.call(");
		check(stands >= 0 && auras > stands && terrain > auras,
				"auras must join the world after the Stands and before translucent terrain");

		String source = compact(read(root.resolve(
				"src/main/java/rotp/core/api/client/render/EntityMaskPostEffect.java")));
		int early = source.indexOf("publicstaticvoidbeforeTranslucentTerrain(LevelRenderer");
		int earlyEnd = source.indexOf("recordWorldTarget(", early);
		check(early >= 0 && earlyEnd > early, "the in-world aura entry is missing");
		String entry = source.substring(early, earlyEnd);
		check(entry.startsWith("publicstaticvoidbeforeTranslucentTerrain(LevelRendererlevelRenderer,Matrix4fprojectionMatrix){"
						+ "if(isCapturePass()||ClientRenderCompatibility.snapshot().irisShaderPackInUse()){return;}"),
				"an Iris pack's world targets must never receive raw aura colour");
		check(entry.contains("levelRenderer.getItemEntityTarget()")
						&& entry.contains("newMatrix4f(),projectionMatrix,")
						&& entry.contains("runFrame(event,newWorldTarget(itemEntityLayer!=null?itemEntityLayer:"
								+ "minecraft.getMainRenderTarget(),itemEntityLayer!=null));"),
				"the in-world aura must go to Fabulous's item-entity layer or the main target, under the level's own view");
		check(source.contains("returnentityLayer?0.0F:0.1F;"),
				"aura depth: every covered texel in the item-entity layer, vanilla's translucent cutoff in the main target");
		int run = source.indexOf("privatestaticvoidrunFrame(");
		check(run >= 0 && source.indexOf("compositeIntoWorld=worldTarget;", run) > run
						&& source.indexOf("finally{state.restore(pack!=null?mainTarget:null);compositeIntoWorld=null;"
								+ "compositeOverPack=null;}", run) > run,
				"the in-world mode must not outlive its frame");
		check(source.contains("if(worldTarget!=null){blitAuraIntoWorld(currentAuraTarget,worldTarget);}"
						+ "elseif(compositeOverPack!=null){blitAuraOverPack(currentAuraTarget,compositeOverPack);}"
						+ "else{blitAuraToMain(currentAuraTarget,mainTarget);}"),
				"an in-world aura must keep its depth when it reaches the world");
		int blit = source.indexOf("privatestaticvoidblitAuraIntoWorld(");
		int blitEnd = source.indexOf("staticvoiddrawClipQuad(", blit);
		check(blit >= 0 && blitEnd > blit, "the in-world aura blit is missing");
		String intoWorld = source.substring(blit, blitEnd);
		int slot = intoWorld.indexOf("RenderSystem.setShaderTexture(0,aura.getColorTextureId());");
		int colour = intoWorld.indexOf("blit.setSampler(\"Sampler0\",aura.getColorTextureId());");
		// setDefaultUniforms refills Sampler0 from slot 0: without the slot the blit drew the mask's white texture over the world.
		check(slot >= 0 && slot < colour, "the in-world aura blit must put the aura in shader texture slot 0");
		int depth = intoWorld.indexOf("depth.setSampler(\"DepthSampler\",aura.getDepthTextureId());");
		check(colour >= 0 && depth > colour
						&& intoWorld.contains("RenderSystem.colorMask(false,false,false,false);")
						&& intoWorld.contains("RenderSystem.depthFunc(GL11.GL_LEQUAL);")
						&& intoWorld.contains("blendPremultiplied();"),
				"the in-world aura blit must lay its colour, premultiplied in the item-entity layer, then its depth");
		check(source.contains("auraTarget.setFilterMode(GL11.GL_LINEAR);"),
				"the aura target, half the screen's size, is enlarged without smoothing");
		check(source.contains("auraTarget=newTextureTarget(width,height,true,Minecraft.ON_OSX);")
						&& source.contains("RenderSystem.depthMask(true);currentAuraTarget.clear(Minecraft.ON_OSX);"),
				"the aura target must hold and clear a depth");

		String aura = read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/stand_aura_composite.fsh"));
		check(aura.contains("gl_FragDepth = alpha >= uDepthWriteAlpha && nearestEntityDepth < VALID_DEPTH_MAX")
						&& aura.contains("? nearestEntityDepth\n        : 1.0;")
						&& aura.contains("blocksAway(bodyDepth) - blocksAway(sceneDepth)\n"),
				"the aura must keep its entity's depth and still yield to nearer scene depth");
		check(read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/stand_aura_composite.json"))
						.contains("{ \"name\": \"uDepthWriteAlpha\", \"type\": \"float\", \"count\": 1, \"values\": [ 2.0 ] }"),
				"the aura depth threshold uniform is missing");
		String resolve = read(root.resolve(
				"src/main/resources/assets/jojo_ripples/shaders/core/private_target_depth_resolve.fsh"));
		check(resolve.contains("if (depth >= 1.0) {\n        discard;") && resolve.contains("gl_FragDepth = depth;"),
				"the depth resolve must write only a private target's own depth");
		check(read(root.resolve("src/main/java/rotp/core/client/shader/ModShaders.java"))
						.contains("JojoMod.resLoc(\"private_target_depth_resolve\")"),
				"the depth resolve shader is not loaded");
	}

	// R773 G7-D1: under an Iris pack the aura was refused outright and fell back to faint shells drawn over the body, so no
	// aura showed. The mask effects now run there too, composited at AFTER_LEVEL over the pack's final image in the pack's
	// own framebuffer, against the world depth read from it (the upscaled extent stretched), and the logical binding goes
	// back to the main target afterwards.
	static void verifyAuraOverAnIrisPack() {
		Path root = Path.of(System.getProperty("user.dir"));
		String source = compact(read(root.resolve(
				"src/main/java/rotp/core/api/client/render/EntityMaskPostEffect.java")));
		check(source.contains("PackFinalTargetpack=worldTarget==null&&ClientRenderCompatibility.snapshot().irisShaderPackInUse()"
						+ "?state.packFinalTarget():null;"),
				"an Iris pack must take the late path over its final framebuffer");
		check(source.contains("sceneTarget=preparePackSceneDepth(mainTarget,pack);")
						&& source.contains("CosmosRenderExtent.scaledOrNull(pack.width(),pack.height())")
						&& source.contains("GL30.glBlitFramebuffer(pack.x(),pack.y(),pack.x()+sourceWidth,pack.y()+sourceHeight,"
								+ "0,0,width,height,GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);"),
				"under a pack the aura must test the world depth read from the pack, its upscaled extent stretched");
		check(source.contains("privatestaticvoidblitAuraOverPack(RenderTargetaura,PackFinalTargetpack){blitAura(aura,pack::bind);}")
						&& source.contains("targetState.restoreAfterLogicalMainTarget(logicalMainTarget);"),
				"under a pack the aura must go to the pack's framebuffer and hand the logical binding back to the main target");
		check(source.contains("if(packSceneDepth!=null){packSceneDepth.destroyBuffers();packSceneDepth=null;}")
						&& source.contains("if(maskTarget==null&&auraTarget==null&&packSceneDepth==null){"),
				"the pack depth copy must be released with the other targets on reload, resize and world exit");
		String compositor = compact(read(root.resolve(
				"src/main/java/rotp/core/client/entityrender/stand/aura/StandAuraMaskCompositor.java")));
		check(!compositor.contains("irisShaderPackInUse"), "the Stand aura must not refuse an Iris pack");
		for (String file : new String[] {"stand_aura_composite.json", "stand_aura_composite.fsh"}) {
			check(!read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/" + file)).contains("uTexelSize"),
					"an unused uniform declared in " + file + " is reported at every resource reload");
		}
	}

	// R773 TWOH armament (gate A ruling 1): the composite leaves premultiplied colour in the aura target, and the blit
	// multiplied it by alpha again (colour x alpha^2): a light aura drew a band darker than the sky behind it by day. The
	// blits now add the target's colour as it is, and the target's coverage accumulates "over" across groups.
	static void verifyPremultipliedAuraTarget() {
		Path root = Path.of(System.getProperty("user.dir"));
		String source = compact(read(root.resolve(
				"src/main/java/rotp/core/api/client/render/EntityMaskPostEffect.java")));
		int composite = source.indexOf("staticvoiddrawComposite(");
		int compositeEnd = source.indexOf("privatestaticvoidblitAuraToMain(", composite);
		check(composite >= 0 && compositeEnd > composite, "the composite is missing");
		String drawComposite = source.substring(composite, compositeEnd);
		check(drawComposite.contains("RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,"
						+ "GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,GlStateManager.SourceFactor.ONE,"
						+ "GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);")
						&& !drawComposite.contains("defaultBlendFunc"),
				"the composite must premultiply into the target and accumulate its coverage over earlier groups");
		int toMain = source.indexOf("privatestaticvoidblitAuraToMain(");
		int toMainEnd = source.indexOf("privatestaticvoidblitAuraIntoWorld(", toMain);
		String blitToMain = source.substring(toMain, toMainEnd);
		check(blitToMain.contains("RenderSystem.enableBlend();blendPremultiplied();")
						&& !blitToMain.contains("defaultBlendFunc") && !blitToMain.contains("SRC_ALPHA,"),
				"the blit to the main target multiplies the premultiplied aura by its alpha again");
		int intoWorld = source.indexOf("privatestaticvoidblitAuraIntoWorld(");
		int intoWorldEnd = source.indexOf("privatestaticvoidblendPremultiplied(", intoWorld);
		check(intoWorld >= 0 && intoWorldEnd > intoWorld, "the in-world blit or the premultiplied blend is missing");
		String blitIntoWorld = source.substring(intoWorld, intoWorldEnd);
		check(blitIntoWorld.contains("RenderSystem.enableBlend();blendPremultiplied();")
						&& !blitIntoWorld.contains("defaultBlendFunc")
						&& !blitIntoWorld.contains("SourceFactor.SRC_ALPHA"),
				"the in-world blit (main target or Fabulous's item-entity layer) must add premultiplied colour");
		int helper = source.indexOf("privatestaticvoidblendPremultiplied(){");
		int helperEnd = source.indexOf("}", helper);
		check(helper >= 0 && source.substring(helper, helperEnd).equals(
						"privatestaticvoidblendPremultiplied(){RenderSystem.blendFuncSeparate("
								+ "GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,"
								+ "GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);"),
				"the premultiplied blend is not ONE, ONE_MINUS_SRC_ALPHA for colour and coverage");
		// What the target holds and what reaches the frame, for a light aura over a lighter sky.
		float frame = 0.82F;
		float colour = 0.95F;
		float alpha = 0.6F;
		float premultiplied = colour * alpha;
		float fixedResult = frame * (1.0F - alpha) + premultiplied;
		check(fixedResult > frame && Math.abs(fixedResult - (frame * (1.0F - alpha) + colour * alpha)) < 1.0E-6F,
				"premultiplied colour over the frame is not the straight blend");
	}

	// The mist style is so many blocks wide: the composite gets shape units per block unclamped (the thickness scale
	// clamps a box estimate to 0.18-2.6, x8) and the primary entity's centre, where a world-anchored noise starts.
	static void verifyBlockScale() {
		Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), 16F / 9F, 0.05F, 1000F);
		Vec3 camera = new Vec3(10.5D, 64.0D, -3.25D);
		Matrix4f view = new Matrix4f();
		for (float distance : new float[] { 0.75F, 2.0F, 5.0F, 40.0F }) {
			Vector4f bottom = EntityMaskPostEffect.projectPosition(10.5D, 64.0D, -3.25D - distance, camera, view, projection);
			Vector4f top = EntityMaskPostEffect.projectPosition(10.5D, 65.0D, -3.25D - distance, camera, view, projection);
			float exact = top.y / top.w - bottom.y / bottom.w;
			float scale = EntityMaskPostEffect.shapeUnitsPerBlock(projection, bottom.w);
			check(Math.abs(scale - exact) < 1.0E-4F * Math.max(1.0F, exact),
					"shape units per block at " + distance + " blocks: " + scale + " instead of " + exact);
		}
		check(EntityMaskPostEffect.shapeUnitsPerBlock(projection, 0.75F) > 1.5F,
				"the block scale is clamped like the aura thickness scale (2.6 / 8)");
		check(Float.isFinite(EntityMaskPostEffect.shapeUnitsPerBlock(projection, 0.0F))
						&& EntityMaskPostEffect.shapeUnitsPerBlock(projection, 0.0F)
								== EntityMaskPostEffect.shapeUnitsPerBlock(projection, 0.05F),
				"a centre at or behind the eye gives an unbounded block scale");
		String source = compact(read(Path.of(System.getProperty("user.dir")).resolve(
				"src/main/java/rotp/core/api/client/render/EntityMaskPostEffect.java")));
		check(source.contains("floatblockScale=shapeUnitsPerBlock(projection,projectedCentre.w);")
						&& source.contains("anchorX=projectedCentre.x/projectedCentre.w*aspectRatio;")
						&& source.contains("anchorY=projectedCentre.y/projectedCentre.w;")
						&& source.contains("if(requests.isEmpty()){anchorX=projected.anchorX();anchorY=projected.anchorY();}")
						&& source.contains("blockScale=Math.max(blockScale,projected.blockScale());")
						&& source.contains("group.auraThicknessScale(),group.blockScale(),group.anchorX(),group.anchorY(),"),
				"the group's block scale (its nearest entity) or its anchor (its first entity) does not reach the composite");
	}

	// An effect gets the part of the screen its geometry covers, plus its own reach: the entity's box, a corner behind the eye
	// and a fixed 300 pixels round it made most of the screen out of one body.
	static void verifyMaskExtent() {
		float aspect = 16F / 9F;
		Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), aspect, 0.05F, 1000F);
		Matrix4f view = new Matrix4f().rotateY((float) Math.toRadians(30));
		Matrix4f back = new Matrix4f(view).invert();
		MaskExtent extent = new MaskExtent();

		extent.begin(view, projection);
		addFace(extent, back, new float[][] {{-1, -2, -10}, {2, -2, -10}, {2, 1, -10}, {-1, 1, -10}});
		EntityMaskPostEffect.ScreenRect rect = extent.around(0.0F, aspect, 0.0F, 0.0F);
		float scale = projection.m11() / 10.0F;
		check(near(rect.minU(), 0.5F - 0.5F * scale / aspect) && near(rect.maxU(), 0.5F + scale / aspect)
						&& near(rect.minV(), 0.5F - scale) && near(rect.maxV(), 0.5F + 0.5F * scale),
				"the extent is not the drawn face's part of the screen: " + rect);
		EntityMaskPostEffect.ScreenRect reached = extent.around(0.1F, aspect, 0.01F, 0.02F);
		check(near(reached.minU(), rect.minU() - 0.05F / aspect - 0.01F) && near(reached.maxU(), rect.maxU() + 0.05F / aspect + 0.01F)
						&& near(reached.minV(), rect.minV() - 0.05F - 0.02F) && near(reached.maxV(), rect.maxV() + 0.05F + 0.02F),
				"the reach, in halves of the screen's height, is not laid round the extent: " + reached);

		// An arm far out of the entity's box counts like any other face.
		addFace(extent, back, new float[][] {{6, 0, -10}, {7, 0, -10}, {7, 1, -10}, {6, 1, -10}});
		check(near(extent.around(0.0F, aspect, 0.0F, 0.0F).maxU(), 0.5F + 3.5F * scale / aspect),
				"geometry away from the first face is cut off");

		// To the right of the eye and past it: cut at the near plane, it takes the right side and not the whole screen.
		extent.begin(view, projection);
		addFace(extent, back, new float[][] {{1, -1, 2}, {1, 1, 2}, {1, 1, -4}, {1, -1, -4}});
		rect = extent.around(0.0F, aspect, 0.0F, 0.0F);
		check(near(rect.minU(), 0.5F + 0.5F * projection.m00() / 4.0F) && rect.maxU() == 1.0F
						&& rect.minV() == 0.0F && rect.maxV() == 1.0F,
				"a face that passes the eye is not cut at the near plane: " + rect);

		extent.begin(view, projection);
		check(extent.around(0.1F, aspect, 0.01F, 0.01F).isEmpty(), "a mask with nothing drawn claims a part of the screen");
		addFace(extent, back, new float[][] {{-1, -1, 3}, {1, -1, 3}, {1, 1, 3}, {-1, 1, 3}});
		check(extent.around(0.1F, aspect, 0.01F, 0.01F).isEmpty(), "a body wholly behind the eye claims a part of the screen");
		addFace(extent, back, new float[][] {{40, -1, -3}, {41, -1, -3}, {41, 1, -3}, {40, 1, -3}});
		check(extent.around(0.1F, aspect, 0.01F, 0.01F).isEmpty(), "a body far off the screen claims a part of it");
	}

	// The aura tells what hides it by distance in blocks: a depth of the world's projection has to give its distance back,
	// also with view bobbing and a hurt tilt in the matrix.
	static void verifyDepthRange() {
		for (float far : new float[] {128.0F, 768.0F, 2048.0F}) {
			for (float tilt : new float[] {0.0F, 14.0F}) {
				Matrix4f sway = new Matrix4f().translation(0.03F, -0.05F, 0.0F)
						.rotateZ((float) Math.toRadians(tilt)).rotateX((float) Math.toRadians(tilt / 3.0F));
				Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70), 16F / 9F, 0.05F, far).mul(sway);
				EntityMaskPostEffect.DepthRange range = EntityMaskPostEffect.DepthRange.of(projection);
				for (float distance : new float[] {0.5F, 3.0F, 20.0F, 40.0F, 100.0F}) {
					Vector4f at = sway.invert(new Matrix4f()).transform(new Vector4f(0.4F, -0.3F, -distance, 1.0F));
					projection.transform(at);
					float depth = at.z / at.w * 0.5F + 0.5F;
					float blocks = range.near() / ((1.0F - depth) + depth * range.nearOverFar());
					check(Math.abs(blocks - distance) < 0.0002F * distance * distance + 0.001F,
							"a depth " + distance + " blocks away reads as " + blocks + " (far " + far + ", tilt " + tilt + ")");
				}
			}
		}
		check(compact(read(Path.of(System.getProperty("user.dir")).resolve(
						"src/main/java/rotp/core/api/client/render/EntityMaskPostEffect.java")))
						.contains("shader.safeGetUniform(\"uDepthRange\").set("
								+ "context.depthRange().near(),context.depthRange().nearOverFar());"),
				"the composites do not get the world's depth range");
	}

	// The jumps have to carry a mask pixel's place as far as the band reaches: one power of two too few and it ends early.
	static void verifyOutlineField() {
		for (int reach = 1; reach <= 1100; reach++) {
			int[] jumps = OutlineField.jumps(reach);
			int carried = 0;
			for (int pass = 0; pass < jumps.length; pass++) {
				carried += jumps[pass];
				check(pass == 0 || jumps[pass] == Math.max(jumps[pass - 1] / 2, 1), "the jumps for " + reach + " are not halved");
			}
			check(jumps[0] <= reach && carried > reach && jumps[jumps.length - 1] == 1 && jumps[jumps.length - 2] == 1,
					"the jumps for a reach of " + reach + " texels carry " + carried);
		}
		Path root = Path.of(System.getProperty("user.dir"));
		String source = compact(read(root.resolve(
				"src/main/java/rotp/core/api/client/render/EntityMaskPostEffect.java")));
		// At 1920 x 1080 with the aura at half size, and a body of a given size in texels.
		check(!OutlineField.pays(960, 540, new EntityMaskPostEffect.ScreenRect(0.5F, 0.5F, 0.54F, 0.57F), 10, 16 * 8)
						&& OutlineField.pays(960, 540, new EntityMaskPostEffect.ScreenRect(0.3F, 0.1F, 0.6F, 0.8F), 32, 16 * 33),
				"a far body gets the outline's passes, or a near one all the reads along rays");
		check(source.contains("shader.setSampler(\"uNearestTex\",context.outlineTexture()!=0?context.outlineTexture()"
						+ ":mask.getColorTextureId());")
						&& source.contains("ROUGH_OUTLINE_FIELD.release();OUTLINE_FIELD.release();maskTargetWidth=-1;"),
				"the composite does not get the outline, or its textures outlive the other targets");
		check(source.contains("RenderTargetpicture=context.sceneColour()!=null?context.sceneColour():mask;"
						+ "shader.setSampler(\"uSceneColorTex\",picture.getColorTextureId());")
						&& source.contains("pack!=null?pack.framebuffer():main.frameBufferId")
						&& source.contains("sceneColour.destroyBuffers();sceneColour=null;"),
				"the composite does not get the picture so far, not the pack's, or it is never given back");
		check(source.contains("if(compositeIntoWorld!=null&&compositeIntoWorld.entityLayer()){"
						+ "layOverScene(context,main,compositeIntoWorld.target());}")
						&& source.contains("RenderTargetscene=layerInPicture?context.sceneColour():context.sceneTarget();"),
				"under Fabulous the picture so far has no Stands, or its depth none: an effect would be drawn over them");
		// Under a pack a Stand is not in the picture before its own late composite, and the frame's last one must not stay queued.
		check(source.contains("(standsComeLater&&request.overStands()?later:now).add(request);")
						&& source.contains("enqueue(entity,newQueuedRequest(entity,null,groupKey,reach,true));")
						&& source.contains("enqueue(subject,newQueuedRequest(null,subject,groupKey,reach,true));")
						&& source.contains("FrameOverStandsframe=frameOverStands;frameOverStands=null;if(frame!=null){")
						&& compact(read(root.resolve("src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java")))
								.contains("publicvoidcompositeIfPending(){if(usedThisFrame){compositeAndReset(null);}"
										+ "EntityMaskPostEffect.afterStands();}"),
				"an effect that draws a Stand anew comes before the Stand is in the picture");
		check(source.contains("restingAuraTarget=auraTarget;")
						&& source.contains("restingAuraTarget.destroyBuffers();restingAuraTarget=null;"),
				"two effects of different scales have the aura target made anew in every frame, or one of the two is never given back");
		String shaders = compact(read(root.resolve("src/main/java/rotp/core/client/shader/ModShaders.java")));
		check(shaders.contains("loadPrivateTargetCoreShader(event,JojoMod.resLoc(\"mask_outline\"),"
						+ "DefaultVertexFormat.POSITION_TEX,"),
				"mask_outline is not loaded as a private shader: Iris would draw it into the world");
		String fragment = read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/mask_outline.fsh"));
		Matcher declared = Pattern.compile("\"name\": \"(u[A-Za-z]+)\"").matcher(
				read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/mask_outline.json")));
		int inputs = 0;
		while (declared.find()) {
			inputs++;
			check(Pattern.compile("uniform \\w+ " + declared.group(1) + ";").matcher(fragment).find(),
					"mask_outline does not take " + declared.group(1));
		}
		check(inputs == count(fragment, "\nuniform "), "mask_outline has an input its JSON lacks");
	}

	/** One face in view space, written as the mask's vertices are: in the frame before the view, among other elements. */
	private static void addFace(MaskExtent extent, Matrix4f back, float[][] corners) {
		VertexFormat format = DefaultVertexFormat.NEW_ENTITY;
		ByteBuffer vertices = ByteBuffer.allocate(format.getVertexSize() * corners.length).order(ByteOrder.nativeOrder());
		for (int corner = 0; corner < corners.length; corner++) {
			Vector4f at = back.transform(new Vector4f(corners[corner][0], corners[corner][1], corners[corner][2], 1.0F));
			int offset = corner * format.getVertexSize() + format.getOffset(VertexFormatElement.POSITION);
			vertices.putFloat(offset, at.x).putFloat(offset + 4, at.y).putFloat(offset + 8, at.z);
		}
		extent.add(vertices, format, VertexFormat.Mode.QUADS, corners.length);
	}

	private static boolean near(float actual, float expected) {
		return Math.abs(actual - expected) < 1.0E-4F;
	}

	private static void verifyFailureEpisodeLatch() {
		EntityMaskPostEffect.FailureEpisodeLatch latch =
				new EntityMaskPostEffect.FailureEpisodeLatch();

		check(latch.tryReportFailure(),
				"first failed group did not report");
		latch.settleBatch(true, true);
		check(latch.isReported(),
				"mixed success/failure batch cleared the failure episode");
		check(!latch.tryReportFailure(),
				"persistent failed group reported again");

		latch.settleBatch(false, false);
		check(latch.isReported(),
				"empty batch cleared the failure episode");
		latch.settleBatch(true, false);
		check(!latch.isReported(),
				"fully successful batch did not recover the latch");
		check(latch.tryReportFailure(),
				"new failure after recovery did not report");
	}

	private static void verifySourceBoundary() {
		Path root = Path.of(System.getProperty("user.dir"));
		String source = read(root.resolve(
				"src/main/java/rotp/core/api/"
						+ "client/render/EntityMaskPostEffect.java"));
		int frameMethod = source.indexOf(
				"public static void onFrame(");
		int drained = source.indexOf(
				"effect.drainQueue()", frameMethod);
		int depthCheck = source.indexOf(
				"canSampleSceneDepth(", drained);
		check(source.contains(
						"new IdentityHashMap<>()")
						&& frameMethod >= 0
						&& drained > frameMethod
						&& depthCheck > drained,
				"mask requests are not identity keyed and drained fail-closed");
		check(source.contains("renderer.render(")
						&& source.contains("poseStack.translate(")
						&& source.contains(
								"renderX + renderOffset.x")
						&& source.contains(
								"renderY + renderOffset.y")
						&& source.contains(
								"renderZ + renderOffset.z")
						&& !source.contains("dispatcher.render("),
				"capture no longer calls only the registered renderer");
		check(source.contains(
						"format == DefaultVertexFormat.NEW_ENTITY")
						&& source.contains(
								"format == DefaultVertexFormat.BLOCK")
						&& source.contains(
								"return DISCARDING_VERTICES;"),
				"capture vertex-format ownership drifted");
		int sourceRenderState = source.indexOf(
				"source.setupRenderState();");
		int privateTargetBind = source.indexOf(
				"target.bindWrite(false);", sourceRenderState);
		check(sourceRenderState >= 0
						&& privateTargetBind > sourceRenderState
						&& source.contains(
								"source::clearRenderState")
						&& source.contains(
								"delegate.endBatch();"),
				"BLOCK capture no longer preserves source cutout state");
		check(source.contains("ModShaders"
						+ "::privateTargetEntityMask")
						&& !source.contains("GameRenderer"
								+ "::getRendertypeEntitySolidShader"),
				"mask drawing can still let Iris replace the private FBO");
		String compactSource = compact(source);
		check(count(
						compactSource,
						"renderer.getRenderOffset(entity,partialTick)")
						== 1
						&& compactSource.contains(
								"newPreparedRequest("
										+ "request,renderer,renderOffset,partialTick)")
						&& compactSource.contains(
								".move(request.renderOffset())")
						&& compactSource.contains(
								"renderX+renderOffset.x")
						&& compactSource.contains(
								"renderY+renderOffset.y")
						&& compactSource.contains(
								"renderZ+renderOffset.z"),
				"renderer offset is not shared by bounds and capture");
		check(compactSource.contains("RenderSystem.getModelViewMatrix(),event.getModelViewMatrix()")
				&& compactSource.contains("modelView.set(maskModelView);")
				&& compactSource.contains("RenderSystem.setProjectionMatrix(event.getProjectionMatrix(),sorting);")
				&& compactSource.contains("renderGroupMaskGeometry(minecraft,event,requests);}")
				&& compactSource.contains("finally{try{RenderSystem.setProjectionMatrix(projection,sorting);}")
				&& compactSource.contains("finally{modelView.popMatrix();RenderSystem.applyModelViewMatrix();}")
				&& compactSource.contains("box=drawnBox(prepared);}ProjectedScaleprojected=projectScale(box,event,maskModelView,")
				&& compactSource.contains("MASK_EXTENT.begin(maskModelView,event.getProjectionMatrix());renderGroupMask(")
				&& compactSource.contains("publicvoiddraw(MeshDatamesh){MASK_EXTENT.add(mesh);super.draw(mesh);}")
				&& compactSource.contains("returnnewMaskRedirectRenderType(RenderType.create(")
				&& compactSource.contains("MASK_EXTENT.around(group.reach(),aspect,(float)ROOM_TEXELS/currentAuraTarget.viewWidth,"
						+ "(float)ROOM_TEXELS/currentAuraTarget.viewHeight);if(bounds.isEmpty()){continue;}")
				&& compactSource.contains("ClientUtil.partialTick(event.getPartialTick(),request.entity())")
				&& count(compactSource, "floatpartialTick=request.partialTick();") == 2
				&& count(compactSource, "entity.xOld") == 2
				&& count(compactSource, "entity.yOld") == 2
				&& count(compactSource, "entity.zOld") == 2
				&& !compactSource.contains("getGameTimeDeltaTicks()")
				&& !compactSource.contains("entity.xo")
				&& !compactSource.contains("entity.yo")
				&& !compactSource.contains("entity.zo"),
				"mask transform scope, shared projection or entity interpolation contract drifted");
		check(!source.contains("renderFlame(")
						&& !source.contains("renderShadow(")
						&& !source.contains("renderHitbox("),
				"dispatcher-owned auxiliary passes entered the mask path");
		check(source.contains(
						"renderedAny |= context.drewComposite()")
				&& source.contains("if (renderedAny) {")
				&& source.contains("blitAuraToMain("),
				"a no-draw compositor can still touch the final main target");
		int blitMethod = compactSource.indexOf(
				"privatestaticvoidblitAuraToMain(");
		int blitSampler = compactSource.indexOf(
				"shader.setSampler(\"Sampler0\","
						+ "aura.getColorTextureId());",
				blitMethod);
		int blitDraw = compactSource.indexOf(
				"drawClipQuad(", blitSampler);
		check(blitMethod >= 0
						&& blitSampler > blitMethod
						&& blitDraw > blitSampler,
				"raw private-target blit lost its V0 aura sampler");
		check(source.contains(
						"RenderLevelStageEvent.Stage.AFTER_LEVEL")
						&& !source.contains(
								"RenderLevelStageEvent.Stage.AFTER_ENTITIES")
						&& source.contains(
								"() -> mainTarget.bindWrite(true)"),
				"aura composition can still run in the Iris G-buffer stage");
		check(source.contains("finally {\n\t\t\tstate.restore(pack != null ? mainTarget : null);")
						&& source.contains(
								"RenderSystem.setProjectionMatrix(")
						&& source.contains(
								"RenderSystem.getModelViewStack().set(")
						&& source.contains(
								"GlStateManager._activeTexture(")
						&& source.contains(
								"RenderSystem.restoreGlState(glState)")
						&& source.contains(
								"GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox);")
						&& source.contains(
								"GlStateManager._scissorBox(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);")
						&& source.contains(
								"RenderSystem.setShader(() -> shader)"),
				"mask state restoration coverage drifted");
		check(source.contains(
						"shader.safeGetUniform(\"uMaskUvMin\")"
								+ ".set(0.0F, 0.0F)")
						&& source.contains(
								"shader.safeGetUniform(\"uMaskUvMax\")"
										+ ".set(1.0F, 1.0F)")
						&& source.contains(
								".setUv(minU, minV)")
						&& source.contains(
								".setUv(maxU, maxV)"),
				"full-size mask UV or framebuffer Y mapping drifted");
	}

	private static void verifyStateNeutralPrivateCaptureBoundary() {
		Path root = Path.of(System.getProperty("user.dir"));
		String renderState = compact(read(root.resolve(
				"src/main/java/rotp/core/compat/v1_21_4/"
						+ "renderstate/EntityRenderState.java")));
		check(renderState.contains(
						"reusedState.displayFireAnimation="
								+ "EntityMaskPostEffect.isCapturePass()"
								+ "?false:entity.displayFireAnimation();"),
				"mask capture can consume entity fire-animation state");

		String standRenderer = compact(read(root.resolve(
				"src/main/java/rotp/core/client/"
						+ "entityrender/stand/StandEntityRenderer.java")));
		check(count(standRenderer, "entity.setNoFireAnimFrame();") == 1
						&& standRenderer.contains(
								"if(!EntityMaskPostEffect.isCapturePass())"
										+ "{entity.setNoFireAnimFrame();}"),
				"mask capture can mutate Stand fire-animation state");

		String obstructionLayer = compact(read(root.resolve(
				"src/main/java/rotp/core/client/"
						+ "entityrender/stand/"
						+ "StandClassicObstructionLayer.java")));
		check(obstructionLayer.contains(
						"renderClassicOutline(poseStack,bufferSource,")
						&& count(obstructionLayer,
								"outlineBufferSource()") == 0
						&& count(standRenderer,
								"StandOutlineBuffers.open(") == 1
						&& standRenderer.contains(
								"ObstructionRenderMode.CLASSIC_OUTLINE&&"
										+ "!EntityMaskPostEffect.isCapturePass()){"
										+ "if(StandOutlineBuffers.available()){"
										+ "bufferSource=StandOutlineBuffers.open("),
				"mask capture can write to the global outline buffer");
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(
				"rotp_mask_test", path);
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + path, error);
		}
	}

	private static String compact(String source) {
		return source.replaceAll("\\s+", "");
	}

	private static int count(String source, String needle) {
		int matches = 0;
		int from = 0;
		while ((from = source.indexOf(needle, from)) >= 0) {
			matches++;
			from += needle.length();
		}
		return matches;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
