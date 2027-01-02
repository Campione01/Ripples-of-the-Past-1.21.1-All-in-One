package rotp.core.gametest;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.StandInitMrPresident;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.MrPresidentPlayerRooms;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MrPresidentGuestLandingGameTests {
	private MrPresidentGuestLandingGameTests() {}

	@GameTest(template = "empty", batch = "room_guest_landing")
	public static void emptyRoomSharesTheOnlyDryBlock(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		var owner = scene.player(2.5, 2, 2.5);
		StandPower power = PowerClass.STAND.attachGet(owner);
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.MR_PRESIDENT.get())).status()
				== StandPowerTransitions.Status.APPLIED, "Could not give Mr. President");
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 4));
		float health = pig.getHealth();
		try (var room = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), pig.getUUID(), 14)) {
			helper.assertTrue(MrPresidentPlayerRooms.kidnap(owner, pig) && room.level.getEntity(pig.getUUID()) instanceof Pig,
					"The guest did not enter the room");
			BlockPos at = owner.blockPosition();
			for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 0, 3))) {
				scene.level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 2);
				if (!pos.equals(at)) scene.level.setBlock(pos, Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL, 6), 2);
			}
			power.getAbility(StandInitMrPresident.EMPTY_ROOM).onClick(scene.level, owner, new FriendlyByteBuf(Unpooled.EMPTY_BUFFER));
			helper.assertTrue(scene.level.getEntity(pig.getUUID()) instanceof Pig guest && guest.blockPosition().equals(at)
					&& guest.getHealth() == health && !guest.isOnFire() && !scene.level.containsAnyLiquid(guest.getBoundingBox())
					&& scene.level.noBlockCollision(guest, guest.getBoundingBox()), "The guest missed the only dry floor");
		}
		helper.succeed();
	}
}
