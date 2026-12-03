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
 * the mixins apply and nothing is said. One missing: they are left out of the game and one WARN line says which.
 */
public final class ConfigResetHooks {
	public static final String SECTION = "net.neoforged.neoforge.client.gui.ConfigurationScreen$ConfigurationSectionScreen";
	public static final String LIST = "net.neoforged.neoforge.client.gui.ConfigurationScreen$ConfigurationListScreen";
	public static final String WARN_FORMAT = "ROTP config reset confirmation is off: hook not found: {}";

	private static final Logger LOGGER = LoggerFactory.getLogger("rotp_core");
	private static final String BUTTON = "Lnet/minecraft/client/gui/components/Button;";
	private static boolean checked;
	private static List<String> missing = List.of();

	private ConfigResetHooks() {}

	/** What is not there, as short names; empty when every hook is. */
	public static List<String> missing(@Nullable ClassNode section, @Nullable ClassNode list) {
		List<String> lacking = new ArrayList<>();
		if (section == null) {
			lacking.add("ConfigurationSectionScreen");
		}
		else {
			if (section.methods.stream().noneMatch(method -> method.name.equals("createResetButton") && method.desc.equals("()V"))) {
				lacking.add("ConfigurationSectionScreen.createResetButton()V");
			}
			if (section.fields.stream().noneMatch(field -> field.name.equals("resetButton") && field.desc.equals(BUTTON))) {
				lacking.add("ConfigurationSectionScreen.resetButton");
			}
			if (section.fields.stream().noneMatch(field -> field.name.equals("context"))) {
				lacking.add("ConfigurationSectionScreen.context");
			}
		}
		if (list == null) {
			lacking.add("ConfigurationListScreen");
		}
		else if (list.methods.stream().noneMatch(method -> method.name.equals("createResetButton") && method.desc.equals("()V"))) {
			lacking.add("ConfigurationListScreen.createResetButton()V");
		}
		return lacking;
	}

	/** Whether the mixins on the settings page may apply; the check is made once, and says so once if it fails. */
	public static synchronized boolean present() {
		if (!checked) {
			checked = true;
			missing = missing(load(SECTION), load(LIST));
			if (!missing.isEmpty()) {
				LOGGER.warn(WARN_FORMAT, String.join(", ", missing));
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
