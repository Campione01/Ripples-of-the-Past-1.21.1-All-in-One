package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.core.JojoMod;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ZeroingApiGameTests {
	@GameTest(template = "empty")
	public static void c7ZeroingAbilityRegistrationMatchesBothKeys(GameTestHelper helper) {
		ResourceLocation stand = ResourceLocation.fromNamespaceAndPath("c7_zeroing_test", "stand");
		ResourceLocation otherStand = ResourceLocation.fromNamespaceAndPath("c7_zeroing_other_test", "stand");
		String ability = "return_to_zero";
		String otherAbility = "mark_return_point";
		String secondAbility = "other_zeroing_ability";
		helper.assertTrue(!ZeroingAbilities.isRegistered(stand, ability), "fixture ability started registered");
		try {
			ZeroingAbilities.register(stand, ability);
			ZeroingAbilities.register(otherStand, otherAbility);
			ZeroingAbilities.register(stand, secondAbility);
			helper.assertTrue(ZeroingAbilities.isRegistered(stand, ability), "registered zeroing ability was not found");
			helper.assertTrue(ZeroingAbilities.isRegistered(stand, secondAbility), "second ability on the same Stand was not found");
			helper.assertTrue(ZeroingAbilities.isRegistered(otherStand, otherAbility), "second pair was not found");
			helper.assertTrue(!ZeroingAbilities.isRegistered(otherStand, ability), "ability name matched across Stand IDs");
			helper.assertTrue(!ZeroingAbilities.isRegistered(stand, otherAbility), "Stand ID matched another ability");
			helper.assertTrue(!ZeroingAbilities.isRegistered(stand, "RETURN_TO_ZERO"), "ability name case was folded");
			helper.assertTrue(ZeroingAbilities.unregister(stand, ability), "registered pair could not be removed");
			helper.assertTrue(!ZeroingAbilities.isRegistered(stand, ability), "removed pair remained registered");
			helper.assertTrue(ZeroingAbilities.isRegistered(stand, secondAbility), "removal also removed another ability");
			helper.assertTrue(ZeroingAbilities.isRegistered(otherStand, otherAbility), "removal also removed another pair");
		}
		finally {
			ZeroingAbilities.unregister(stand, ability);
			ZeroingAbilities.unregister(stand, secondAbility);
			ZeroingAbilities.unregister(otherStand, otherAbility);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void c7ZeroingEventDeliversExactMarkAndTrigger(GameTestHelper helper) {
		LivingEntity user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		ServerLevel level = helper.getLevel();
		BlockPos origin = helper.absolutePos(new BlockPos(32, 0, 32));
		AABB manualMark = new AABB(origin.getX(), level.getMinBuildHeight(), origin.getZ(),
				origin.getX() + 16, level.getMaxBuildHeight(), origin.getZ() + 16);
		AABB automaticMark = manualMark.move(16, 0, 0);
		List<ZeroingEvent> received = new ArrayList<>();
		Consumer<ZeroingEvent> listener = received::add;

		NeoForge.EVENT_BUS.addListener(ZeroingEvent.class, listener);
		try {
			ZeroingEvent.post(user, level, manualMark, false);
			ZeroingEvent.post(user, level, automaticMark, true);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(listener);
			user.discard();
		}

		helper.assertTrue(received.size() == 2, "expected one event per zeroing");
		ZeroingEvent manual = received.get(0);
		ZeroingEvent automatic = received.get(1);
		helper.assertTrue(manual.getUser() == user && automatic.getUser() == user, "listener received the wrong user");
		helper.assertTrue(manual.getLevel() == level && automatic.getLevel() == level, "listener received the wrong level");
		helper.assertTrue(manualMark.equals(manual.getRegion()) && automaticMark.equals(automatic.getRegion()),
				"listener did not receive the marks' rewind bounds");
		helper.assertTrue(!manual.isAutomatic(), "manual zeroing was reported as automatic");
		helper.assertTrue(automatic.isAutomatic(), "automatic zeroing was reported as manual");
		helper.assertTrue(!ICancellableEvent.class.isInstance(manual), "a completed zeroing event was cancellable");
		helper.succeed();
	}
}
