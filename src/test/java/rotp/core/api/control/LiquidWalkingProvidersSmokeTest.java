package rotp.core.api.control;

import java.util.List;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;

public final class LiquidWalkingProvidersSmokeTest {
	private LiquidWalkingProvidersSmokeTest() {}

	public static void run() {
		LiquidWalkingProviders.resetForTests();
		check(!LiquidWalkingProviders.carries(null, null), "somebody was carried without a provider");

		ResourceLocation failed = id("failed");
		ResourceLocation active = id("active");
		LiquidWalkingProviders.register(failed, provider(true));
		LiquidWalkingProviders.register(active, provider(false));
		check(LiquidWalkingProviders.carries(null, null), "a provider's failure kept the next one from carrying");
		check(LiquidWalkingProviders.registeredOwners().equals(List.of(failed, active)), "the order of the providers changed");
		try {
			LiquidWalkingProviders.register(active, provider(false));
		}
		catch (IllegalStateException expected) {
			LiquidWalkingProviders.resetForTests();
			return;
		}
		throw new AssertionError("a second provider of the same owner was accepted");
	}

	private static LiquidWalkingProvider provider(boolean fails) {
		return new LiquidWalkingProvider() {
			@Override
			public boolean carries(LivingEntity entity, FluidState fluid) {
				if (fails) {
					throw new IllegalStateException("expected smoke failure");
				}
				return true;
			}

			@Override
			public void onCarried(LivingEntity entity, FluidState fluid) {}
		};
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
