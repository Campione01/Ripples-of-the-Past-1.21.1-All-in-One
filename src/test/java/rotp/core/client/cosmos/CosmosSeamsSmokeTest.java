package rotp.core.client.cosmos;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.resources.ResourceLocation;

/** The pure parts of the cosmos seams and their two registries: routes, depths, the plan seam's defaults, poses, fades. */
public final class CosmosSeamsSmokeTest {
	private CosmosSeamsSmokeTest() {}

	public static void run() {
		routes();
		shellDepths();
		poses();
		planDefaults();
		footprint();
		fade();
		compositeHooks();
		farTerrain();
	}

	private static void routes() {
		check(CosmosPackRoute.choose(false, 10099, 10099) == CosmosPackRoute.NO_SHADERS,
				"no pack must take no route of a pack");
		check(CosmosPackRoute.choose(true, 10099, 10099) == CosmosPackRoute.DECLARED,
				"a pack that declares the marker's id must take the declared route");
		check(CosmosPackRoute.choose(true, 10098, 10099) == CosmosPackRoute.UNDECLARED
				&& CosmosPackRoute.choose(true, -1, 10099) == CosmosPackRoute.UNDECLARED,
				"a pack that declares another id or none must take the general route");
		check(CosmosPackRoute.general(false) == CosmosPackRoute.NO_SHADERS
				&& CosmosPackRoute.general(true) == CosmosPackRoute.UNDECLARED,
				"an effect without a marker must only tell no shaders from a pack");
		check(CosmosPackRoute.UNDECLARED.fadesTheReturn() && !CosmosPackRoute.DECLARED.fadesTheReturn()
				&& !CosmosPackRoute.NO_SHADERS.fadesTheReturn(),
				"only the general route must fade the return");
	}

	private static void shellDepths() {
		check(CosmosShellDepth.bits(CosmosShellDepth.FARTHEST) == 0x3f7fffff
				&& CosmosShellDepth.bits(CosmosShellDepth.underOne(2)) == 0x3f7ffffe
				&& CosmosShellDepth.bits(CosmosShellDepth.underOne(3)) == 0x3f7ffffd,
				"the shell steps under 1 changed: the depth masks compare these bits");
		check(CosmosShellDepth.FARTHEST == Math.nextDown(1.0F), "King Crimson's shell is one step under 1");
		org.joml.Matrix4f projection = new org.joml.Matrix4f().perspective((float) Math.toRadians(70.0D), 16.0F / 9.0F, 0.05F, 1024.0F);
		float previous = 0.0F;
		for (float distance = 1.0F; distance < 1000.0F; distance *= 2.0F) {
			float depth = CosmosShellDepth.depthAtDistance(projection, distance);
			check(depth > previous && depth < CosmosShellDepth.FARTHEST, "a nearer distance must be a nearer depth: " + distance);
			previous = depth;
		}
		check(Math.abs(CosmosShellDepth.farPlane(projection) - 1024.0F) < 1.0F, "the far plane must be read back from the projection");
	}

	private static void poses() {
		CosmosPlatePose pose = new CosmosPlatePose();
		check(pose.isIdentity(), "a new pose must be the identity");
		pose.rotate(0.0F, 1.0F, 0.0F, (float) (Math.PI / 2.0D), 1.0F, 0.0F, 0.0F, 0.0F);
		check(Math.abs(pose.m02 - 1.0F) < 1.0E-6F && Math.abs(pose.m20 + 1.0F) < 1.0E-6F && Math.abs(pose.m11 - 1.0F) < 1.0E-6F,
				"a quarter turn about y must take x to -z");
		pose.rotate(0.3F, 0.5F, 0.812404F, 0.7F, 0.0F, 0.0F, 1.0F, -1.1F);
		float[][] m = {{pose.m00, pose.m01, pose.m02}, {pose.m10, pose.m11, pose.m12}, {pose.m20, pose.m21, pose.m22}};
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				float dot = m[i][0] * m[j][0] + m[i][1] * m[j][1] + m[i][2] * m[j][2];
				check(Math.abs(dot - (i == j ? 1.0F : 0.0F)) < 1.0E-4F, "two rotations must stay a rotation");
			}
		}
		pose.dx = 3.0F;
		pose.scale = 0.5F;
		pose.setIdentity();
		check(pose.isIdentity(), "the identity must clear the displacement and the scale");
	}

	private static void planDefaults() {
		CosmosPlatePlan plan = new CosmosPlatePlan() {
			@Override public int originX() { return 0; }
			@Override public int originZ() { return 0; }
			@Override public int range() { return 16; }
			@Override public int plateCount() { return 1; }
			@Override public int plateAt(int x, int z) { return 0; }
			@Override public int plateAt(double dx, double dz) { return 0; }
			@Override public double[] polygonX(int plate) { return new double[] {-16, 16, 16, -16}; }
			@Override public double[] polygonZ(int plate) { return new double[] {-16, -16, 16, 16}; }
			@Override public float pivotX(int plate) { return 0.0F; }
			@Override public float pivotZ(int plate) { return 0.0F; }
			@Override public float plateDistance(int plate) { return 0.0F; }
			@Override public float startTick(int plate) { return 0.0F; }
			@Override public float tearStartTick(int plate) { return 10.0F; }
			@Override public float retireTick(int plate) { return 20.0F; }
			@Override public float tearShare(int plate, float tick) { return CosmosPlatePlan.smooth((tick - 10.0F) / 10.0F); }
			@Override public float tearOrder(int plate, int dx, int dz) { return 0.5F; }
			@Override public void pose(int plate, float tick, CosmosPlatePose pose) { pose.setIdentity(); }
			@Override public float endTick() { return 20.0F; }
		};
		check(plan.cuts().isEmpty() && plan.debris() == null, "a plan without cracks or rising blocks must say so by default");
		check(plan.facingX() == 1.0D && plan.facingZ() == 0.0D, "a plan's default facing must be a unit vector");
		check(CosmosPlatePlan.smooth(-1.0F) == 0.0F && CosmosPlatePlan.smooth(0.5F) == 0.5F && CosmosPlatePlan.smooth(2.0F) == 1.0F,
				"the plans' ease must be clamped Hermite");
		check(CosmosPlateLevels.NONE.code(0.5F, 15) == 0 && CosmosPlateLevels.NONE.radiance(0xFFFFFFFF) == 0.0F,
				"no levels must give every quad 0");
	}

	private static void footprint() {
		CosmosNearFootprint near = new CosmosNearFootprint(0, 0, 4, 4, (x, z) -> x + z * 10.0F);
		check(near.top(1, 2) == 21.0F && Float.isNaN(near.top(4, 0)) && Float.isNaN(near.top(-1, 0)),
				"a footprint's bounds must be half open");
		check(Float.isNaN(CosmosNearFootprint.EMPTY.top(0, 0)), "the empty footprint owns nothing");
		check(CosmosNearFootprint.knownGroundTop(64.0F, 64) == Float.POSITIVE_INFINITY
				&& CosmosNearFootprint.knownGroundTop(64.0F, 63) == 64.0F
				&& CosmosNearFootprint.knownGroundTop(Float.NaN, 10) == Float.POSITIVE_INFINITY,
				"a ground top is known only when nothing was emitted above it");
	}

	private static void fade() {
		check(CosmosReturnFade.opacity(0.0F, 0.5F) == 1.0F && CosmosReturnFade.opacity(Float.NaN, 0.5F) == 1.0F,
				"the return fade must start whole");
		check(CosmosReturnFade.opacity(0.05F, 0.5F) > 0.95F && CosmosReturnFade.opacity(0.5F, 0.5F) == 0.0F,
				"the return fade must stay nearly whole at first and be gone at its length");
	}

	private static void compositeHooks() {
		List<String> ran = new ArrayList<>();
		CosmosCompositeHooks.register(id("cosmos_first"), () -> ran.add("first"));
		CosmosCompositeHooks.register(id("cosmos_failing"), () -> {
			throw new IllegalStateException("expected hook failure");
		});
		CosmosCompositeHooks.register(id("cosmos_last"), () -> ran.add("last"));
		CosmosCompositeHooks.beforeComposites();
		check(ran.equals(List.of("first", "last")), "pre-composite hooks must run in order and past one that fails: " + ran);
		CosmosCompositeHooks.beforeComposites();
		check(ran.equals(List.of("first", "last", "first", "last")),
				"a hook that failed once must not stop the others the next frame: " + ran);
		expectIllegalArgument(() -> CosmosCompositeHooks.register(id("cosmos_first"), () -> {}),
				"a pre-composite hook id must not be registered twice");
	}

	private static void farTerrain() {
		check(CosmosFarTerrain.active() == null, "no far-terrain source must be active before one registers");
		CosmosFarTerrain.register(id("cosmos_far_idle"), () -> null);
		check(CosmosFarTerrain.active() == null, "an idle source must not be active");
		expectIllegalArgument(() -> CosmosFarTerrain.register(id("cosmos_far_idle"), () -> null),
				"a far-terrain source id must not be registered twice");
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("rotp_test", path);
	}

	private static void expectIllegalArgument(Runnable action, String message) {
		try {
			action.run();
		} catch (IllegalArgumentException expected) {
			return;
		}
		throw new AssertionError(message);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
