package rotp.core.core;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.service.MixinService;

/**
 * The places in NeoForge's settings page that the Reset confirmation (ConfigResetGuard and its mixins) hangs on. All there:
 * the mixins apply and nothing is said. One missing: they are left out of the game and one WARN line per missing hook says
 * which, in the line every add-on's guard writes (and the add-on hook registry scans for):
 * {@code [jojo_ripples] hook unavailable: config-reset-confirm -> <Class>#<method><desc> (<missing>)}.
 */
public final class ConfigResetHooks {
	public static final String BRANCH = "config-reset-confirm";
	public static final String SECTION = "net/neoforged/neoforge/client/gui/ConfigurationScreen$ConfigurationSectionScreen";
	public static final String LIST = "net/neoforged/neoforge/client/gui/ConfigurationScreen$ConfigurationListScreen";
	public static final String METHOD = "createResetButton";
	public static final String DESC = "()V";

	private static final Logger LOGGER = LoggerFactory.getLogger("rotp_core");
	private static final String BUTTON = "Lnet/minecraft/client/gui/components/Button;";
	private static boolean checked;
	private static List<Missing> missing = List.of();

	private ConfigResetHooks() {}

	/** A hook that is not there: the method a mixin hangs on, and what of it or of its class is missing. */
	public record Missing(String hookClass, String hookMethod, String hookDesc, String what) {
		/** The WARN line, in the fixed format. */
		public String line() {
			return "[jojo_ripples] hook unavailable: " + BRANCH + " -> " + hookClass + "#" + hookMethod + hookDesc + " (" + what + ")";
		}
	}

	/** What is not there; empty when every hook is. */
	public static List<Missing> missing(@Nullable ClassNode section, @Nullable ClassNode list) {
		List<Missing> lacking = new ArrayList<>();
		if (section == null) {
			lacking.add(new Missing(SECTION, METHOD, DESC, "class " + SECTION));
		}
		else {
			if (section.methods.stream().noneMatch(method -> method.name.equals(METHOD) && method.desc.equals(DESC))) {
				lacking.add(new Missing(SECTION, METHOD, DESC, "method " + METHOD + DESC));
			}
			if (section.fields.stream().noneMatch(field -> field.name.equals("resetButton") && field.desc.equals(BUTTON))) {
				lacking.add(new Missing(SECTION, METHOD, DESC, "field resetButton:" + BUTTON));
			}
			if (section.fields.stream().noneMatch(field -> field.name.equals("context"))) {
				lacking.add(new Missing(SECTION, METHOD, DESC, "field context"));
			}
		}
		if (list == null) {
			lacking.add(new Missing(LIST, METHOD, DESC, "class " + LIST));
		}
		else if (list.methods.stream().noneMatch(method -> method.name.equals(METHOD) && method.desc.equals(DESC))) {
			lacking.add(new Missing(LIST, METHOD, DESC, "method " + METHOD + DESC));
		}
		return lacking;
	}

	/** Whether the mixins on the settings page may apply; the check is made once, and says so once if it fails. */
	public static synchronized boolean present() {
		if (!checked) {
			checked = true;
			missing = missing(load(SECTION), load(LIST));
			for (Missing lacking : missing) {
				LOGGER.warn("{}", lacking.line());
			}
		}
		return missing.isEmpty();
	}

	@Nullable
	private static ClassNode load(String name) {
		try {
			return MixinService.getService().getBytecodeProvider().getClassNode(name);
		}
		catch (ReflectiveOperationException | java.io.IOException | RuntimeException unavailable) {
			return null;
		}
	}
}
