package rotp.core.api.client.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import rotp.core.api.client.render.ClientStarField.Star;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

public final class ClientStarFieldsSmokeTest {
	private ClientStarFieldsSmokeTest() {}

	public static void run() {
		ClientStarFields.resetForTests();
		check(ClientStarFields.resolve(null) == null, "no provider must leave the stars to vanilla");
		verifyRegistry();
		verifyDrawableStars();
		verifyRebuildDecision();
		verifyFormat();
		verifyVanillaLayout();
		verifyMixinContract();
		ClientStarFields.resetForTests();
	}

	private static void verifyRegistry() {
		ResourceLocation failed = id("a_failed");
		ResourceLocation inactive = id("b_inactive");
		ResourceLocation active = id("c_active");
		ResourceLocation ignored = id("d_ignored");
		AtomicInteger ignoredCalls = new AtomicInteger();
		ClientStarField field = fieldOf(7L, List.of(star(0, 1, 0)));
		ClientStarFields.register(failed, query -> {
			throw new IllegalStateException("expected provider failure");
		});
		ClientStarFields.register(inactive, query -> null);
		ClientStarFields.register(active, query -> field);
		ClientStarFields.register(ignored, query -> {
			ignoredCalls.incrementAndGet();
			return fieldOf(8L, List.of());
		});
		ClientStarFields.Active resolved = ClientStarFields.resolve(null);
		check(resolved != null && resolved.owner().equals(active) && resolved.field() == field && resolved.key() == 7L,
				"the first active provider did not win: " + resolved);
		check(ignoredCalls.get() == 0, "a provider after the first active one was asked");
		check(ClientStarFields.registeredOwners().equals(List.of(failed, inactive, active, ignored)), "registration order changed");
		try {
			ClientStarFields.register(active, query -> null);
			throw new AssertionError("a duplicate owner was accepted");
		}
		catch (IllegalStateException expected) {
			// refused
		}

		ClientStarFields.resetForTests();
		ClientStarFields.register(id("a_low"), query -> fieldOf(1L, List.of(star(1, 0, 0))));
		ClientStarFields.register(id("z_high"), 10, query -> fieldOf(2L, List.of(star(1, 0, 0))));
		check(ClientStarFields.resolve(null).key() == 2L, "a higher priority registered last did not win");
		check(ClientStarFields.resolutionOrder().equals(List.of(id("z_high"), id("a_low"))), "resolution is not by descending priority");
		ClientStarFields.resetForTests();
		ClientStarFields.register(id("tie_b"), 5, query -> fieldOf(1L, List.of(star(1, 0, 0))));
		ClientStarFields.register(id("tie_a"), 5, query -> fieldOf(2L, List.of(star(1, 0, 0))));
		check(ClientStarFields.resolve(null).key() == 2L, "a tie was not decided by owner id");
		ClientStarFields.resetForTests();
		check(ClientStarFields.DEFAULT_PRIORITY == 0, "the default priority moved");
	}

	private static void verifyDrawableStars() {
		ResourceLocation owner = id("stars");
		Star good = star(0, 0, -1);
		List<Star> mixed = new ArrayList<>();
		mixed.add(good);
		mixed.add(null);
		mixed.add(new Star(Float.NaN, 0, 1, 0.2F, 0, -1));
		mixed.add(new Star(0, 0, 0, 0.2F, 0, -1));
		mixed.add(new Star(1, 0, 0, 0.0F, 0, -1));
		mixed.add(new Star(1, 0, 0, -0.2F, 0, -1));
		mixed.add(new Star(1, 0, 0, 0.2F, Float.POSITIVE_INFINITY, -1));
		mixed.add(new Star(1, 2, 3, 0.2F, 1.0F, 0x80FF8000));
		List<Star> drawable = ClientStarFields.drawableStars(
				new ClientStarFields.Active(owner, fieldOf(1L, mixed), 1L));
		check(drawable.size() == 2 && drawable.get(0) == good && drawable.get(1).argb() == 0x80FF8000,
				"stars that break the format were not left out: " + drawable);
		check(ClientStarFields.drawableStars(new ClientStarFields.Active(owner, fieldOf(2L, List.of()), 2L)).isEmpty(),
				"a field with no star has drawable stars");
		check(ClientStarFields.drawableStars(new ClientStarFields.Active(owner, new ClientStarField() {
			@Override
			public long key() {
				return 3L;
			}

			@Override
			public List<Star> stars() {
				throw new IllegalStateException("expected star list failure");
			}
		}, 3L)).isEmpty(), "a failing provider kept stars");
	}

	private static void verifyRebuildDecision() {
		check(!ClientStarFields.rebuildNeeded(false, false), "vanilla's stars with no provider were rebuilt");
		check(ClientStarFields.rebuildNeeded(false, true), "a new field did not rebuild the stars");
		check(ClientStarFields.rebuildNeeded(true, false), "vanilla's stars did not come back after a field");
		check(ClientStarFields.rebuildNeeded(true, true), "a changed field did not rebuild the stars");
	}

	private static void verifyFormat() {
		// vanilla's own square for a star straight ahead of -z: the first vertex is the lower right one
		float[] square = ClientStarFields.corners(new Star(0, 0, -5, 0.2F, 0.0F, -1));
		float[] vanilla = {0.2F, -0.2F, -100, 0.2F, 0.2F, -100, -0.2F, 0.2F, -100, -0.2F, -0.2F, -100};
		for (int i = 0; i < 12; i++) {
			check(Math.abs(square[i] - vanilla[i]) < 1.0E-4F, "vertex value " + i + " is " + square[i] + ", vanilla's is " + vanilla[i]);
		}
		RandomSource random = RandomSource.create(12345L);
		for (int n = 0; n < 200; n++) {
			float x = random.nextFloat() * 2 - 1;
			float y = random.nextFloat() * 2 - 1;
			float z = random.nextFloat() * 2 - 1;
			if (x * x + y * y + z * z < 0.01F) {
				continue;
			}
			float size = 0.15F + random.nextFloat() * 0.1F;
			float[] c = ClientStarFields.corners(new Star(x, y, z, size, random.nextFloat() * 6.2831855F, -1));
			double[] centre = new double[3];
			for (int i = 0; i < 4; i++) {
				for (int k = 0; k < 3; k++) {
					centre[k] += c[i * 3 + k] / 4.0D;
				}
			}
			double length = Math.sqrt(x * x + y * y + z * z);
			check(Math.abs(centre[0] - x / length * 100) < 1.0E-3 && Math.abs(centre[1] - y / length * 100) < 1.0E-3
					&& Math.abs(centre[2] - z / length * 100) < 1.0E-3, "the square is not centred on its direction at 100 blocks");
			for (int i = 0; i < 4; i++) {
				double dx = c[i * 3] - centre[0];
				double dy = c[i * 3 + 1] - centre[1];
				double dz = c[i * 3 + 2] - centre[2];
				check(Math.abs(Math.sqrt(dx * dx + dy * dy + dz * dz) - size * Math.sqrt(2)) < 1.0E-3, "a corner is not size from the centre");
				check(Math.abs(dx * centre[0] + dy * centre[1] + dz * centre[2]) < 5.0E-2, "the square is not square to its direction");
			}
			// counter-clockwise seen from the viewer at the origin, as vanilla's squares are
			double ux = c[3] - c[0], uy = c[4] - c[1], uz = c[5] - c[2];
			double vx = c[6] - c[0], vy = c[7] - c[1], vz = c[8] - c[2];
			double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
			check(nx * centre[0] + ny * centre[1] + nz * centre[2] < 0, "the square faces away from the viewer");
		}
	}

	// vanilla's draw loop, kept here only to show that a catalogue copied from it fits the format
	private static void verifyVanillaLayout() {
		RandomSource random = RandomSource.create(10842L);
		int stars = 0;
		for (int j = 0; j < 1500; j++) {
			float x = random.nextFloat() * 2.0F - 1.0F;
			float y = random.nextFloat() * 2.0F - 1.0F;
			float z = random.nextFloat() * 2.0F - 1.0F;
			float size = 0.15F + random.nextFloat() * 0.1F;
			float lengthSquared = x * x + y * y + z * z;
			if (!(lengthSquared <= 0.010000001F) && !(lengthSquared >= 1.0F)) {
				float roll = (float) (random.nextDouble() * (float) Math.PI * 2.0);
				check(new Star(x, y, z, size, roll, 0xFFFFFFFF).isValid(), "a star of vanilla's own field is not valid");
				stars++;
			}
		}
		check(stars > 300 && stars < 1500, "vanilla's seed gave " + stars + " stars");
	}

	private static void verifyMixinContract() {
		String source = source("src/main/java/rotp/core/mixin/client/render/LevelRendererStarFieldMixin.java");
		check(source.contains("@Mixin(LevelRenderer.class)"), "the star hook is not on LevelRenderer");
		check(source.contains("drawStars(Lcom/mojang/blaze3d/vertex/Tesselator;)"), "the hook does not take vanilla's drawStars");
		check(source.contains("protected abstract void createStars();"), "the hook does not rebuild through vanilla's createStars");
		check(source.contains("List<ClientStarField.Star> stars = jojo_ripples$pendingStars;\n\t\tif (stars != null) {"),
				"drawStars is replaced when no field is pending");
		check(source.contains("GameRenderer.getPositionColorShader()"), "the star buffer is not drawn with the colour shader");
		check(source.contains("jojo_ripples$starsFromField && buffer == starBuffer"), "another buffer would take the colour shader");
		check(source.contains("ClientStarFields.rebuildNeeded("), "the rebuild decision is not the tested one");
		String mixins = source("src/main/resources/jojo_ripples.mixins.json");
		check(mixins.contains("\"client.render.LevelRendererStarFieldMixin\""), "the star hook mixin is not registered");
		String vanilla = source("src/main/java/rotp/core/api/client/render/ClientStarFields.java");
		check(vanilla.contains("SKY_RADIUS = 100.0F"), "the star sphere is no longer vanilla's");
	}

	private static Star star(float x, float y, float z) {
		return new Star(x, y, z, 0.2F, 0.0F, 0xFFFFFFFF);
	}

	private static ClientStarField fieldOf(long key, List<Star> stars) {
		return new ClientStarField() {
			@Override
			public long key() {
				return key;
			}

			@Override
			public List<Star> stars() {
				return stars;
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
