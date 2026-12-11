package rotp.addons.scarymonsters.state;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import rotp.addons.scarymonsters.skill.CostClass;

/**
 * Make Dinosaur's live dinosaurs by owner and cost class (design 0.6.4), loaded or not, so the caps count every one: a
 * dinosaur is added when the skill makes it and leaves when it dies or turns back. The virus's dinosaurs never count.
 */
public final class SkillDinosaurData extends SavedData {
    private static final String DATA_NAME = "scary_monsters_skill_dinosaurs";
    private static final Factory<SkillDinosaurData> FACTORY =
            new Factory<>(SkillDinosaurData::new, SkillDinosaurData::load, null);

    public record Entry(UUID owner, Set<CostClass> classes) {}

    private final Map<UUID, Entry> dinosaurs = new HashMap<>();

    private SkillDinosaurData() {}

    public static SkillDinosaurData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public void add(UUID dinosaur, UUID owner, Set<CostClass> classes) {
        dinosaurs.put(dinosaur, new Entry(owner, classes.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(classes))));
        setDirty();
    }

    public void remove(UUID dinosaur) {
        if (dinosaurs.remove(dinosaur) != null) setDirty();
    }

    public int count(UUID owner, CostClass costClass) {
        int count = 0;
        for (Entry entry : dinosaurs.values()) {
            if (owner.equals(entry.owner()) && entry.classes().contains(costClass)) count++;
        }
        return count;
    }

    public static SkillDinosaurData load(CompoundTag tag, HolderLookup.Provider registries) {
        SkillDinosaurData data = new SkillDinosaurData();
        ListTag entries = tag.getList("Dinosaurs", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i);
            if (!entry.hasUUID("Dinosaur") || !entry.hasUUID("Owner")) continue;
            Set<CostClass> classes = EnumSet.noneOf(CostClass.class);
            for (Tag id : entry.getList("Classes", Tag.TAG_STRING)) {
                CostClass costClass = CostClass.byId(id.getAsString());
                if (costClass != null) classes.add(costClass);
            }
            data.dinosaurs.put(entry.getUUID("Dinosaur"), new Entry(entry.getUUID("Owner"), classes));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag entries = new ListTag();
        for (Map.Entry<UUID, Entry> dinosaur : dinosaurs.entrySet()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Dinosaur", dinosaur.getKey());
            entry.putUUID("Owner", dinosaur.getValue().owner());
            ListTag classes = new ListTag();
            for (CostClass costClass : dinosaur.getValue().classes()) classes.add(StringTag.valueOf(costClass.id()));
            entry.put("Classes", classes);
            entries.add(entry);
        }
        tag.put("Dinosaurs", entries);
        return tag;
    }
}
