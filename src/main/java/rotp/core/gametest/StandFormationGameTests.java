package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.powersystem.standpower.slots.StandFormation;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Several Stands of one host stand apart in alternating lanes (StandFormation), never overlapping: across the host's
 * facing their footprints are at least the gap apart, idle or attacking, whatever the host's yaw.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandFormationGameTests {
	private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("rotp_test", "stand_formation");
	private static final double EPSILON = 1.0E-3;
	private static final float[] YAWS = { 0.0F, 90.0F, 217.0F };

	private StandFormationGameTests() {}

	/** Lanes 0, +1, -1, +2, -2, ...: for 2 to 8 Stands at every yaw, equal offsets are a whole lane apart across. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void formationLanesNeverOverlap(GameTestHelper helper) {
		helper.assertTrue(StandFormation.lane(0) == 0 && StandFormation.lane(1) == 1 && StandFormation.lane(2) == -1
				&& StandFormation.lane(3) == 2 && StandFormation.lane(4) == -2 && StandFormation.lane(7) == 4,
				"The lanes do not alternate 0, +1, -1, +2, -2");
		double width = 0.6D;
		double gap = 0.5D;
		Vec3 idle = new Vec3(-0.75D, 0.2D, -0.75D);
		for (int stands = 2; stands <= 8; stands++) {
			for (float yaw : YAWS) {
				List<Vec3> placed = new ArrayList<>();
				for (int slot = 0; slot < stands; slot++) {
					Vec3 relative = idle.add(StandFormation.shift(slot, width + gap));
					placed.add(StandOffsetFromUser.relativeToAbsolute(relative, StandOffsetFromUser.Rotations.HEAD, yaw, 0.0F,
							Optional.empty(), true));
				}
				assertApart(helper, placed, width, gap, yaw, stands + " idle Stands");
			}
		}
		helper.succeed();
	}

	/** Four summoned Stands of one host, idle, then all in one front offset as an attack puts them: never overlapping. */
	@GameTest(template = "empty", timeoutTicks = 60)
	public static void formationOfSummonedStands(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
		host.setNoGravity(true);
		host.setYRot(217.0F);
		host.setYHeadRot(217.0F);
		List<StandType> types = List.of(ModStands.STAR_PLATINUM.get(), ModStands.MAGICIANS_RED.get(),
				ModStands.SILVER_CHARIOT.get(), ModStands.HIEROPHANT_GREEN.get());
		StandSlotsGameTests.give(helper, PowerClass.STAND.attachGet(host), types.get(0));
		helper.assertTrue(StandSlots.enable(host, OWNER, 3), "Could not enable the slots");
		for (int slot = 1; slot <= 3; slot++) {
			StandSlotsGameTests.give(helper, StandSlots.power(host, slot), types.get(slot));
		}
		for (int slot = 0; slot <= 3; slot++) {
			helper.assertTrue(StandSlots.summon(host, slot), "Could not summon slot " + slot);
		}
		helper.runAfterDelay(12, () -> {
			try {
				List<StandEntity> stands = summoned(host);
				helper.assertTrue(stands.size() == 4, "Not four Stands out: " + stands.size());
				assertStandsApart(helper, host, stands, "idle");
				Vec3 front = new Vec3(0.0D, 0.2D, 0.5D);
				for (StandEntity stand : stands) {
					stand.offsetFromUser.setOffset(front, StandOffsetFromUser.Rotations.HEAD);
				}
				List<Vec3> attacking = new ArrayList<>();
				for (StandEntity stand : stands) {
					attacking.add(stand.offsetFromUser.getAbsoluteOffset(host, false));
				}
				double widest = stands.stream().mapToDouble(StandEntity::getBbWidth).max().orElse(0);
				assertApart(helper, attacking, widest, 0.5D, host.getYRot(), "four attacking Stands");
				helper.succeed();
			}
			finally {
				StandSlots.unsummonAll(host);
				host.discard();
			}
		});
	}

	private static List<StandEntity> summoned(Zombie host) {
		List<StandEntity> stands = new ArrayList<>();
		for (StandPower power : StandSlots.powers(host)) {
			StandEntity stand = power.getSummonedStandEntity();
			if (stand != null) {
				stands.add(stand);
			}
		}
		return stands;
	}

	private static void assertStandsApart(GameTestHelper helper, Zombie host, List<StandEntity> stands, String what) {
		List<Vec3> positions = new ArrayList<>();
		double widest = 0;
		for (StandEntity stand : stands) {
			positions.add(stand.position().subtract(host.position()));
			widest = Math.max(widest, stand.getBbWidth());
		}
		assertApart(helper, positions, widest, 0.5D, host.getYRot(), stands.size() + " " + what + " Stands");
	}

	// footprints in the host's turned frame: apart across or along its facing by the width plus the gap
	private static void assertApart(GameTestHelper helper, List<Vec3> positions, double width, double gap, float yaw, String what) {
		Vec3 across = StandOffsetFromUser.relativeToAbsolute(new Vec3(1, 0, 0), StandOffsetFromUser.Rotations.HEAD, yaw, 0.0F,
				Optional.empty(), true);
		Vec3 along = StandOffsetFromUser.relativeToAbsolute(new Vec3(0, 0, 1), StandOffsetFromUser.Rotations.HEAD, yaw, 0.0F,
				Optional.empty(), true);
		for (int i = 0; i < positions.size(); i++) {
			for (int j = i + 1; j < positions.size(); j++) {
				Vec3 delta = positions.get(j).subtract(positions.get(i));
				double apartAcross = Math.abs(delta.dot(across)) - width;
				double apartAlong = Math.abs(delta.dot(along)) - width;
				helper.assertTrue(Math.max(apartAcross, apartAlong) >= gap - EPSILON, what + " at yaw " + yaw + ": Stands "
						+ i + " and " + j + " are " + Math.max(apartAcross, apartAlong) + " apart, under the gap " + gap);
			}
		}
	}
}
