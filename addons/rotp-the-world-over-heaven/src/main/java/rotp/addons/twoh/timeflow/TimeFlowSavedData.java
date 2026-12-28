package rotp.addons.twoh.timeflow;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.twoh.timeflow.TwohTimeFlow.Applied;
import rotp.addons.twoh.timeflow.TwohTimeFlow.Selection;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

final class TimeFlowSavedData extends SavedData {
    private static final String NAME = "rotp_twoh_time_flow";
    private static final Factory<TimeFlowSavedData> FACTORY = new Factory<>(
            TimeFlowSavedData::new, TimeFlowSavedData::load, null);
    private final Map<UUID, Applied> rows = new LinkedHashMap<>();

    static TimeFlowSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    Map<UUID, Applied> rows() {
        return rows;
    }

    void put(Applied applied) {
        rows.put(applied.id(), applied);
        setDirty();
    }

    void remove(UUID id) {
        if (rows.remove(id) != null) setDirty();
    }

    static TimeFlowSavedData load(CompoundTag nbt, HolderLookup.Provider registries) {
        var data = new TimeFlowSavedData();
        for (Tag value : nbt.getList("Fields", Tag.TAG_COMPOUND)) {
            try {
                CompoundTag row = (CompoundTag) value;
                ResourceLocation dimension = ResourceLocation.tryParse(row.getString("Dimension"));
                Scope scope = Scope.valueOf(row.getString("Scope"));
                if (dimension == null || scope == Scope.REALM || !row.hasUUID("Id") || !row.hasUUID("Caster")
                        || !row.contains("X", Tag.TAG_INT) || !row.contains("Z", Tag.TAG_INT)
                        || !row.contains("Radius", Tag.TAG_INT) || !row.contains("Multiplier", Tag.TAG_FLOAT)) continue;
                var spec = new TimeFlowSpec(scope, row.getInt("Radius"), row.getFloat("Multiplier"),
                        TimeFlowSpec.Thought.valueOf(row.getString("Thought")), readEntities(row), readTypes(row));
                if (!spec.validShape()) continue;
                var selection = new Selection(spec, ResourceKey.create(Registries.DIMENSION, dimension),
                        new ChunkPos(row.getInt("X"), row.getInt("Z")), null);
                UUID id = row.getUUID("Id");
                data.rows.putIfAbsent(id, new Applied(id, row.getUUID("Caster"), selection, row.getLong("Created")));
            } catch (IllegalArgumentException malformed) {
                // Save entries are independent. Preserve valid edits when one row is malformed.
            }
        }
        return data;
    }

    private static Map<UUID, Boolean> readEntities(CompoundTag row) {
        var choices = new LinkedHashMap<UUID, Boolean>();
        for (Tag value : readChoices(row, "Entities")) {
            CompoundTag choice = (CompoundTag) value;
            if (!choice.hasUUID("Key") || !choice.contains("Affect", Tag.TAG_BYTE)
                    || choices.putIfAbsent(choice.getUUID("Key"), choice.getBoolean("Affect")) != null) {
                throw new IllegalArgumentException("Invalid exact entity choice");
            }
        }
        return choices;
    }

    private static Map<ResourceLocation, Boolean> readTypes(CompoundTag row) {
        var choices = new LinkedHashMap<ResourceLocation, Boolean>();
        for (Tag value : readChoices(row, "Types")) {
            CompoundTag choice = (CompoundTag) value;
            ResourceLocation key = ResourceLocation.tryParse(choice.getString("Key"));
            if (key == null || !choice.contains("Affect", Tag.TAG_BYTE)
                    || choices.putIfAbsent(key, choice.getBoolean("Affect")) != null) {
                throw new IllegalArgumentException("Invalid exact entity type choice");
            }
        }
        return choices;
    }

    private static ListTag readChoices(CompoundTag row, String key) {
        if (!(row.get(key) instanceof ListTag list) || !list.isEmpty() && list.getElementType() != Tag.TAG_COMPOUND) {
            throw new IllegalArgumentException("Invalid time-flow choice list");
        }
        return list;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider registries) {
        var records = new ListTag();
        for (Applied applied : rows.values()) {
            var row = new CompoundTag();
            Selection selection = applied.selection();
            TimeFlowSpec spec = selection.spec();
            row.putUUID("Id", applied.id());
            row.putUUID("Caster", applied.caster());
            row.putString("Dimension", selection.dimension().location().toString());
            row.putInt("X", selection.center().x);
            row.putInt("Z", selection.center().z);
            row.putString("Scope", spec.scope().name());
            row.putInt("Radius", spec.radiusChunks());
            row.putFloat("Multiplier", spec.multiplier());
            row.putString("Thought", spec.thought().name());
            row.putLong("Created", applied.createdGameTime());
            var entities = new ListTag();
            spec.entities().forEach((entity, affect) -> {
                var choice = new CompoundTag();
                choice.putUUID("Key", entity);
                choice.putBoolean("Affect", affect);
                entities.add(choice);
            });
            row.put("Entities", entities);
            var types = new ListTag();
            spec.types().forEach((type, affect) -> {
                var choice = new CompoundTag();
                choice.putString("Key", type.toString());
                choice.putBoolean("Affect", affect);
                types.add(choice);
            });
            row.put("Types", types);
            records.add(row);
        }
        nbt.put("Fields", records);
        return nbt;
    }
}
