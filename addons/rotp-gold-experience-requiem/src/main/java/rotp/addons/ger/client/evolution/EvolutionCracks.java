package rotp.addons.ger.client.evolution;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.evolution.GerEvolutionTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;

/**
 * The cracks' timing and data (DESIGN-ger-evo.md 5.3), made offline by tools\gen_evo_textures.py from Gold
 * Experience's own model: stage textures over its UVs, the reach each stage shows, the wound and a spread of crack
 * points in bone space (model pixels) for the light that leaks out of new cracks.
 */
final class EvolutionCracks {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final String WOUND_BONE = "torso_no_arms";
    private static final ResourceLocation DATA = GoldExperienceRequiemAddon.id("evolution/crack_points.json");
    private static final float[] FALLBACK_REACH = new float[20];
    private static final float[] FALLBACK_WOUND = {-1.91F, -3.38F, -2.3F};

    static {
        for (int s = 0; s < FALLBACK_REACH.length; s++) {
            FALLBACK_REACH[s] = (s + 1) / (float) FALLBACK_REACH.length;
        }
    }

    record Point(String bone, float x, float y, float z, float birth) {}

    @Nullable private static float[] stageReach;
    private static float[] wound = FALLBACK_WOUND;
    private static List<Point> points = List.of();
    private static final ResourceLocation[] GLOW = new ResourceLocation[20];
    private static final ResourceLocation[] RIM = new ResourceLocation[20];
    private static final ResourceLocation[] GENERIC_GLOW = new ResourceLocation[20];
    private static final ResourceLocation[] GENERIC_RIM = new ResourceLocation[20];

    static {
        for (int s = 0; s < 20; s++) {
            GLOW[s] = GoldExperienceRequiemAddon.id(String.format("textures/evolution/cracks/glow_%02d.png", s));
            RIM[s] = GoldExperienceRequiemAddon.id(String.format("textures/evolution/cracks/rim_%02d.png", s));
            GENERIC_GLOW[s] = GoldExperienceRequiemAddon.id(
                    String.format("textures/evolution/cracks/generic_glow_%02d.png", s));
            GENERIC_RIM[s] = GoldExperienceRequiemAddon.id(
                    String.format("textures/evolution/cracks/generic_rim_%02d.png", s));
        }
    }

    private EvolutionCracks() {}

    /** How far the cracks have run from the wound, 0..1 of the body; negative before the impact. */
    static float reach(float time) {
        if (time < GerEvolutionTimeline.IMPACT) {
            return -1.0F;
        }
        if (time < GerEvolutionTimeline.CRACKS) {
            return 0.12F * (time - GerEvolutionTimeline.IMPACT)
                    / (GerEvolutionTimeline.CRACKS - GerEvolutionTimeline.IMPACT);
        }
        float full = GerEvolutionTimeline.SHATTER - 4;
        float u = Mth.clamp((time - GerEvolutionTimeline.CRACKS) / (full - GerEvolutionTimeline.CRACKS), 0.0F, 1.0F);
        float eased = -(Mth.cos((float) Math.PI * u) - 1.0F) / 2.0F;
        return 0.12F + 0.88F * eased;
    }

    /** The stage texture showing that reach, or -1 for none yet. */
    static int stage(float reach) {
        float[] table = stageReach();
        int stage = -1;
        for (int s = 0; s < table.length; s++) {
            if (table[s] <= reach) {
                stage = s;
            }
        }
        return stage;
    }

    static ResourceLocation glow(int stage, boolean ownSkin) {
        return (ownSkin ? GLOW : GENERIC_GLOW)[stage];
    }

    static ResourceLocation rim(int stage, boolean ownSkin) {
        return (ownSkin ? RIM : GENERIC_RIM)[stage];
    }

    static float[] wound() {
        stageReach();
        return wound;
    }

    static List<Point> points() {
        stageReach();
        return points;
    }

    private static float[] stageReach() {
        if (stageReach == null) {
            load();
        }
        return stageReach;
    }

    private static void load() {
        stageReach = FALLBACK_REACH;
        try {
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(DATA);
            if (resource.isEmpty()) {
                return;
            }
            try (Reader reader = resource.get().openAsReader()) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                JsonArray reach = json.getAsJsonArray("stage_reach");
                float[] table = new float[reach.size()];
                for (int i = 0; i < table.length; i++) {
                    table[i] = reach.get(i).getAsFloat();
                }
                JsonArray w = json.getAsJsonObject("wound").getAsJsonArray("p");
                float[] woundPoint = {w.get(0).getAsFloat(), w.get(1).getAsFloat(), w.get(2).getAsFloat()};
                List<Point> loaded = new ArrayList<>();
                for (JsonElement element : json.getAsJsonArray("points")) {
                    JsonObject point = element.getAsJsonObject();
                    JsonArray p = point.getAsJsonArray("p");
                    loaded.add(new Point(point.get("bone").getAsString(), p.get(0).getAsFloat(),
                            p.get(1).getAsFloat(), p.get(2).getAsFloat(), point.get("b").getAsFloat()));
                }
                stageReach = table;
                wound = woundPoint;
                points = List.copyOf(loaded);
            }
        }
        catch (Exception exception) {
            LOGGER.warn("Gold Experience's evolution cracks data could not be read", exception);
        }
    }
}
