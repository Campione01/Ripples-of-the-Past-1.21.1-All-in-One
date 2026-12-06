package rotp.core.api.client.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;

public final class TimeStopBackgroundOverridesSmokeTest {
	private TimeStopBackgroundOverridesSmokeTest() {}

	public static void run() {
		TimeStopBackgroundOverrides.resetForTests();
		TimeStopState.Instance ordinary = stop(1, false);
		TimeStopState.Instance absolute = stop(2, true);
		check(!TimeStopBackgroundOverrides.replaces(ordinary), "an empty registry replaced a stop's background");

		AtomicInteger asked = new AtomicInteger();
		ResourceLocation failing = id("a_failing");
		ResourceLocation owner = id("b_owner");
		TimeStopBackgroundOverrides.register(failing, instance -> {
			throw new IllegalStateException("expected rule failure");
		});
		TimeStopBackgroundOverrides.register(owner, instance -> {
			asked.incrementAndGet();
			return instance.id() == 1 || instance.absolute();
		});
		check(TimeStopBackgroundOverrides.replaces(ordinary),
				"a failing rule hid the next owner's answer, or the owner's yes did not replace the background");
		check(!TimeStopBackgroundOverrides.replaces(stop(3, false)),
				"a rule that said no for a stop replaced its background");
		int askedBeforeAbsolute = asked.get();
		check(!TimeStopBackgroundOverrides.replaces(absolute),
				"an absolute stop's background was replaced");
		check(asked.get() == askedBeforeAbsolute, "a rule was asked about an absolute stop");
		try {
			TimeStopBackgroundOverrides.register(owner, instance -> true);
			throw new AssertionError("a second registration of an owner was accepted");
		}
		catch (IllegalStateException expected) {
			// refused, as the other owner-keyed registries refuse it
		}
		check(TimeStopBackgroundOverrides.replaces(ordinary), "a refused registration replaced the owner's rule");
		TimeStopBackgroundOverrides.resetForTests();
		check(!TimeStopBackgroundOverrides.replaces(ordinary), "the reset kept a rule");
		verifyShaderContract();
	}

	private static void verifyShaderContract() {
		String source = source("src/main/java/rotp/core/client/shader/TimeStopShaderManager.java");
		int hook = source.indexOf("TimeStopBackgroundOverrides.replaces(");
		int draw = source.indexOf("restartShaderPipeline();");
		check(hook >= 0, "the time stop shader no longer asks whether an add-on replaced the background");
		check(draw > hook, "the time stop shader draws before it asks whether an add-on replaced the background");
	}

	private static TimeStopState.Instance stop(int id, boolean absolute) {
		return new TimeStopState.Instance(id, 40, 40, new ChunkPos(0, 0), 1, -1, "smoke").withAbsolute(absolute);
	}

	private static String source(String path) {
		try {
			return Files.readString(Path.of(path));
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
