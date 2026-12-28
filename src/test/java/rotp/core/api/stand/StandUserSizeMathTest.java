package rotp.core.api.stand;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.fml.loading.LoadingModList;
import rotp.core.subsystems.scale.BodyScaleMath;
import rotp.core.subsystems.scale.MaidMarriageStageDetector;

public final class StandUserSizeMathTest {
	private StandUserSizeMathTest() {}

	public static void main(String[] args) {
		growthAndShrink();
		powerAndSpeedRanks();
		recoveryEndsOnTheLastPaidStep();
		juvenileAndSpecies();
		incomingDamage();
		equipment();
		parallelRegistration();
		System.out.println("StandUserSizeMathTest passed");
	}

	// R775: add-ons register their contributors from common setup, which NeoForge runs for all mods at once
	private static void parallelRegistration() {
		int threads = 8, each = 1500;
		List<?> contributors = contributors();
		for (int round = 0; round < 20; round++) {
			contributors.clear();
			CyclicBarrier start = new CyclicBarrier(threads);
			ExecutorService pool = Executors.newFixedThreadPool(threads);
			try {
				List<Future<?>> registering = new ArrayList<>();
				for (int thread = 0; thread < threads; thread++) {
					registering.add(pool.submit(() -> {
						start.await();
						for (int i = 0; i < each; i++) {
							StandUserSize.registerContributor((user, context) -> {});
						}
						return null;
					}));
				}
				for (Future<?> done : registering) {
					done.get();
				}
			}
			catch (ExecutionException e) {
				throw new AssertionError("a contributor registered alongside others failed in round " + round, e.getCause());
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new AssertionError(e);
			}
			finally {
				pool.shutdownNow();
			}
			int kept = contributors.size();
			if (kept != threads * each) {
				contributors.clear();
				throw new AssertionError("contributors registered at once kept " + kept + " of " + threads * each
						+ " in round " + round);
			}
		}
		contributors.clear();
	}

	private static List<?> contributors() {
		try {
			Field field = StandUserSize.class.getDeclaredField("CONTRIBUTORS");
			field.setAccessible(true);
			return (List<?>) field.get(null);
		}
		catch (ReflectiveOperationException e) {
			throw new AssertionError("StandUserSize keeps no CONTRIBUTORS list", e);
		}
	}

	private static void powerAndSpeedRanks() {
		near(StandStatRank.index(0), 0);
		near(StandStatRank.index(1), 1);
		for (int rank = 2; rank <= 5; rank++) {
			double full = (3 * rank - 1) * 2;
			near(StandStatRank.index((full - 0.01) * 0.5), rank - 1);
			near(StandStatRank.index(full * 0.5), rank);
		}
		near(StandStatRank.index(60), 5);
	}

	private static void growthAndShrink() {
		for (double size : new double[] {0.0625, 0.15, 0.20, 0.5, 0.8, 1, 1.1, 1.5, 1.6}) {
			near(stats(size, 1), Math.max(0.2, size));
		}
		for (double size : new double[] {1.87, 2, 3, 4, 16}) {
			near(stats(size, 1), 2 - 0.4 * Math.exp(-2.5 * (size - 1.6)));
		}
		double h = 1E-7;
		near((BodyScaleMath.growth(1.6 + h, 1.6, 0.4) - BodyScaleMath.growth(1.6 - h, 1.6, 0.4)) / (2 * h), 1);
		near(BodyScaleMath.growth(2, 1.6, 0), 1.6);
		near(BodyScaleMath.towardOne(0.999F, 0.005F), 1);
		near(BodyScaleMath.towardOne(1.3F, 0.005F), 1.295);
	}

	private static void juvenileAndSpecies() {
		double[] stages = {0.25, 0.4, 0.65};
		for (String name : List.of("INFANT", "JUVENILE", "MIDDLE", "CHILD", "ADULT")) {
			int index = MaidMarriageStageDetector.index(name);
			near(stats(1, index < 0 ? 1 : stages[index]), switch (name) {
				case "INFANT" -> 0.25;
				case "JUVENILE" -> 0.4;
				case "ADULT" -> 1;
				default -> 0.65;
			});
		}
		near(stats(1, 0.35), 0.35);
		near(stats(0.5, 0.35), 0.20);
		near(BodyScaleMath.largeSpecies(1.49, 1.5), 1);
		near(BodyScaleMath.largeSpecies(1.5, 1.5), 1.5);
		near(BodyScaleMath.stats(0.5, 1.55, 1, 1, 0.2, 1.6, 0.4), 0.775);
	}

	private static void recoveryEndsOnTheLastPaidStep() {
		float shrunk = 0.15F;
		double enlarged = 1.85;
		for (int step = 1; step <= 170; step++) {
			shrunk = BodyScaleMath.towardOne(shrunk, 0.005F);
			enlarged = BodyScaleMath.towardOne(enlarged, 0.005F);
			if (step == 169) {
				near(shrunk, 0.995);
				near(enlarged, 1.005);
			}
		}
		if (shrunk != 1 || enlarged != 1) {
			throw new AssertionError("Recovery would charge another step at " + shrunk + " or " + enlarged);
		}
	}

	private static double stats(double size, double juvenile) {
		return BodyScaleMath.stats(size, 1, juvenile, 1, 0.2, 1.6, 0.4);
	}

	private static void incomingDamage() {
		near(BodyScaleMath.incoming(0.1, false, false, false, 5, 2), 5);
		near(BodyScaleMath.incoming(0.5, false, false, false, 5, 2), 2);
		near(BodyScaleMath.incoming(0.5, true, false, false, 5, 2), 0.5);
		near(BodyScaleMath.incoming(0.5, true, true, false, 5, 2), 1);
		near(BodyScaleMath.incoming(1.6, false, false, false, 5, 2), 1);
		near(BodyScaleMath.incoming(1.6, false, false, true, 5, 2), 0.625);
		near(BodyScaleMath.incoming(2.2, true, false, false, 5, 2), 2);
	}

	private static void equipment() {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		AttributeInstance hp = new AttributeInstance(Attributes.MAX_HEALTH, ignored -> {});
		hp.setBaseValue(20);
		add(hp, "body", BodyScaleMath.baseDelta(hp.getBaseValue(), 0.5), Operation.ADD_VALUE);
		add(hp, "ring", 10, Operation.ADD_VALUE);
		near(hp.getValue(), 20);
		add(hp, "charm", 0.2, Operation.ADD_MULTIPLIED_BASE);
		near(hp.getValue(), 24);
		add(hp, "relic", 0.5, Operation.ADD_MULTIPLIED_TOTAL);
		near(hp.getValue(), 36);
		near(hp.getBaseValue(), 20);
	}

	private static void add(AttributeInstance hp, String name, double bonus, Operation operation) {
		hp.addTransientModifier(new AttributeModifier(ResourceLocation.fromNamespaceAndPath("jojo_ripples", name), bonus, operation));
	}

	private static void near(double actual, double expected) {
		if (!(Math.abs(actual - expected) < 1E-6)) throw new AssertionError("Expected " + expected + ", got " + actual);
	}
}
