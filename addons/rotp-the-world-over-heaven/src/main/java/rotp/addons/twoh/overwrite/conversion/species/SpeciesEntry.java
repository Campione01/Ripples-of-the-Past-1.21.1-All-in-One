package rotp.addons.twoh.overwrite.conversion.species;

import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public record SpeciesEntry(String type, JsonObject parameters) {
    public SpeciesEntry {
        java.util.Objects.requireNonNull(type);
        parameters = parameters.deepCopy();
    }

    @Override
    public JsonObject parameters() {
        return parameters.deepCopy();
    }

    public double number(String key, double fallback) {
        return parameters.has(key) ? parameters.get(key).getAsDouble() : fallback;
    }

    public int integer(String key, int fallback) {
        return parameters.has(key) ? parameters.get(key).getAsInt() : fallback;
    }

    public String text(String key, String fallback) {
        return parameters.has(key) ? parameters.get(key).getAsString() : fallback;
    }

    public ResourceLocation id(String key, ResourceLocation fallback) {
        return parameters.has(key) ? ResourceLocation.parse(parameters.get(key).getAsString()) : fallback;
    }

    public List<String> selectors(String key) {
        return parameters.has(key) ? parameters.getAsJsonArray(key).asList().stream()
                .map(com.google.gson.JsonElement::getAsString).toList() : List.of();
    }

    public List<ResourceLocation> ids(String key) {
        return parameters.has(key) ? parameters.getAsJsonArray(key).asList().stream()
                .map(value -> ResourceLocation.parse(value.getAsString())).toList() : List.of();
    }
}
