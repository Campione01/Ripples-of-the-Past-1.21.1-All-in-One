package rotp.core.gametest;

import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.impl.powers.hamon.entity.HamonBubbleEntity;
import rotp.core.init.ModEntityTypes;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;

@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class BodyScaleIntegrationGameTests {
	private BodyScaleIntegrationGameTests() {}

	@GameTest(template = "empty")
	public static void growthSymmetryChangesNormalDamageAndSyncsWithScaleSettings(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Boolean> symmetry = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("standBodyScale", "enlargementSymmetricDamageTaken"));
		boolean previous = symmetry.get();
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, 1, 2, 1);
		var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			helper.assertFalse(previous, "Ordinary damage must stay unchanged for giants by default");
			symmetry.set(true);
			pig.getAttribute(Attributes.SCALE).setBaseValue(1.6);
			EntityBodyScaleApplier.tickLiving(pig);
			float before = pig.getHealth();
			pig.hurt(pig.damageSources().generic(), 4);
			near(helper, before - pig.getHealth(), 2.5, "Symmetric damage");
			new JojoModConfig.Common.SyncedValues(JojoModConfig.getCommonConfigInstance(false)).writeToBuf(buffer);
			JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(buffer));
			var client = JojoModConfig.getCommonConfigInstance(true).standBodyScale;
			helper.assertTrue(!buffer.isReadable() && client.enlargementSymmetricDamageTaken.get(), "Scale settings did not round trip");
			near(helper, client.growthSoftOverflow.get(), 0.4, "Synced overflow");
			near(helper, client.stage(client.maidMarriageStageStatScales, 2), 0.65, "Synced child stats");
		}
		finally {
			symmetry.set(previous);
			JojoModConfig.resetSyncedConfig();
			buffer.release();
			pig.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aFreeBubbleKeepsItsLaunchSizeAndEyeOffset(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		player.getAttribute(Attributes.SCALE).setBaseValue(0.5);
		player.refreshDimensions();
		HamonBubbleEntity bubble = new HamonBubbleEntity(player, helper.getLevel());
		double size = Math.pow(0.5, 0.75);
		near(helper, bubble.getSizeScale(), size, "Bubble scale");
		near(helper, bubble.getBbWidth(), bubble.getType().getWidth() * size, "Bubble width");
		near(helper, player.getEyePosition(1).y - bubble.getY(), 0.15, "Scaled eye offset");
		player.getAttribute(Attributes.SCALE).setBaseValue(1);
		var restored = new HamonBubbleEntity(ModEntityTypes.HAMON_BUBBLE.get(), helper.getLevel());
		restored.load(bubble.saveWithoutId(new CompoundTag()));
		near(helper, restored.getBbWidth(), bubble.getBbWidth(), "Saved bubble width");
		near(helper, restored.getFxScale(), 0.5, "Saved FX");
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void approachTracksTheSameTargetAcrossGrowth(GameTestHelper helper) {
		Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 1);
		Pig target = helper.spawnWithNoFreeWill(EntityType.PIG, 3, 2, 3);
		try {
			for (double scale : new double[] {0.15, 0.5, 4}) {
				cow.getAttribute(Attributes.SCALE).setBaseValue(scale);
				StandCombatControl.engage(cow, target, false, true);
				MoveDirective move = (MoveDirective) MobControl.current(cow, ControlSlot.MOVE);
				helper.assertTrue(move != null && move.entity() == target, "Missing Stand approach");
				double reach = Math.clamp(Math.pow(scale, 0.75), 0.3, 2.5);
				near(helper, move.near(), Math.clamp(2 * reach, 0.65, 5), "Approach stop");
				near(helper, move.far(), Math.clamp(2.5 * reach, 0.65, 5), "Resume approach");
			}
		}
		finally {
			StandCombatControl.disengage(cow);
			target.discard();
			cow.discard();
		}
		helper.succeed();
	}

	private static void near(GameTestHelper helper, double actual, double expected, String label) {
		helper.assertTrue(Math.abs(actual - expected) < 0.0001, label + " expected " + expected + ", got " + actual);
	}
}
