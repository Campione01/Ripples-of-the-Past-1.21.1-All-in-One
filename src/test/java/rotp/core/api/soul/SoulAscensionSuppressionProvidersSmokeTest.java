package rotp.core.api.soul;

import java.util.List;

import net.minecraft.resources.ResourceLocation;

public final class SoulAscensionSuppressionProvidersSmokeTest {
	private SoulAscensionSuppressionProvidersSmokeTest() {}

	public static void run() {
		SoulAscensionSuppressionProviders.resetForTests();
		SoulAscensionQuery query = new SoulAscensionQuery(null, null, null, null);

		check(!SoulAscensionSuppressionProviders.isSuppressed(query),
				"a soul was suppressed without providers");
		check(!SoulAscensionSuppressionProviders.isSuppressingDamage(null),
				"an unknown death counted as suppressing damage");
		check("jojo_ripples:suppresses_soul_ascension".equals(
				SoulAscensionSuppressionProviders.DAMAGE_TAG.location().toString()),
				"the soul suppression damage tag moved: "
						+ SoulAscensionSuppressionProviders.DAMAGE_TAG.location());

		ResourceLocation pass = id("pass");
		ResourceLocation failing = id("failing");
		ResourceLocation suppress = id("suppress");
		SoulAscensionSuppressionProviders.register(pass, ignored -> false);
		SoulAscensionSuppressionProviders.register(
				failing, ignored -> {
					throw new IllegalStateException("expected test failure");
				});
		check(!SoulAscensionSuppressionProviders.isSuppressed(query),
				"a passing or failing provider suppressed the soul");
		SoulAscensionSuppressionProviders.register(
				suppress, asked -> asked == query);
		check(SoulAscensionSuppressionProviders.isSuppressed(query),
				"a provider's suppression after a failing one was ignored");
		check(!SoulAscensionSuppressionProviders.isSuppressed(
				new SoulAscensionQuery(null, null, null, null)),
				"a provider's answer leaked to another death");
		check(SoulAscensionSuppressionProviders.registeredOwners().equals(
				List.of(pass, failing, suppress)),
				"soul ascension suppression provider order changed");
		expectIllegalState(() -> SoulAscensionSuppressionProviders.register(
				pass, ignored -> true));
		SoulAscensionSuppressionProviders.resetForTests();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("rotp_test", path);
	}

	private static void expectIllegalState(Runnable action) {
		try {
			action.run();
		}
		catch (IllegalStateException expected) {
			return;
		}
		throw new AssertionError(
				"duplicate soul ascension suppression provider was accepted");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
