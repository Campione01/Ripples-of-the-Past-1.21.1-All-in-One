package rotp.core.gametest;

import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.core.JojoMod;

import net.minecraft.world.entity.LivingEntity;

final class R775RevivalFixtures {
	private static final String PREFIX = "r775_test_block_";

	static {
		LivingRevivalBlockers.register(JojoMod.resLoc("test/r775_block"),
				(entity, kind) -> entity.getTags().contains(PREFIX + kind.name()));
	}

	private R775RevivalFixtures() {}

	static void block(LivingEntity target, LivingRevivalKind kind) {
		target.addTag(PREFIX + kind.name());
	}
}
