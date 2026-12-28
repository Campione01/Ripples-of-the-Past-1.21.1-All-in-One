package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.objectweb.asm.Type;

import io.netty.buffer.Unpooled;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistration;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.language.ModFileScanData;

/**
 * A dedicated server cannot load client classes. Reading an enum from a packet reflects on the enum's public methods
 * (getEnumConstants), so one client type in a common enum's signature kicks every player who sends it (R775 live
 * re-check RC-B-20: clslotclick). Single player and handler-level tests never decode, so this runs the real reads.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DedicatedDistReflectionGameTests {
	private static final String PAYLOAD = "net.minecraft.network.protocol.common.custom.CustomPacketPayload";
	private static final String PACKET_HANDLER = "rotp.core.PacketsRegister$PacketHandler";
	private static final String ABILITY = "rotp.core.powersystem.ability.Ability";
	private static final String STAND_TYPE = "rotp.core.powersystem.standpower.type.StandType";
	private static final String[] CLIENT_PACKAGES = { "net/minecraft/client/", "com/mojang/blaze3d/", "com/mojang/realmsclient/" };

	private DedicatedDistReflectionGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void serverboundPayloadsDecodeOnTheDedicatedServer(GameTestHelper helper) {
		helper.assertTrue(FMLEnvironment.dist == Dist.DEDICATED_SERVER, "Not a dedicated server: " + FMLEnvironment.dist);
		Set<String> namespaces = ownNamespaces();
		Map<ResourceLocation, PayloadRegistration<?>> play = registrations().get(ConnectionProtocol.PLAY);
		helper.assertTrue(play != null, "NetworkRegistry has no play registrations");
		List<String> failures = new ArrayList<>();
		int decoded = 0;
		for (Map.Entry<ResourceLocation, PayloadRegistration<?>> entry : play.entrySet()) {
			PayloadRegistration<?> registration = entry.getValue();
			if (!namespaces.contains(entry.getKey().getNamespace())
					|| registration.flow().map(flow -> flow != PacketFlow.SERVERBOUND).orElse(false)) {
				continue;
			}
			decoded++;
			RegistryFriendlyByteBuf zeros = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(new byte[8192]),
					helper.getLevel().registryAccess());
			try {
				registration.codec().decode(zeros);
			}
			catch (Throwable thrown) {
				if (isDistFailure(thrown)) {
					failures.add(entry.getKey() + ": " + rootMessage(thrown));
				}
			}
			finally {
				zeros.release();
			}
		}
		helper.assertTrue(decoded > 0, "No serverbound payload of " + namespaces + " was found");
		helper.assertTrue(failures.isEmpty(), failures.size() + " serverbound payloads load a client class when the"
				+ " dedicated server decodes them: " + failures);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void modEnumsAndPacketClassesReflectOnTheDedicatedServer(GameTestHelper helper) {
		assertReflect(helper, "enums or packet classes", true, Set.of(PAYLOAD, PACKET_HANDLER));
		helper.succeed();
	}

	/** Every mod's Stand and ability extends these two: with a client type in a signature none of them can be reflected on. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void abilitiesAndStandTypesReflectOnTheDedicatedServer(GameTestHelper helper) {
		assertReflect(helper, "abilities or Stand types", false, Set.of(ABILITY, STAND_TYPE));
		helper.succeed();
	}

	private static void assertReflect(GameTestHelper helper, String what, boolean enums, Set<String> roots) {
		helper.assertTrue(FMLEnvironment.dist == Dist.DEDICATED_SERVER, "Not a dedicated server: " + FMLEnvironment.dist);
		Set<String> namespaces = ownNamespaces();
		Map<String, ModFileScanData.ClassData> classes = new HashMap<>();
		for (ModFileScanData scan : ModList.get().getAllScanData()) {
			if (scan.getIModInfoData().stream().flatMap(file -> file.getMods().stream())
					.anyMatch(mod -> namespaces.contains(mod.getModId()))) {
				for (ModFileScanData.ClassData data : scan.getClasses()) {
					classes.put(data.clazz().getClassName(), data);
				}
			}
		}
		ClassLoader loader = DedicatedDistReflectionGameTests.class.getClassLoader();
		List<String> failures = new ArrayList<>();
		int checked = 0;
		for (ModFileScanData.ClassData data : classes.values()) {
			String name = data.clazz().getClassName();
			boolean isEnum = enums && data.parent() != null && data.parent().getClassName().equals("java.lang.Enum");
			if (inClientPackage(name) || !isEnum && !descendsFrom(name, roots, classes, new HashSet<>())) {
				continue;
			}
			Class<?> type;
			try {
				type = Class.forName(name, false, loader);
			}
			catch (Throwable thrown) {
				// A class marked client-only fails on its own name; anything else that keeps it from loading counts.
				if (isDistFailure(thrown) && !rootMessage(thrown).contains(" " + name.replace('.', '/') + " ")) {
					failures.add(name + " (loading): " + rootMessage(thrown));
				}
				continue;
			}
			checked++;
			try {
				type.getDeclaredMethods();
				type.getDeclaredFields();
				if (isEnum) {
					type.getEnumConstants();
				}
			}
			catch (Throwable thrown) {
				if (isDistFailure(thrown)) {
					failures.add(name + ": " + rootMessage(thrown));
				}
			}
		}
		helper.assertTrue(checked > 0, "None of the " + what + " of " + namespaces + " was found in the scan data");
		helper.assertTrue(failures.isEmpty(), failures.size() + " common " + what + " name a client class"
				+ " in a signature the dedicated server reflects on: " + failures);
	}

	/** jojo_ripples and every loaded mod that depends on it. */
	private static Set<String> ownNamespaces() {
		Set<String> namespaces = new HashSet<>();
		for (IModFileInfo file : ModList.get().getModFiles()) {
			for (IModInfo mod : file.getMods()) {
				if (mod.getModId().equals(JojoMod.MOD_ID)
						|| mod.getDependencies().stream().anyMatch(dependency -> dependency.getModId().equals(JojoMod.MOD_ID))) {
					namespaces.add(mod.getModId());
				}
			}
		}
		return namespaces;
	}

	@SuppressWarnings("unchecked")
	private static Map<ConnectionProtocol, Map<ResourceLocation, PayloadRegistration<?>>> registrations() {
		try {
			Field field = NetworkRegistry.class.getDeclaredField("PAYLOAD_REGISTRATIONS");
			field.setAccessible(true);
			return (Map<ConnectionProtocol, Map<ResourceLocation, PayloadRegistration<?>>>) field.get(null);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("NetworkRegistry.PAYLOAD_REGISTRATIONS is not reachable", e);
		}
	}

	private static boolean descendsFrom(String name, Set<String> roots, Map<String, ModFileScanData.ClassData> classes,
			Set<String> seen) {
		if (roots.contains(name)) {
			return true;
		}
		ModFileScanData.ClassData data = classes.get(name);
		if (data == null || !seen.add(name)) {
			return false;
		}
		if (data.parent() != null && descendsFrom(data.parent().getClassName(), roots, classes, seen)) {
			return true;
		}
		for (Type parent : data.interfaces()) {
			if (descendsFrom(parent.getClassName(), roots, classes, seen)) {
				return true;
			}
		}
		return false;
	}

	private static boolean inClientPackage(String name) {
		String[] parts = name.split("\\.");
		for (int i = 0; i < parts.length - 1; i++) {
			if (parts[i].toLowerCase(Locale.ROOT).startsWith("client")) {
				return true;
			}
		}
		return false;
	}

	// Optional mods' classes may be absent here; only a client class counts.
	private static boolean isDistFailure(Throwable thrown) {
		int depth = 0;
		for (Throwable t = thrown; t != null && depth < 32; t = t.getCause(), depth++) {
			String message = String.valueOf(t.getMessage());
			if (message.contains("for invalid dist")) {
				return true;
			}
			if (t instanceof NoClassDefFoundError || t instanceof ClassNotFoundException) {
				String slashed = message.replace('.', '/');
				for (String client : CLIENT_PACKAGES) {
					if (slashed.contains(client)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static String rootMessage(Throwable thrown) {
		Throwable last = thrown;
		String dist = null;
		int depth = 0;
		for (Throwable t = thrown; t != null && depth < 32; t = t.getCause(), depth++) {
			last = t;
			if (dist == null && String.valueOf(t.getMessage()).contains("for invalid dist")) {
				dist = t.getMessage();
			}
		}
		return dist != null ? dist : last.getClass().getSimpleName() + ": " + last.getMessage();
	}
}
