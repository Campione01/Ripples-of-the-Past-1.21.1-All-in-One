package rotp.core.network;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import rotp.core.PacketsRegister;

/**
 * A dedicated server resolves every declared method and field of an enum (readEnum calls getEnumConstants) and of a
 * packet or packet handler class: one client-only type in such a signature, lambdas included, kicks the player who sends
 * the packet ("Attempted to load class ... for invalid dist DEDICATED_SERVER"). This reads the compiled core classes and
 * fails on any enum, CustomPacketPayload or PacketsRegister.PacketHandler outside client packages whose method or field
 * descriptors name a client-only type: a Minecraft client class, or a core class marked OnlyIn(CLIENT) or extending or
 * implementing one. A core class in a package named client is not client-only by itself: several are common code.
 */
public final class ClientTypesInCommonSignaturesSmokeTest {
	private static final String ENUM = "java/lang/Enum";
	private static final String PAYLOAD = "net/minecraft/network/protocol/common/custom/CustomPacketPayload";
	private static final String HANDLER = Type.getInternalName(PacketsRegister.PacketHandler.class);
	private static final String ONLY_IN = "Lnet/neoforged/api/distmarker/OnlyIn;";
	private static final List<String> CLIENT_PREFIXES = List.of("net/minecraft/client/", "com/mojang/blaze3d/",
			"com/mojang/realmsclient/");
	private static final String CORE = "rotp/core/";
	// detector self-check: a common class that is not checked here but has a client type in a public signature
	private static final String MUST_SEE_CLIENT_SIGNATURE = "rotp/core/powersystem/ability/Ability";

	private final Path root;
	private final Map<String, Info> classes = new HashMap<>();
	private final Map<String, Boolean> clientOnly = new HashMap<>();

	private ClientTypesInCommonSignaturesSmokeTest(Path root) {
		this.root = root;
	}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		Path root;
		try {
			root = Path.of(PacketsRegister.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		}
		catch (URISyntaxException e) {
			throw new AssertionError("cannot locate the compiled core classes", e);
		}
		check(Files.isDirectory(root.resolve(CORE)), "the compiled core classes are not a folder: " + root);
		new ClientTypesInCommonSignaturesSmokeTest(root).check();
	}

	private void check() {
		try (Stream<Path> walk = Files.walk(root.resolve(CORE))) {
			walk.filter(path -> path.toString().endsWith(".class")).forEach(this::read);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		check(!clientSignatureTypes(classes.get(MUST_SEE_CLIENT_SIGNATURE)).isEmpty(),
				"the detector found no client type in " + MUST_SEE_CLIENT_SIGNATURE + "'s signatures");
		int checked = 0;
		Set<String> failures = new TreeSet<>();
		for (Info info : classes.values()) {
			if (inClientPackage(info.name) || info.onlyInClient || !mustReflectOnServer(info.name)) {
				continue;
			}
			checked++;
			for (String member : clientSignatureTypes(info)) {
				failures.add(info.name.replace('/', '.') + " " + member);
			}
		}
		check(checked > 100, "only " + checked + " enums and packet classes were checked");
		check(failures.isEmpty(), "client-only types in signatures a dedicated server resolves: " + failures);
	}

	private List<String> clientSignatureTypes(Info info) {
		List<String> found = new ArrayList<>();
		if (info == null) return found;
		for (String[] member : info.members) {
			for (String type : types(member[1])) {
				if (isClientOnly(type)) {
					found.add(member[0] + member[1]);
					break;
				}
			}
		}
		return found;
	}

	private boolean mustReflectOnServer(String name) {
		Info info = classes.get(name);
		if (info == null) return false;
		if (ENUM.equals(info.superName)) return true;
		return reaches(name, new TreeSet<>());
	}

	private boolean reaches(String name, Set<String> seen) {
		if (name == null || !seen.add(name)) return false;
		if (PAYLOAD.equals(name) || HANDLER.equals(name)) return true;
		Info info = classes.get(name);
		if (info == null) return false;
		if (reaches(info.superName, seen)) return true;
		for (String parent : info.interfaces) {
			if (reaches(parent, seen)) return true;
		}
		return false;
	}

	private boolean isClientOnly(String name) {
		for (String prefix : CLIENT_PREFIXES) {
			if (name.startsWith(prefix)) return true;
		}
		if (!name.startsWith(CORE)) return false;
		Boolean known = clientOnly.get(name);
		if (known != null) return known;
		clientOnly.put(name, false);
		Info info = classes.get(name);
		boolean result = info != null && (info.onlyInClient || info.superName != null && isClientOnly(info.superName));
		if (info != null) {
			for (String parent : info.interfaces) {
				result |= isClientOnly(parent);
			}
		}
		clientOnly.put(name, result);
		return result;
	}

	private static boolean inClientPackage(String name) {
		String[] parts = name.split("/");
		for (int i = 0; i < parts.length - 1; i++) {
			if (parts[i].startsWith("client")) return true;
		}
		return false;
	}

	private static List<String> types(String descriptor) {
		List<String> names = new ArrayList<>();
		if (descriptor.startsWith("(")) {
			Type method = Type.getMethodType(descriptor);
			for (Type argument : method.getArgumentTypes()) add(names, argument);
			add(names, method.getReturnType());
		}
		else {
			add(names, Type.getType(descriptor));
		}
		return names;
	}

	private static void add(List<String> names, Type type) {
		Type element = type.getSort() == Type.ARRAY ? type.getElementType() : type;
		if (element.getSort() == Type.OBJECT) names.add(element.getInternalName());
	}

	private void read(Path file) {
		try (InputStream in = Files.newInputStream(file)) {
			Info info = new Info();
			new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
				@Override
				public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
					info.name = name;
					info.superName = superName;
					info.interfaces = interfaces == null ? new String[0] : interfaces;
				}

				@Override
				public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
					if (!ONLY_IN.equals(descriptor)) return null;
					return new AnnotationVisitor(Opcodes.ASM9) {
						@Override
						public void visitEnum(String name, String enumDescriptor, String value) {
							if ("value".equals(name) && "CLIENT".equals(value)) info.onlyInClient = true;
						}
					};
				}

				@Override
				public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
					info.members.add(new String[] {name + ":", descriptor});
					return null;
				}

				@Override
				public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
					info.members.add(new String[] {name, descriptor});
					if (exceptions != null) {
						for (String exception : exceptions) info.members.add(new String[] {name + " throws ", "L" + exception + ";"});
					}
					return null;
				}
			}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			classes.put(info.name, info);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static final class Info {
		String name;
		String superName;
		String[] interfaces;
		boolean onlyInClient;
		final List<String[]> members = new ArrayList<>();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
