package rotp.core.config.client;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import net.minecraft.util.Mth;

/**
 * Persistent Stand Aura FX values adapted from KINnao087/StandAuraFx.
 * Upstream revision: 6f36008b37bc7165a8c1fd594b246923557dc417 (GPL-3.0).
 *
 * <p>The parameters always hold the numbers in force, whatever the look: what reads them needs to know nothing of looks.</p>
 */
public final class StandAuraSettings {
    public static final int FALLBACK_COLOR = 0x8B5CFF;
    public static final int MAX_COLOR = 0xFFFFFF;
    public static final float MIN_FLOW_SPEED = 0.2F;
    public static final float MAX_FLOW_SPEED = 2.5F;
    static final String KEY = "standAura";
    /** How fine the aura is drawn is a matter of speed: no look has a say in it. */
    private static final String FRAMEBUFFER_SCALE = "framebufferScale";

    public boolean enabled = true;
    public Mode mode = Mode.AUTO;
    /** The look the parameters were loaded from; written by {@link #choose} alone. */
    public StandAuraLook style = StandAuraLook.CLASSIC;
    public Target target = Target.STAND_AND_USER;
    public ColorSource colorSource = ColorSource.STAND;
    /** 0xRRGGBB, with {@link ColorSource#CUSTOM}. */
    public int customColor = FALLBACK_COLOR;
    /** How fast the aura's patterns move, as a multiple of their usual speed. */
    public float flowSpeed = 1.0F;
    /** Whether the aura trails behind a moving body. */
    public boolean reactToMovement = true;
    /** With {@link StandAuraLook#CUSTOM} the look the numbers started from, else null. */
    private StandAuraLook startedFrom;
    /** The player's own numbers while another look is chosen: CUSTOM brings them back. Null while there are none. */
    private OwnNumbers ownNumbers;
    /** {@link #forScenes}, kept until the next {@link #sanitize}, which every edit ends with; null until it is asked for. */
    private transient StandAuraSettings scenes;
    public float chaos = 0.2F;
    public float globalAlpha = 0.9F;
    public float framebufferScale = 0.5F;
    public float shapeScaleX = 0.42F;
    public float shapeScaleY = 0.68F;
    public float shapeOffsetX = 0.0F;
    public float shapeOffsetY = 0.05F;
    public float baseAuraWidth = 0.05F;
    public float auraWidthChaos = 0.028F;
    public float edgeWarpStrength = 0.01F;
    public float auraThickness = 0.45F;
    public float noiseScale = 10.0F;
    public float fillAlphaBase = 0.32F;
    public float fillAlphaFlow = 0.2F;
    public float coreAlpha = 0.16F;
    public float edgeAlphaBase = 0.8F;
    public float edgeAlphaFlow = 0.25F;
    public float rimAlpha = 0.42F;
    public float innerHighlightBase = 0.35F;
    public float innerHighlightFlow = 0.2F;
    public float outerHighlightBase = 0.7F;
    public float outerHighlightFlow = 0.25F;
    public float edgeHighlightStrength = 0.55F;

    public static final List<Parameter> PARAMETERS = List.of(
            parameter("chaos", 0.2F, 0.0F, 1.0F,
                    value -> value.chaos,
                    (value, next) -> value.chaos = next),
            parameter("globalAlpha", 0.9F, 0.0F, 2.0F,
                    value -> value.globalAlpha,
                    (value, next) -> value.globalAlpha = next),
            parameter("framebufferScale", 0.5F, 0.25F, 1.0F,
                    value -> value.framebufferScale,
                    (value, next) -> value.framebufferScale = next),
            parameter("shapeScaleX", 0.42F, 0.05F, 2.0F,
                    value -> value.shapeScaleX,
                    (value, next) -> value.shapeScaleX = next),
            parameter("shapeScaleY", 0.68F, 0.05F, 2.0F,
                    value -> value.shapeScaleY,
                    (value, next) -> value.shapeScaleY = next),
            parameter("shapeOffsetX", 0.0F, -1.0F, 1.0F,
                    value -> value.shapeOffsetX,
                    (value, next) -> value.shapeOffsetX = next),
            parameter("shapeOffsetY", 0.05F, -1.0F, 1.0F,
                    value -> value.shapeOffsetY,
                    (value, next) -> value.shapeOffsetY = next),
            parameter("baseAuraWidth", 0.05F, 0.0F, 0.5F,
                    value -> value.baseAuraWidth,
                    (value, next) -> value.baseAuraWidth = next),
            parameter("auraWidthChaos", 0.028F, 0.0F, 0.5F,
                    value -> value.auraWidthChaos,
                    (value, next) -> value.auraWidthChaos = next),
            parameter("edgeWarpStrength", 0.01F, 0.0F, 0.2F,
                    value -> value.edgeWarpStrength,
                    (value, next) -> value.edgeWarpStrength = next),
            parameter("auraThickness", 0.45F, 0.0F, 2.0F,
                    value -> value.auraThickness,
                    (value, next) -> value.auraThickness = next),
            parameter("noiseScale", 10.0F, 0.0F, 100.0F,
                    value -> value.noiseScale,
                    (value, next) -> value.noiseScale = next),
            parameter("fillAlphaBase", 0.32F, 0.0F, 2.0F,
                    value -> value.fillAlphaBase,
                    (value, next) -> value.fillAlphaBase = next),
            parameter("fillAlphaFlow", 0.2F, 0.0F, 2.0F,
                    value -> value.fillAlphaFlow,
                    (value, next) -> value.fillAlphaFlow = next),
            parameter("coreAlpha", 0.16F, 0.0F, 2.0F,
                    value -> value.coreAlpha,
                    (value, next) -> value.coreAlpha = next),
            parameter("edgeAlphaBase", 0.8F, 0.0F, 2.0F,
                    value -> value.edgeAlphaBase,
                    (value, next) -> value.edgeAlphaBase = next),
            parameter("edgeAlphaFlow", 0.25F, 0.0F, 2.0F,
                    value -> value.edgeAlphaFlow,
                    (value, next) -> value.edgeAlphaFlow = next),
            parameter("rimAlpha", 0.42F, 0.0F, 2.0F,
                    value -> value.rimAlpha,
                    (value, next) -> value.rimAlpha = next),
            parameter("innerHighlightBase", 0.35F, 0.0F, 2.0F,
                    value -> value.innerHighlightBase,
                    (value, next) -> value.innerHighlightBase = next),
            parameter("innerHighlightFlow", 0.2F, 0.0F, 2.0F,
                    value -> value.innerHighlightFlow,
                    (value, next) -> value.innerHighlightFlow = next),
            parameter("outerHighlightBase", 0.7F, 0.0F, 2.0F,
                    value -> value.outerHighlightBase,
                    (value, next) -> value.outerHighlightBase = next),
            parameter("outerHighlightFlow", 0.25F, 0.0F, 2.0F,
                    value -> value.outerHighlightFlow,
                    (value, next) -> value.outerHighlightFlow = next),
            parameter("edgeHighlightStrength", 0.55F, 0.0F, 2.0F,
                    value -> value.edgeHighlightStrength,
                    (value, next) -> value.edgeHighlightStrength = next));
    private static final List<Parameter> LOOK_PARAMETERS = PARAMETERS.stream()
            .filter(Parameter::isOfLook).toList();

    public void sanitize() {
        scenes = null;
        if (mode == null) {
            mode = Mode.AUTO;
        }
        if (target == null) {
            target = Target.STAND_AND_USER;
        }
        if (colorSource == null) {
            colorSource = ColorSource.STAND;
        }
        customColor = Mth.clamp(customColor, 0, MAX_COLOR);
        flowSpeed = Float.isFinite(flowSpeed)
                ? Mth.clamp(flowSpeed, MIN_FLOW_SPEED, MAX_FLOW_SPEED)
                : 1.0F;
        PARAMETERS.forEach(parameter -> parameter.sanitize(this));
        if (startedFrom == StandAuraLook.CUSTOM) {
            startedFrom = null;
        }
        // No style: a file from before there were looks. Its numbers tell.
        if (style == null) {
            style = StandAuraLook.CLASSIC;
        }
        if (style != StandAuraLook.CUSTOM && !holds(style)) {
            startedFrom = style;
            style = StandAuraLook.CUSTOM;
        }
        if (style != StandAuraLook.CUSTOM) {
            startedFrom = null;
        }
        else if (startedFrom == null) {
            startedFrom = StandAuraLook.CLASSIC;
        }
        if (ownNumbers != null
                && (style == StandAuraLook.CUSTOM || !ownNumbers.sanitize())) {
            ownNumbers = null;
        }
    }

    /** The look whose shares of the band the shader draws: the chosen one, with CUSTOM the one its numbers started from. */
    public StandAuraLook shape() {
        if (style == null) {
            return StandAuraLook.CLASSIC;
        }
        if (style != StandAuraLook.CUSTOM) {
            return style;
        }
        return startedFrom != null ? startedFrom : StandAuraLook.CLASSIC;
    }

    /**
     * Chooses a look and loads its numbers. The player's own numbers are put aside, and CUSTOM brings them back; without
     * any it begins with those in force.
     */
    public void choose(StandAuraLook look) {
        if (look == style) {
            return;
        }
        StandAuraLook before = shape();
        if (look == StandAuraLook.CUSTOM) {
            style = look;
            startedFrom = before;
            if (ownNumbers != null) {
                startedFrom = ownNumbers.startedFrom;
                ownNumbers.load(this);
                ownNumbers = null;
            }
            return;
        }
        if (style == StandAuraLook.CUSTOM && !holds(before)) {
            ownNumbers = OwnNumbers.of(this);
        }
        style = look;
        startedFrom = null;
        lookParameters().forEach(parameter ->
                parameter.setter().accept(this, look.number(parameter)));
    }

    /**
     * What an aura is drawn with that an add-on asks for in a colour of its own. A look is of the ordinary aura and stays
     * out of the add-on's scene; numbers of the player's own count there as they did before there were looks. The same object
     * until the settings change: it is part of what tells one drawing from another. To be read only; render thread.
     */
    public StandAuraSettings forScenes() {
        if (shape() == StandAuraLook.CLASSIC) {
            return this;
        }
        if (scenes == null) {
            StandAuraSettings scene = new StandAuraSettings();
            scene.enabled = enabled;
            PARAMETERS.forEach(parameter -> parameter.setter().accept(
                    scene,
                    StandAuraLook.COLUMNS.contains(parameter.name())
                            ? parameter.defaultValue()
                            : parameter.get(this)));
            scenes = scene;
        }
        return scenes;
    }

    /** The parameters that make a look: all but the fineness it is drawn with. */
    public static List<Parameter> lookParameters() {
        return LOOK_PARAMETERS;
    }

    private boolean holds(StandAuraLook look) {
        return LOOK_PARAMETERS.stream().allMatch(parameter ->
                parameter.get(this) == look.number(parameter));
    }

    /** A number of the look was changed: it is the player's own from here on, until all are the look's again. */
    private void lookNumberChanged() {
        if (style != StandAuraLook.CUSTOM) {
            startedFrom = shape();
            style = StandAuraLook.CUSTOM;
            ownNumbers = null;
        }
        else if (holds(shape())) {
            style = shape();
            startedFrom = null;
        }
    }

    /**
     * Before the file is read: a value of the wrong kind is dropped alone, as Gson would refuse the whole file over it. A
     * look's numbers come from the look and not from the file, so that a look tuned later is tuned for everybody.
     */
    static void normalize(JsonObject settings) {
        JsonElement aura = settings.get(KEY);
        if (aura == null) {
            return;
        }
        if (!aura.isJsonObject()) {
            settings.remove(KEY);
            return;
        }
        JsonObject values = aura.getAsJsonObject();
        dropUnless(values, "enabled", StandAuraSettings::isBoolean);
        dropUnless(values, "reactToMovement", StandAuraSettings::isBoolean);
        for (String name : List.of("mode", "style", "target", "colorSource", "startedFrom")) {
            dropUnless(values, name, StandAuraSettings::isText);
        }
        dropUnless(values, "flowSpeed", StandAuraSettings::isNumber);
        if (dropUnless(values, "customColor", StandAuraSettings::isNumber)) {
            values.addProperty("customColor", (int) Mth.clamp(
                    values.get("customColor").getAsDouble(), 0.0D, MAX_COLOR));
        }
        PARAMETERS.forEach(parameter ->
                dropUnless(values, parameter.name(), StandAuraSettings::isNumber));
        OwnNumbers.normalize(values);

        StandAuraLook look = null;
        if (values.has("style")) {
            String name = values.get("style").getAsString();
            for (StandAuraLook known : StandAuraLook.values()) {
                look = known.name().equals(name) ? known : look;
            }
        }
        if (look == null) {
            // sanitize tells CLASSIC from CUSTOM by the numbers
            values.add("style", JsonNull.INSTANCE);
        }
        else if (look != StandAuraLook.CUSTOM) {
            for (Parameter parameter : LOOK_PARAMETERS) {
                values.addProperty(parameter.name(), look.number(parameter));
            }
        }
    }

    private static boolean dropUnless(
            JsonObject values, String name, Function<JsonElement, Boolean> fits) {
        JsonElement value = values.get(name);
        if (value != null && !fits.apply(value)) {
            values.remove(name);
        }
        return values.has(name);
    }

    private static boolean isBoolean(JsonElement value) {
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean();
    }

    private static boolean isText(JsonElement value) {
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isString();
    }

    private static boolean isNumber(JsonElement value) {
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
                && Float.isFinite(value.getAsFloat());
    }

    /** Whether an aura can be seen at all: switched on, and not at an opacity of 0. */
    public boolean visible() {
        return enabled && globalAlpha > 0.0F;
    }

    public boolean automaticAura(
            boolean hasResolveEffect, boolean hasStandPower) {
        if (!enabled) {
            return false;
        }
        return mode == Mode.AUTO ? hasResolveEffect : hasStandPower;
    }

    /** Every parameter back to the look's number, which with CUSTOM is the look it started from: the aura has that look again. */
    public void resetParameters() {
        PARAMETERS.forEach(parameter -> parameter.reset(this));
        if (style == StandAuraLook.CUSTOM) {
            style = shape();
            startedFrom = null;
        }
    }

    private static Parameter parameter(
            String name,
            float defaultValue,
            float minimum,
            float maximum,
            Function<StandAuraSettings, Float> getter,
            BiConsumer<StandAuraSettings, Float> setter) {
        return new Parameter(
                name,
                defaultValue,
                minimum,
                maximum,
                getter,
                setter);
    }

    public enum Mode {
        AUTO,
        OPEN
    }

    /** Whom the ordinary aura shows on. */
    public enum Target {
        STAND_AND_USER,
        STAND,
        USER;

        public boolean includes(boolean stand) {
            return this == STAND_AND_USER || (this == STAND) == stand;
        }
    }

    /** Where the ordinary aura of the player's own Stand and body has its colour from. */
    public enum ColorSource {
        STAND,
        CUSTOM
    }

    /** Numbers put aside: every parameter of a look by its name, and the look they started from. */
    private static final class OwnNumbers {
        private StandAuraLook startedFrom;
        private Map<String, Float> numbers;

        private static OwnNumbers of(StandAuraSettings settings) {
            OwnNumbers own = new OwnNumbers();
            own.startedFrom = settings.shape();
            own.numbers = new TreeMap<>();
            LOOK_PARAMETERS.forEach(parameter ->
                    own.numbers.put(parameter.name(), parameter.get(settings)));
            return own;
        }

        private void load(StandAuraSettings settings) {
            LOOK_PARAMETERS.forEach(parameter -> parameter.setter().accept(
                    settings, parameter.held(numbers.getOrDefault(
                            parameter.name(), startedFrom.number(parameter)))));
        }

        /** Whether there is anything to bring back. */
        private boolean sanitize() {
            if (startedFrom == null || startedFrom == StandAuraLook.CUSTOM) {
                startedFrom = StandAuraLook.CLASSIC;
            }
            return numbers != null && !numbers.isEmpty();
        }

        private static void normalize(JsonObject aura) {
            if (!dropUnless(aura, "ownNumbers", JsonElement::isJsonObject)) {
                return;
            }
            JsonObject own = aura.getAsJsonObject("ownNumbers");
            dropUnless(own, "startedFrom", StandAuraSettings::isText);
            if (dropUnless(own, "numbers", JsonElement::isJsonObject)) {
                JsonObject numbers = own.getAsJsonObject("numbers");
                for (String name : List.copyOf(numbers.keySet())) {
                    dropUnless(numbers, name, StandAuraSettings::isNumber);
                }
            }
        }
    }

    public record Parameter(
            String name,
            float defaultValue,
            float minimum,
            float maximum,
            Function<StandAuraSettings, Float> getter,
            BiConsumer<StandAuraSettings, Float> setter) {
        public float get(StandAuraSettings settings) {
            return getter.apply(settings);
        }

        /** Changing a number of the look makes it {@link StandAuraLook#CUSTOM}. */
        public void set(StandAuraSettings settings, float value) {
            float held = held(value);
            if (held == get(settings)) {
                return;
            }
            setter.accept(settings, held);
            if (isOfLook()) {
                settings.lookNumberChanged();
            }
        }

        /** Back to {@link #defaultIn}. */
        public void reset(StandAuraSettings settings) {
            set(settings, defaultIn(settings));
        }

        /** The number of the look that is chosen, with CUSTOM of the one it started from. */
        public float defaultIn(StandAuraSettings settings) {
            return isOfLook() ? settings.shape().number(this) : defaultValue;
        }

        public boolean isOfLook() {
            return !name.equals(FRAMEBUFFER_SCALE);
        }

        public double normalized(StandAuraSettings settings) {
            return (get(settings) - minimum) / (maximum - minimum);
        }

        public float fromNormalized(double normalized) {
            return (float) (minimum
                    + Math.max(0.0D, Math.min(1.0D, normalized))
                            * (maximum - minimum));
        }

        private void sanitize(StandAuraSettings settings) {
            setter.accept(settings, held(get(settings)));
        }

        /** The value within the bounds; what is no number is the default. */
        private float held(float value) {
            return Float.isFinite(value)
                    ? Math.max(minimum, Math.min(maximum, value))
                    : defaultValue;
        }
    }
}
