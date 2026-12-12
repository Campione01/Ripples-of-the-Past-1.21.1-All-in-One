package rotp.core.command.commands;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;

public final class JojoConfigAssignmentFeedbackSmokeTest {
	private static final Path WORLD = Path.of("worlds", "assignment fixture");
	private static final String ASSIGNMENT_FILE = "datapacks/jojoconfig/data/jojo_ripples/stand_assign/stand_assign.json";

	private JojoConfigAssignmentFeedbackSmokeTest() {}

	public static void main(String[] args) throws ReflectiveOperationException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Method feedback = JojoConfigCommand.class.getDeclaredMethod(
				"assignMessage", CommandSourceStack.class, MutableComponent.class);
		feedback.setAccessible(true);
		FixtureServer server = fixtureServer();
		CommandSourceStack source = new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO,
				null, 4, "fixture", Component.literal("fixture"), server, null);

		server.dedicated = true;
		Component dedicated = assignmentFeedback(feedback, source);
		check(dedicated.getString().equals("Assignments cleared (Saved to " + ASSIGNMENT_FILE + ")"),
				"Dedicated console did not show the world-relative assignment path: " + dedicated.getString());
		check(dedicated.visit((style, words) -> Optional.ofNullable(style.getClickEvent()), Style.EMPTY).isEmpty(),
				"Dedicated feedback included a client file link");

		server.dedicated = false;
		Component integrated = assignmentFeedback(feedback, source);
		ClickEvent click = integrated.getStyle().getClickEvent();
		Path expectedFolder = WORLD.resolve(ASSIGNMENT_FILE).toAbsolutePath().normalize().getParent();
		check(integrated.getString().equals("Assignments cleared") && click != null
				&& click.getAction() == ClickEvent.Action.OPEN_FILE && Path.of(click.getValue()).equals(expectedFolder),
				"Integrated feedback must retain the clickable assignment folder");
		System.out.println("JojoConfigAssignmentFeedbackSmokeTest passed");
	}

	private static Component assignmentFeedback(Method method, CommandSourceStack source)
			throws ReflectiveOperationException {
		return (Component) method.invoke(null, source, Component.literal("Assignments cleared"));
	}

	private static FixtureServer fixtureServer() throws ReflectiveOperationException {
		// Only the world path and dedicated-server flag are needed. Do not start a server.
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return (FixtureServer) unsafe.getMethod("allocateInstance", Class.class)
				.invoke(instance.get(null), FixtureServer.class);
	}

	private static final class FixtureServer extends DedicatedServer {
		private boolean dedicated;

		private FixtureServer() {
			super(null, null, null, null, null, null, null, null);
		}

		@Override
		public boolean isDedicatedServer() {
			return dedicated;
		}

		@Override
		public Path getWorldPath(LevelResource resource) {
			return WORLD.resolve(resource.getId());
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
