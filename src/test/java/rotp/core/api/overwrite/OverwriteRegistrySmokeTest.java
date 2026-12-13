package rotp.core.api.overwrite;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.resources.ResourceLocation;

public final class OverwriteRegistrySmokeTest {
	private OverwriteRegistrySmokeTest() {}

	public static void run() {
		checkCommonClasses();
		checkRegistrationAndFreeze();
		System.out.println("Overwrite registry and common API boundaries passed.");
	}

	private static void checkRegistrationAndFreeze() {
		ResourceLocation first = ResourceLocation.parse("quartz:handler");
		ResourceLocation second = ResourceLocation.parse("cobalt:handler");
		ResourceLocation operation = ResourceLocation.parse("quartz:relief");
		OperationSchema relief = schema(operation);
		var supplied = new ArrayList<>(List.of(relief));
		var quartz = new SchemaOnly(supplied);
		var cobalt = new SchemaOnly(List.of(schema(ResourceLocation.parse("cobalt:relief"))));

		OverwriteProviders.register("quartz", first, quartz);
		var prior = OverwriteProviders.snapshot();
		var entry = prior.find(first).orElseThrow();
		supplied.clear();
		check(entry.owner().equals("quartz") && entry.handlerId().equals(first)
						&& entry.provider() == quartz, "registration lost its identity");
		check(entry.schemas().equals(Map.of(operation, relief)), "schema was not captured");
		expectImmutable(() -> entry.schemas().remove(operation));
		expectImmutable(() -> prior.registrations().remove(first));
		check(OverwriteProviders.find(second).isEmpty(), "lookup ignored the namespace");
		check(OverwriteProviders.find(operation).isEmpty(), "lookup ignored the handler path");
		expectRejected(() -> OverwriteProviders.register("quartz", first, new SchemaOnly(List.of(relief))));

		// A duplicate must identify both owners even when the new owner has a different namespace.
		var duplicate = expectRejected(() -> OverwriteProviders.register("cobalt", first, cobalt));
		String message = String.valueOf(duplicate.getMessage());
		check(message.contains(first.toString()) && message.contains("cobalt")
						&& message.replace(first.toString(), "").contains("quartz"),
				"incomplete duplicate diagnostic: " + message);
		OverwriteProviders.register("cobalt", second, cobalt);
		check(prior.find(second).isEmpty() && prior.registrations().equals(Map.of(first, entry)),
				"later registration changed an earlier snapshot");

		OverwriteProviders.freeze();
		var frozen = OverwriteProviders.snapshot();
		check(frozen.registrations().size() == 2, "freeze lost or added a registration");
		check(frozen.find(first).orElseThrow().provider() == quartz
						&& OverwriteProviders.find(first).orElseThrow().provider() == quartz,
				"duplicate replaced the original provider");
		check(frozen.find(second).orElseThrow().provider() == cobalt
						&& OverwriteProviders.find(second).orElseThrow().provider() == cobalt,
				"same-path handlers in separate namespaces collided");
		ResourceLocation late = ResourceLocation.parse("late:handler");
		var provider = new SchemaOnly(List.of(schema(ResourceLocation.parse("late:relief"))));
		expectRejected(() -> OverwriteProviders.register("late", late, provider));
		check(OverwriteProviders.find(late).isEmpty()
						&& OverwriteProviders.snapshot().registrations().equals(frozen.registrations()),
				"rejected registration mutated the frozen registry");
	}

	private static OperationSchema schema(ResourceLocation id) {
		return OperationSchema.simple(id, OperationSchema.Kind.STATE,
				SubjectRef.Kind.MOB, OperationSchema.Intent.BENEFICIAL);
	}

	private record SchemaOnly(Collection<OperationSchema> schema) implements OverwriteProvider {
		@Override
		public WritePlan plan(WriteRequest request) {
			throw new AssertionError("registry invoked plan");
		}

		@Override
		public ApplyResult apply(ApplyContext context, WritePlan.Ready plan) {
			throw new AssertionError("registry invoked apply");
		}

		@Override
		public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
			throw new AssertionError("registry invoked restore");
		}
	}

	private static void checkCommonClasses() {
		// Scan the main output only, including nested classes and their method descriptors.
		Class<?> api = OverwriteProviders.class;
		try {
			Path root = Path.of(api.getProtectionDomain().getCodeSource().getLocation().toURI());
			Path directory = root.resolve(api.getPackageName().replace('.', '/'));
			try (var files = Files.list(directory)) {
				var classes = files.filter(path -> path.toString().endsWith(".class")).toList();
				check(classes.contains(directory.resolve("OverwriteProviders$Registration.class")),
						"missing compiled registry classes in " + directory);
				for (Path path : classes) {
					String bytes = new String(Files.readAllBytes(path), StandardCharsets.ISO_8859_1)
							.toLowerCase(Locale.ROOT).replace('.', '/');
					for (String forbidden : List.of("rotp/addon", "twoh", "theworldoverheaven",
							"/client/", "com/mojang/blaze3d/")) {
						check(!bytes.contains(forbidden), path.getFileName() + " references " + forbidden);
					}
				}
			}
		}
		catch (IOException | URISyntaxException e) {
			throw new AssertionError("cannot inspect compiled overwrite API", e);
		}
	}

	private static IllegalStateException expectRejected(Runnable action) {
		try {
			action.run();
		}
		catch (IllegalStateException expected) {
			return expected;
		}
		throw new AssertionError("unexpectedly accepted provider registration");
	}

	private static void expectImmutable(Runnable action) {
		try {
			action.run();
		}
		catch (UnsupportedOperationException expected) {
			return;
		}
		throw new AssertionError("registry exposed a mutable map");
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
