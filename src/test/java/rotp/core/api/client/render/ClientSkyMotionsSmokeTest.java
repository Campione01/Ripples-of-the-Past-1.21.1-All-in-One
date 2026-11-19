package rotp.core.api.client.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.resources.ResourceLocation;

public final class ClientSkyMotionsSmokeTest {
	private ClientSkyMotionsSmokeTest() {}

	public static void run() {
		ClientSkyMotions.resetForTests();
		check(ClientSkyMotions.cloudTimeOffsetTicks(null, 0.5F) == 0.0D && ClientSkyMotions.starTrailDegrees(null, 0.5F) == 0.0F,
				"no provider must leave the clouds and stars alone");
		ClientSkyMotion none = new ClientSkyMotion() {};
		check(none.cloudTimeOffsetTicks(0.0F) == 0.0D && none.starTrailDegrees(0.0F) == 0.0F, "a motion that says nothing must move nothing");
		verifyRegistry();
		verifySanitising();
		verifyTrail();
		verifyMixinContract();
		ClientSkyMotions.resetForTests();
	}

	private static void verifyRegistry() {
		AtomicInteger ignoredCalls = new AtomicInteger();
		ClientSkyMotions.register(id("a_failed"), query -> {
			throw new IllegalStateException("expected provider failure");
		});
		ClientSkyMotions.register(id("b_inactive"), query -> null);
		ClientSkyMotions.register(id("c_active"), query -> motion(1200.0D, 10.0F));
		ClientSkyMotions.register(id("d_ignored"), query -> {
			ignoredCalls.incrementAndGet();
			return motion(5.0D, 5.0F);
		});
		check(ClientSkyMotions.cloudTimeOffsetTicks(null, 0.0F) == 1200.0D, "the first active provider did not win the clouds");
		check(ClientSkyMotions.starTrailDegrees(null, 0.0F) == 10.0F, "the first active provider did not win the stars");
		check(ignoredCalls.get() == 0, "a provider after the first active one was asked");
		check(ClientSkyMotions.registeredOwners().equals(List.of(id("a_failed"), id("b_inactive"), id("c_active"), id("d_ignored"))),
				"registration order changed");
		try {
			ClientSkyMotions.register(id("c_active"), query -> null);
			throw new AssertionError("a duplicate owner was accepted");
		}
		catch (IllegalStateException expected) {
			// refused
		}

		ClientSkyMotions.resetForTests();
		ClientSkyMotions.register(id("a_low"), query -> motion(1.0D, 1.0F));
		ClientSkyMotions.register(id("z_high"), 10, query -> motion(2.0D, 2.0F));
		check(ClientSkyMotions.cloudTimeOffsetTicks(null, 0.0F) == 2.0D, "a higher priority registered last did not win");
		check(ClientSkyMotions.resolutionOrder().equals(List.of(id("z_high"), id("a_low"))), "resolution is not by descending priority");
		ClientSkyMotions.resetForTests();
		ClientSkyMotions.register(id("tie_b"), 5, query -> motion(1.0D, 1.0F));
		ClientSkyMotions.register(id("tie_a"), 5, query -> motion(2.0D, 2.0F));
		check(ClientSkyMotions.cloudTimeOffsetTicks(null, 0.0F) == 2.0D, "a tie was not decided by owner id");
		check(ClientSkyMotions.DEFAULT_PRIORITY == 0, "the default priority moved");

		// a motion that throws for the clouds leaves the stars its answer
		ClientSkyMotions.resetForTests();
		ClientSkyMotions.register(id("clouds_throw"), query -> new ClientSkyMotion() {
			@Override
			public double cloudTimeOffsetTicks(float partialTick) {
				throw new IllegalStateException("expected cloud failure");
			}

			@Override
			public float starTrailDegrees(float partialTick) {
				return 12.0F;
			}
		});
		check(ClientSkyMotions.cloudTimeOffsetTicks(null, 0.0F) == 0.0D, "a failing cloud offset did not fail open");
		check(ClientSkyMotions.starTrailDegrees(null, 0.0F) == 12.0F, "a failing cloud offset took the star trail with it");
	}

	private static void verifySanitising() {
		ClientSkyMotions.resetForTests();
		ClientSkyMotions.register(id("nan"), query -> motion(Double.NaN, Float.NaN));
		check(ClientSkyMotions.cloudTimeOffsetTicks(null, 0.0F) == 0.0D, "a NaN offset moved the clouds");
		check(ClientSkyMotions.starTrailDegrees(null, 0.0F) == 0.0F, "a NaN trail drew stars");
		ClientSkyMotions.resetForTests();
		ClientSkyMotions.register(id("inf"), query -> motion(Double.POSITIVE_INFINITY, Float.POSITIVE_INFINITY));
		check(ClientSkyMotions.cloudTimeOffsetTicks(null, 0.0F) == 0.0D, "an infinite offset moved the clouds");
		check(ClientSkyMotions.starTrailDegrees(null, 0.0F) == 0.0F, "an infinite trail drew stars");
		check(ClientSkyMotions.limitTrail(500.0F) == ClientSkyMotions.MAX_TRAIL_DEGREES, "a long trail was not cut");
		check(ClientSkyMotions.limitTrail(-500.0F) == -ClientSkyMotions.MAX_TRAIL_DEGREES, "a long reverse trail was not cut");
		check(ClientSkyMotions.limitTrail(0.01F) == 0.0F && ClientSkyMotions.limitTrail(-0.01F) == 0.0F, "a trail too short to see was drawn");
		check(ClientSkyMotions.limitTrail(3.0F) == 3.0F, "a plain trail was changed");
		ClientSkyMotions.resetForTests();
		ClientSkyMotions.register(id("negative"), query -> motion(-40.0D, -6.0F));
		check(ClientSkyMotions.cloudTimeOffsetTicks(null, 0.0F) == -40.0D, "a negative offset (clouds backwards) was refused");
		check(ClientSkyMotions.starTrailDegrees(null, 0.0F) == -6.0F, "a reverse trail was refused");
	}

	private static void verifyTrail() {
		check(ClientSkyMotions.trailSampleCount(0.0F) == 1 && ClientSkyMotions.trailTurns(0.0F).length == 1
				&& ClientSkyMotions.trailTurns(0.0F)[0] == 0.0F, "no trail must be the one ordinary draw");
		check(ClientSkyMotions.trailAlpha(0, 1) == 1.0F, "the ordinary draw lost brightness");
		for (float trail : new float[] {0.06F, 0.4F, 1.0F, 3.0F, 10.0F, 45.0F, 90.0F, 400.0F, -2.0F, -30.0F}) {
			float[] turns = ClientSkyMotions.trailTurns(trail);
			int n = turns.length;
			check(n >= 2 && n <= ClientSkyMotions.MAX_TRAIL_SAMPLES, "a trail of " + trail + " is drawn " + n + " times");
			check(turns[0] == 0.0F, "the star is not drawn where it is for " + trail);
			float limited = ClientSkyMotions.limitTrail(trail);
			check(Math.abs(turns[n - 1] - -limited) < 1.0E-4F, "the trail's end for " + trail + " is " + turns[n - 1]);
			for (int k = 1; k < n; k++) {
				check(Math.abs(turns[k]) > Math.abs(turns[k - 1]) && Math.signum(turns[k]) == -Math.signum(limited),
						"the turns do not run back along the trail for " + trail);
			}
			float previous = ClientSkyMotions.trailAlpha(0, n);
			for (int k = 1; k < n; k++) {
				float alpha = ClientSkyMotions.trailAlpha(k, n);
				check(alpha > 0.0F && alpha < previous && alpha <= ClientSkyMotions.TRAIL_PEAK_ALPHA,
						"the trail does not fade from the star outwards at " + k + " of " + n + ": " + alpha);
				previous = alpha;
			}
		}
		check(ClientSkyMotions.trailSampleCount(90.0F) == ClientSkyMotions.MAX_TRAIL_SAMPLES, "a long trail does not use the sample cap");
		// stars about 0.25 degrees wide must leave a line: a short trail is sampled finely enough
		float[] turns = ClientSkyMotions.trailTurns(3.0F);
		check(Math.abs(turns[1] - turns[0]) <= ClientSkyMotions.DEGREES_PER_SAMPLE * 1.5F,
				"a trail of 3 degrees is sampled too coarsely: " + turns[1]);
	}

	private static void verifyMixinContract() {
		String source = source("src/main/java/rotp/core/mixin/client/render/LevelRendererSkyMotionMixin.java");
		check(source.contains("@Mixin(LevelRenderer.class)"), "the sky motion hook is not on LevelRenderer");
		check(source.contains("CLOUD_SCROLL_SLOT = 16"), "the cloud scroll slot changed");
		check(source.contains("index = CLOUD_SCROLL_SLOT") && source.contains("at = @At(\"STORE\")"),
				"the cloud scroll is not changed where vanilla stores it");
		check(source.contains("return scroll + jojo_ripples$cloudOffsetTicks * CLOUD_BLOCKS_PER_TICK;")
						&& source.contains("CLOUD_BLOCKS_PER_TICK = 0.03D"),
				"the cloud offset is not added to the scroll in vanilla's units");
		check(source.contains("ClientSkyMotions.cloudTimeOffsetTicks(level, partialTick)"), "the clouds do not ask the providers");
		check(source.contains("ClientSkyMotions.starTrailDegrees(level, partialTick)"), "the stars do not ask the providers");
		check(source.contains("trail == 0.0F || buffer != starBuffer || ClientRenderCompatibility.snapshot().irisShaderPackInUse()"),
				"the trail is not left to the star buffer, to no-trail frames and to shader packs");
		check(source.contains("original.call(buffer, modelView, projection, shader);\n\t\t\treturn;"),
				"the untouched path is not the original draw");
		check(source.contains("new Matrix4f(modelView).rotateX((float) Math.toRadians(turns[k]))"), "the trail does not turn the sky about its axis");
		check(source.contains("RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);"), "the shader colour is not restored");
		String mixins = source("src/main/resources/jojo_ripples.mixins.json");
		check(mixins.contains("\"client.render.LevelRendererSkyMotionMixin\""), "the sky motion mixin is not registered");
		String suppress = source("src/main/java/rotp/core/mixin/client/render/LevelRendererSkyPresentationMixin.java");
		check(suppress.contains("ClientSkyRenderers.suppressesClouds(") && suppress.contains("order = -1"),
				"suppressed clouds no longer cancel before the offset is asked");
	}

	private static ClientSkyMotion motion(double clouds, float trail) {
		return new ClientSkyMotion() {
			@Override
			public double cloudTimeOffsetTicks(float partialTick) {
				return clouds;
			}

			@Override
			public float starTrailDegrees(float partialTick) {
				return trail;
			}
		};
	}

	private static String source(String path) {
		try {
			return Files.readString(Path.of(path)).replace("\r\n", "\n");
		}
		catch (IOException exception) {
			throw new AssertionError("Could not read " + path, exception);
		}
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("rotp_test", path);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
