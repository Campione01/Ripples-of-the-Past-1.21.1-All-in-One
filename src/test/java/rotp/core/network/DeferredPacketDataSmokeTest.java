package rotp.core.network;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import rotp.core.PacketsRegister.PacketOGHandler;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.s2c.TrAbilityUsePacket;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.util.functions_network.NetworkUtil;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.network.connection.ConnectionType;

public final class DeferredPacketDataSmokeTest {
	private DeferredPacketDataSmokeTest() {}

	public static void run() {
		testIndependentByteCopyAndLocalRelease();
		testSemanticByteBounds();
		testPressKeepsWhatItsAbilityAdded();
		testDeferredSourceContracts();
	}

	private static void testPressKeepsWhatItsAbilityAdded() {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		ResourceLocation id = ResourceLocation.fromNamespaceAndPath("rotp_test", "press");
		checkEncodesTheSameTwice(new ClAbilityInputPacket.Handler(id), ClAbilityInputPacket.keyPress(
				(short) 4, 1L, null, new CountsItsQuestions(), InputEventType.PRESS_CLICK, 0));
		checkEncodesTheSameTwice(new TrAbilityUsePacket.Handler(id), TrAbilityUsePacket.keyPress(
				7, (short) 4, 1L, new CountsItsQuestions(), InputMethod.CLICK, 0, null));
	}

	private static final class CountsItsQuestions extends Ability {
		private int asked;

		CountsItsQuestions() {
			super(null, new AbilityId(null, null, "rotp_test:counts_its_questions"));
		}

		@Override
		public void writeExtraInput(FriendlyByteBuf serverboundBuf, LivingEntity user, boolean isClientPlayer) {
			serverboundBuf.writeVarInt(++asked);
		}
	}

	// the connection encodes a packet once to measure it, and then once more: that one goes out
	private static <T extends CustomPacketPayload> void checkEncodesTheSameTwice(PacketOGHandler<T> handler, T packet) {
		RegistryFriendlyByteBuf measured = new RegistryFriendlyByteBuf(
				Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
		RegistryFriendlyByteBuf sent = new RegistryFriendlyByteBuf(
				Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
		try {
			handler.encode(packet, measured);
			handler.encode(packet, sent);
			check(sent.equals(measured) && sent.getByte(sent.writerIndex() - 1) == 1,
					"a press must go out with what its ability added as it was made: " + packet.getClass().getSimpleName());
		}
		finally {
			measured.release();
			sent.release();
		}
	}

	private static void testSemanticByteBounds() {
		testBoundedCopy(
				NetworkPayloadValidation.MAX_ABILITY_EXTRA_BYTES,
				"ability extra input");
		testBoundedCopy(
				NetworkPayloadValidation.MAX_ENTITY_ACTION_BYTES,
				"entity action");
		testOutboundBound(
				NetworkPayloadValidation.MAX_ABILITY_EXTRA_BYTES,
				"ability extra input");
		testOutboundBound(
				NetworkPayloadValidation.MAX_ENTITY_ACTION_BYTES,
				"entity action");
	}

	private static void testOutboundBound(int maxBytes, String description) {
		check(NetworkPayloadValidation.requireOutboundByteLength(
				maxBytes, maxBytes, description) == maxBytes,
				"the exact outbound semantic byte limit must be accepted");
		expectThrows(IllegalArgumentException.class,
				() -> NetworkPayloadValidation.requireOutboundByteLength(
						maxBytes + 1, maxBytes, description),
				"oversized outbound semantic bytes must fail before copying");
	}

	private static void testBoundedCopy(int maxBytes, String description) {
		FriendlyByteBuf exact = new FriendlyByteBuf(
				Unpooled.buffer(maxBytes));
		try {
			exact.writeZero(maxBytes);
			byte[] copied = NetworkUtil.extraPacketDataBytes(
					exact, maxBytes, description);
			check(copied.length == maxBytes && exact.readableBytes() == 0,
					"exact semantic byte limit must be copied and consumed");
		}
		finally {
			exact.release();
		}

		FriendlyByteBuf oversized = new FriendlyByteBuf(
				Unpooled.buffer(maxBytes + 1));
		try {
			oversized.writeZero(maxBytes + 1);
			expectThrows(DecoderException.class,
					() -> NetworkUtil.extraPacketDataBytes(
							oversized, maxBytes, description),
					"oversized deferred bytes must fail before allocation");
			check(oversized.readableBytes() == maxBytes + 1,
					"oversized deferred input must fail before consuming bytes");
		}
		finally {
			oversized.release();
		}
	}

	private static void testIndependentByteCopyAndLocalRelease() {
		FriendlyByteBuf decoderBuffer = new FriendlyByteBuf(Unpooled.buffer());
		decoderBuffer.writeBytes(new byte[] {3, 1, 4, 1, 5});
		byte[] deferred = NetworkUtil.extraPacketDataBytes(decoderBuffer);
		check(decoderBuffer.readableBytes() == 0,
				"deferred byte copy must consume the decoder remainder");
		decoderBuffer.release();
		check(decoderBuffer.refCnt() == 0,
				"decoder buffer must be independently releasable");
		check(Arrays.equals(deferred, new byte[] {3, 1, 4, 1, 5}),
				"deferred bytes must survive decoder-buffer release");

		FriendlyByteBuf local = new FriendlyByteBuf(
				Unpooled.wrappedBuffer(deferred));
		try {
			check(local.readByte() == 3 && local.readableBytes() == 4,
					"temporary deferred-data buffer must remain readable");
		}
		finally {
			local.release();
		}
		check(local.refCnt() == 0,
				"temporary deferred-data buffer must be released locally");
	}

	private static void testDeferredSourceContracts() {
		String clientInput = read(
				"src/main/java/rotp/core/network/c2s/ClAbilityInputPacket.java");
		String replay = read(
				"src/main/java/rotp/core/network/s2c/TrAbilityUsePacket.java");
		String actionQueue = read(
				"src/main/java/rotp/core/powersystem/entityaction/netcode/ClientEntityActionSyncQueue.java");
		String inputBuffer = read(
				"src/main/java/rotp/core/powersystem/ability/input/ActionInputBuffer.java");
		String inputHandler = read(
				"src/main/java/rotp/core/client/input/InputHandler.java");

		check(clientInput.contains("private final byte[] extraData")
				&& replay.contains("private final byte[] extraData"),
				"cross-thread ability payload state must be immutable byte arrays");
		check(!clientInput.contains("FriendlyByteBuf extraData")
				&& !replay.contains("RegistryFriendlyByteBuf extraData"),
				"ability packet instances must not own reference-counted buffers");
		check(clientInput.contains("extraInput.release()")
				&& replay.contains("extraInput.release()")
				&& inputBuffer.contains("replayInput.release()"),
				"all temporary ability input buffers must release in local scope");
		check(actionQueue.contains("PendingAction extends Pending<byte[]>")
				&& actionQueue.contains("actionData.clone()")
				&& actionQueue.contains("input.release()"),
				"queued action payloads must be copied bytes with local decode release");
		check(clientInput.contains("MAX_ABILITY_EXTRA_BYTES")
				&& replay.contains("MAX_ABILITY_EXTRA_BYTES")
				&& inputHandler.contains("MAX_ABILITY_EXTRA_BYTES")
				&& actionQueue.contains("MAX_ENTITY_ACTION_BYTES"),
				"ability and action deferred payloads must use semantic byte limits");
		int replayTry = inputBuffer.indexOf("try {");
		int replayAllocation = inputBuffer.indexOf(
				"replayInput = new FriendlyByteBuf", replayTry);
		int replayUse = inputBuffer.indexOf(
				"ability.onKeyPress(", replayAllocation);
		int replayClear = inputBuffer.indexOf(
				"clearFailedBufferedInput", replayUse);
		int replayRelease = inputBuffer.indexOf(
				"replayInput.release()", replayClear);
		check(replayTry >= 0 && replayAllocation > replayTry
				&& replayUse > replayAllocation && replayClear > replayUse
				&& replayRelease > replayClear,
				"buffer replay allocation, population, use, cleanup, and release must share one scope");
	}

	private static void expectThrows(
			Class<? extends Throwable> expected,
			Runnable action,
			String message) {
		try {
			action.run();
		}
		catch (Throwable actual) {
			if (expected.isInstance(actual)) {
				return;
			}
			throw new AssertionError(message, actual);
		}
		throw new AssertionError(message);
	}

	private static String read(String path) {
		try {
			return Files.readString(Path.of(path));
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + path, error);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
