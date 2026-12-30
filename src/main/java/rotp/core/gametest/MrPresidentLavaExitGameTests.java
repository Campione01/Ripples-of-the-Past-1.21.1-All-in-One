package rotp.core.gametest;

import java.util.HashMap;
import java.util.Map;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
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
public final class MrPresidentLavaExitGameTests {
	private MrPresidentLavaExitGameTests() {}

	@GameTest(template = "empty", batch = "room_guest_lava_exit")
	public static void emptyRoomReturnsTheGuestBelowTheLava(GameTestHelper helper) {
		emptyRoom(helper, false);
	}

	@GameTest(template = "empty", batch = "room_guest_swimming_exit")
	public static void emptyRoomKeepsAGuestWithTheSwimmingOwnerAboveACave(GameTestHelper helper) {
		emptyRoom(helper, true);
	}

	private static void emptyRoom(GameTestHelper helper, boolean swimming) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		var owner = scene.player(2.5, 2, 2.5);
		var guest = scene.player(2.5, 2, 4.5);
		guest.setGameMode(GameType.SURVIVAL);
		if (!swimming) owner.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 200));
		StandPower power = PowerClass.STAND.attachGet(owner);
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.MR_PRESIDENT.get())).status()
				== StandPowerTransitions.Status.APPLIED, "Could not give Mr. President");
		BlockPos at = new ChunkPos(owner.blockPosition()).getBlockAt(8, owner.getBlockY() + 16, 8);
		owner.moveTo(Vec3.atBottomCenterOf(at));
		guest.moveTo(Vec3.atBottomCenterOf(at.south(2)));
		float health = guest.getHealth();
		Map<BlockPos, BlockState> before = new HashMap<>();
		scene.afterTest(() -> before.forEach(scene.level::setBlockAndUpdate));
		try (var room = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), guest.getUUID(), 15)) {
			helper.assertTrue(MrPresidentPlayerRooms.kidnap(owner, guest) && guest.level() == room.level,
					"The guest did not enter the room");
			int depth = swimming ? 5 : 1;
			BlockState fluid = swimming ? Blocks.WATER.defaultBlockState()
					: Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL, 6);
			for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, -depth, -3), at.offset(3, 0, 3))) {
				before.put(pos.immutable(), scene.level.getBlockState(pos));
				scene.level.setBlock(pos, pos.getY() == at.getY() - depth ? Blocks.STONE.defaultBlockState() : fluid, 2);
			}
			if (swimming) {
				owner.setSwimming(true);
				owner.setPose(Pose.SWIMMING);
			}
			BlockPos floor = at.below(depth + 5);
			before.put(floor, scene.level.getBlockState(floor));
			scene.level.setBlock(floor, Blocks.STONE.defaultBlockState(), 2);
			power.getAbility(StandInitMrPresident.EMPTY_ROOM).onClick(scene.level, owner, new FriendlyByteBuf(Unpooled.EMPTY_BUFFER));
			helper.assertTrue(guest.level() == scene.level && guest.blockPosition().equals(swimming ? at : floor.above())
					&& guest.getHealth() == health && !guest.isOnFire() && scene.level.containsAnyLiquid(guest.getBoundingBox()) == swimming
					&& scene.level.noBlockCollision(guest, guest.getBoundingBox()), "Guest returned to " + guest.position());
		}
		helper.succeed();
	}
}
