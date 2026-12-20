package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.function.Function;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.PacketsRegister.PacketCodecHandler;
import rotp.core.PacketsRegister.PacketHandler;
import rotp.core.PacketsRegister.PacketOGHandler;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAimTargetPacket;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_externalcontainer.ModdedContainerClickType;
import rotp.core.subsystems.entity_externalcontainer.PlayerExternalContainers;
import rotp.core.subsystems.entity_externalcontainer._stand.StandHandsContainerMenu;
import rotp.core.subsystems.entity_externalcontainer._stand.input.ClStandItemInputPacket;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput;
import rotp.core.subsystems.entity_externalcontainer.packet.ClExtendedContainerClickPacket;
import rotp.core.subsystems.entity_puppetcontrol.client.stand.ClStandManualMovementPacket;
import rotp.core.subsystems.entity_useitem.ClStandClickPacket;
import rotp.core.subsystems.entity_useitem.HitResultSync;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AbsoluteStopInputGameTests {
	private AbsoluteStopInputGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopRejectsStandControlPackets(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			StandEntity stand = scene.stand;
			StandEntityManualControlToggle.on(helper.getLevel(), stand);
			helper.assertTrue(stand.isManuallyControlled() && stand.canMoveManually(), "Manual control did not start");
			stand.setDeltaMovement(0.1, 0, 0);
			scene.stop();
			Vec3 at = stand.position();
			Vec3 motion = stand.getDeltaMovement();
			float yaw = stand.getYRot();
			ClStandManualMovementPacket move = new ClStandManualMovementPacket(at.x + 0.25, at.y, at.z, 17, 53, true);
			scene.send(move, ClStandManualMovementPacket.Handler::new);
			helper.assertTrue(stand.position().equals(at) && stand.getYRot() == yaw && stand.getDeltaMovement().equals(motion),
					"A manual movement packet moved, turned or reset the held Stand");

			ActionTarget target = new ActionTarget(scene.user.blockPosition().above(), Direction.UP);
			for (var type : ClAimTargetPacket.PacketType.values()) {
				scene.send(new ClAimTargetPacket(target, type), ClAimTargetPacket.Handler::new);
			}
			helper.assertTrue(!LivingComponentAction.getAimTarget(scene.user).equals(target)
					&& !LivingComponentAction.getAimTarget(stand).equals(target), "A held actor accepted a new aim");
			for (var command : new ClNoParamsPacket.PacketType[] {
					ClNoParamsPacket.PacketType.STAND_CANCEL_ACTION, ClNoParamsPacket.PacketType.SUMMON_STAND }) {
				scene.send(ClNoParamsPacket.of(command), ClNoParamsPacket.Handler::new);
				helper.assertTrue(!stand.isBeingRetracted() && stand.getCurStandAction() == null,
						"A held user recalled his Stand with " + command);
			}

			scene.resume();
			scene.send(move, ClStandManualMovementPacket.Handler::new);
			helper.assertTrue(stand.getYRot() == move.yRot(), "Manual control did not resume");
			scene.send(new ClAimTargetPacket(target, ClAimTargetPacket.PacketType.STAND), ClAimTargetPacket.Handler::new);
			helper.assertTrue(LivingComponentAction.getAimTarget(stand).equals(target), "Stand aim did not resume");
			scene.send(ClNoParamsPacket.of(ClNoParamsPacket.PacketType.STAND_CANCEL_ACTION), ClNoParamsPacket.Handler::new);
			helper.assertTrue(ClStandClickPacket.isUnsummoning(stand), "The same command did not recall the released Stand");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopRejectsStandItemPackets(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			StandEntity stand = scene.stand;
			stand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
			stand.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW));
			ClStandItemInputPacket swap = ClStandItemInputPacket.packet(StandItemInput.Action.SWAP_HANDS);
			ClStandClickPacket draw = new ClStandClickPacket(new HitResultSync(null), 1L, InteractionHand.MAIN_HAND);
			var input = scene.user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			var containers = PlayerExternalContainers.get(scene.user);
			int id = containers.openMenu(StandHandsContainerMenu.createServerSide(stand), null).orElseThrow();
			try {
				var menu = containers.getContainer(id);
				var take = new ClExtendedContainerClickPacket(id, true, menu.getStateId(), 0, 0,
						ModdedContainerClickType.PICKUP, ItemStack.EMPTY, new Int2ObjectOpenHashMap<>());
				scene.stop();
				scene.send(swap, ClStandItemInputPacket.Handler::new);
				helper.assertTrue(stand.getMainHandItem().is(Items.BOW), "The held Stand swapped hands");
				scene.send(take, ClExtendedContainerClickPacket.Handler::new);
				helper.assertTrue(menu.getCarried().isEmpty() && stand.getMainHandItem().is(Items.BOW),
						"The held user took the bow through the Stand hands menu");
				scene.send(draw, ClStandClickPacket.Handler::new);
				helper.assertTrue(!stand.isUsingItem() && !input.heldKeys.containsKey(InputKeyId.STAND_ITEM_RMB),
						"A direct right click started drawing a held Stand's bow");
				scene.resume();
				scene.send(swap, ClStandItemInputPacket.Handler::new);
				helper.assertTrue(stand.getOffhandItem().is(Items.BOW), "Stand item control did not resume");
				scene.send(swap, ClStandItemInputPacket.Handler::new);
				scene.send(draw, ClStandClickPacket.Handler::new);
				helper.assertTrue(stand.isUsingItem() && input.heldKeys.containsKey(InputKeyId.STAND_ITEM_RMB),
						"The denied click consumed the next valid press generation");
			}
			finally {
				containers.closeMenu(id);
			}
		}
		helper.succeed();
	}

	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final FakePlayer user;
		final StandEntity stand;
		final TimeStopState state;
		final ArmorStand owner;
		final IPayloadContext context;

		Scene(GameTestHelper helper) {
			this.helper = helper;
			var level = helper.getLevel();
			state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
			Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			// The off-level owner never interrupts a neighbouring test's stop.
			owner = new ArmorStand(level, at.x, at.y, at.z);
			user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "HeldStand"));
			context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
					new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
						if (method.getName().equals("player")) return user;
						throw new UnsupportedOperationException(method.getName());
					});
			user.setPos(at);
			helper.assertTrue(level.addFreshEntity(user), "Could not add the user");
			try {
				StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
				StandPower power = PowerClass.STAND.attachGet(user);
				helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED && type.summon(user, power), "Could not summon Star Platinum");
				stand = power.getSummonedStandEntity();
				stand.setPos(at);
				stand.summonLockTicks = 0;
				stand.gradualSummonWeaknessTicks = 0;
			}
			catch (RuntimeException | AssertionError e) {
				GameTestPlayers.discardAfterFailedSetup(user);
				throw e;
			}
		}

		void stop() {
			var stop = new TimeStopState.Instance(owner.getId(), 40, 40, user.chunkPosition(), 1, owner.getId(),
					"absolute_input_gametest").withAbsolute(true);
			helper.assertTrue(state.tryPutInstance(stop) && state.shouldFreeze(user) && state.shouldFreeze(stand),
					"The absolute stop did not hold both actors");
		}

		void resume() {
			state.endAbsoluteStopForDepartingOwner(owner);
			helper.assertTrue(state.getInstance(owner.getId()).isEmpty(), "The absolute stop outlived its owner");
		}

		// Each handler constructor writes the packet's static type. Restore the registered instance even on failure.
		// The packet goes through the wire codec first, as a dedicated server reads it.
		<T extends CustomPacketPayload> void send(T packet, Function<ResourceLocation, PacketHandler<T>> handler) {
			try {
				Field field = packet.getClass().getDeclaredField("type");
				field.setAccessible(true);
				var registered = packet.type();
				try {
					PacketHandler<T> receiver = handler.apply(registered.id());
					RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
					T read;
					try {
						if (receiver instanceof PacketOGHandler<T> og) {
							og.encode(packet, wire);
							read = og.decode(wire);
						}
						else {
							var codec = ((PacketCodecHandler<T>) receiver).reader();
							codec.encode(wire, packet);
							read = codec.decode(wire);
						}
					}
					finally {
						wire.release();
					}
					receiver.handle(read, context);
				}
				finally {
					field.set(null, registered);
				}
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Could not restore the packet type", e);
			}
		}

		@Override
		public void close() {
			try {
				resume();
			}
			finally {
				if (stand.isUsingItem()) stand.stopUsingItem();
				if (stand.isManuallyControlled()) StandEntityManualControlToggle.off(helper.getLevel(), stand, false);
				stand.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				stand.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
				GameTestPlayers.discardAfterFailedSetup(user);
				owner.discard();
			}
		}
	}
}
