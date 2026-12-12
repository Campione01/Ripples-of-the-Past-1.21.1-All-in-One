package rotp.addons.ger.client;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Properties;

import com.mojang.logging.LogUtils;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;

/**
 * How Return to Zero looks on this client, a client setting the core's settings screen lists under Gold Experience
 * Requiem. The command /gerrtzvfx sets the same values. The older geraddon-rtz-vfx.properties is taken over once.
 */
public final class GerRtzVfxSettings {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NORMAL_KEY = "normal";
    private static final String TIME_ERASE_KEY = "timeErase";
    private static final String LEGACY_FILE = "geraddon-rtz-vfx.properties";

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<Mode> NORMAL_LOOK;
    public static final ModConfigSpec.EnumValue<Mode> TIME_ERASE_LOOK;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("How Return to Zero looks on this client.")
                .push("returnToZeroLook");
        NORMAL_LOOK = builder
                .comment("An ordinary Return to Zero: NORMAL, TIME_ERASE or OFF.")
                .defineEnum("normalLook", Mode.NORMAL);
        TIME_ERASE_LOOK = builder
                .comment("Return to Zero against a time erase: NORMAL, TIME_ERASE or OFF.")
                .defineEnum("timeEraseLook", Mode.TIME_ERASE);
        builder.pop();
        SPEC = builder.build();
    }

    private static boolean migrated;

    private GerRtzVfxSettings() {}

    public enum Mode {
        NORMAL("normal"),
        TIME_ERASE("time_erase"),
        OFF("off");

        private final String id;

        Mode(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        /** A mode by its id; "timeerase", as the command's own word is spelt, is taken for time_erase. */
        public static Mode parse(String value) {
            String normalized = value == null
                    ? ""
                    : value.trim()
                            .toLowerCase(Locale.ROOT);
            if (normalized.equals("timeerase")) {
                return TIME_ERASE;
            }
            for (Mode mode : values()) {
                if (mode.id.equals(normalized)) {
                    return mode;
                }
            }
            return null;
        }
    }

    /** Called once from the client entry point (GerClientMod). */
    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, SPEC);
    }

    public static Mode modeFor(boolean timeEraseTrigger) {
        return timeEraseTrigger
                ? timeEraseMode()
                : normalMode();
    }

    public static Mode normalMode() {
        load();
        return SPEC.isLoaded() ? NORMAL_LOOK.get() : Mode.NORMAL;
    }

    public static Mode timeEraseMode() {
        load();
        return SPEC.isLoaded() ? TIME_ERASE_LOOK.get() : Mode.TIME_ERASE;
    }

    public static void setNormalMode(Mode mode) {
        set(NORMAL_LOOK, mode);
    }

    public static void setTimeEraseMode(Mode mode) {
        set(TIME_ERASE_LOOK, mode);
    }

    public static void reset() {
        set(NORMAL_LOOK, Mode.NORMAL);
        set(TIME_ERASE_LOOK, Mode.TIME_ERASE);
    }

    private static void set(ModConfigSpec.EnumValue<Mode> value, Mode mode) {
        load();
        if (SPEC.isLoaded()) {
            value.set(mode);
            SPEC.save();
        }
    }

    private static synchronized void load() {
        if (migrated || !SPEC.isLoaded()) {
            return;
        }
        migrated = true;
        Path legacy = FMLPaths.CONFIGDIR.get().resolve(LEGACY_FILE);
        if (!Files.isRegularFile(legacy)) {
            return;
        }
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(legacy)) {
            properties.load(input);
        }
        catch (IOException exception) {
            LOGGER.warn("Failed to read the old GER RTZ VFX settings", exception);
            return;
        }
        Mode normal = Mode.parse(properties.getProperty(NORMAL_KEY));
        Mode timeErase = Mode.parse(properties.getProperty(TIME_ERASE_KEY));
        if (normal != null) {
            NORMAL_LOOK.set(normal);
        }
        if (timeErase != null) {
            TIME_ERASE_LOOK.set(timeErase);
        }
        SPEC.save();
        try {
            Files.move(legacy, legacy.resolveSibling(LEGACY_FILE + ".old"), StandardCopyOption.REPLACE_EXISTING);
        }
        catch (IOException exception) {
            LOGGER.warn("Could not set the old GER RTZ VFX settings aside", exception);
        }
    }
}
