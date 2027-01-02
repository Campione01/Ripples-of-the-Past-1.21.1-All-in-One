package rotp.core.gametest;

import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.mrpresident.MrPresidentPlayerRooms;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MrPresidentExitLandingGameTests {
	private MrPresidentExitLandingGameTests() {}

	@GameTest(template = "empty", batch = "room_exit_landing")
	public static void leaveRoomStepsBesideASealedEntrance(GameTestHelper helper) {
		leaveThroughShell(helper, false);
	}

	@GameTest(template = "empty", batch = "room_swimming_exit")
	public static void leaveRoomKeepsASwimmingShellBesideTheShore(GameTestHelper helper) {
		leaveThroughShell(helper, true);
	}

	private static void leaveThroughShell(GameTestHelper helper, boolean swimming) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		var guest = scene.player(1.5, 2, 2.5);
		var turtle = new CocoJumboTurtleEntity(scene.level);
		turtle.setPos(guest.position().add(1, 0, 0));
		var entrance = turtle.position();
		float health = guest.getHealth();
		try (var room = MrPresidentRoomFixture.reserved(helper, turtle.getUUID(), UUID.randomUUID(), 15)) {
			try {
				helper.assertTrue(scene.level.addFreshEntity(turtle), "Missing turtle");
				room.rooms.rememberTurtlePosition(turtle);
				helper.assertTrue(room.rooms.enterRoom(guest, turtle.getUUID()) && guest.level() == room.level, "Room entry failed");
				if (swimming) {
					scene.level.setBlockAndUpdate(turtle.blockPosition(), Blocks.WATER.defaultBlockState());
					scene.level.setBlockAndUpdate(turtle.blockPosition().above(), Blocks.WATER.defaultBlockState());
				}
				else {
					scene.level.setBlockAndUpdate(turtle.blockPosition().above(), Blocks.STONE.defaultBlockState());
				}
				helper.assertTrue(MrPresidentPlayerRooms.leaveRoom(guest) && guest.level() == scene.level
						&& scene.level.noBlockCollision(guest, guest.getBoundingBox()) && guest.getHealth() == health,
						"Did not leave the room unharmed at " + guest.position());
				if (swimming) {
					helper.assertTrue(guest.getX() == entrance.x && guest.getZ() == entrance.z && guest.getY() == turtle.getY(1.0D)
							&& scene.level.containsAnyLiquid(guest.getBoundingBox()), "Missed the swimming shell at " + guest.position());
				}
				else {
					helper.assertTrue(guest.position().distanceToSqr(entrance) == 1 && guest.getY() == entrance.y,
							"Did not step beside the covered shell at " + guest.position());
				}
			}
			finally {
				if (guest.level() == room.level) guest.teleportTo(scene.level, entrance.x + 1, entrance.y, entrance.z, 0, 0);
				turtle.discard();
			}
		}
		helper.succeed();
	}
}
