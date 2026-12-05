package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * UC-D24: Mandom's rewind made a Hierophant Green that had been put away again from the saved data it took of it, and
 * the tracker threw as it paired the copy with a player: a Stand's spawn data begins with the id of its Stand, which a
 * Stand made from saved data does not have. The rewind failed as a whole and its blocks stayed as they were.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandSavedDataCopyGameTests {
	private StandSavedDataCopyGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aStandMadeFromSavedDataReachesNoClientAndLeaves(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		List<Entity> made = new ArrayList<>();
		helper.testInfo.addListener(new GameTestListener() {
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { discard(made); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { discard(made); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { discard(made); }
		});
		Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "saved-stand-user"));
		RecordingConnection connection = new RecordingConnection(user);
		user.moveTo(origin.x, origin.y, origin.z, 0, 0);
		user.setNoGravity(true);
		helper.assertTrue(level.addFreshEntity(user), "Fixture: the Stand user was not added");
		made.add(user);
		GameTestChunkSending.markSentAround(user);
		StandPower power = PowerClass.STAND.attachGet(user);
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("hierophant_green"));
		helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "Fixture: Hierophant Green was not given");
		helper.assertTrue(type.summon(user, power), "Fixture: Hierophant Green was not called out");
		StandEntity out = power.getSummonedStandEntity();
		helper.assertTrue(out != null, "Fixture: no Stand entity is out");
		made.add(out);
		GameTestChunkSending.assertTracks(helper, user, out, "the Stand it called out");

		// what Mandom's rewind keeps of a living entity: its saved data and its type id
		CompoundTag saved = out.saveWithoutId(new CompoundTag());
		saved.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(out.getType()).toString());
		type.forceUnsummon(user, power);
		helper.assertTrue(out.isRemoved() && !power.isSummoned(), "Fixture: the Stand was put away");
		connection.added.clear();

		Entity copy = EntityType.loadEntityRecursive(saved, level, entity -> entity);
		helper.assertTrue(copy instanceof StandEntity, "Fixture: the saved data made no Stand: " + copy);
		made.add(copy);
		boolean added;
		try {
			added = level.addFreshEntity(copy);
		}
		catch (RuntimeException exception) {
			throw new GameTestAssertException("Adding a Stand made from saved data threw as the tracker paired it with a player: "
					+ exception);
		}
		helper.assertTrue(added, "the add goes through, so a rewind that makes the Stand again goes on");
		helper.assertTrue(!GameTestChunkSending.tracks(user, copy) && !connection.added.contains(copy.getId()),
				"no client is told of a Stand made from saved data: " + connection.added);

		helper.runAfterDelay(2, () -> {
			helper.assertTrue(copy.isRemoved() && level.getEntity(copy.getUUID()) == null,
					"a Stand made from saved data leaves its level on its first tick");
			helper.assertTrue(power.getSummonedStandEntity() != copy, "the copy never became its user's Stand");
			helper.assertTrue(!connection.added.contains(copy.getId()), "no client was told of it later: " + connection.added);
			helper.succeed();
		});
	}

	private static void discard(List<Entity> entities) {
		for (Entity entity : entities) {
			if (!entity.isRemoved()) {
				entity.discard();
			}
		}
	}

	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		final List<Integer> added = new ArrayList<>();

		RecordingConnection(FakePlayer player) {
			super(player.getServer(), player.connection.getConnection(), player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		@Override
		public void send(Packet<?> packet) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::send);
			}
			else if (packet instanceof ClientboundAddEntityPacket add) {
				added.add(add.getId());
			}
		}

		@Override
		public void send(Packet<?> packet, PacketSendListener listener) {
			send(packet);
		}
	}
}
