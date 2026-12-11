package rotp.addons.scarymonsters.kind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.ProfilerFiller;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.Habitat;
import rotp.addons.scarymonsters.kind.DinosaurKind.Instinct;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKind.Profile;
import rotp.addons.scarymonsters.kind.DinosaurKind.Rarity;
import rotp.addons.scarymonsters.kind.DinosaurKind.Target;

/**
 * The kinds the server read from data and the kinds the client was told about. They are kept apart: an integrated
 * server shares this class with its client, and the client's copies carry no stats or instincts.
 */
public final class DinosaurKinds {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String DIRECTORY = "dinosaur_kind";

    /** Today's three types, which old saves name only by size: small, medium and large. */
    public static final DinosaurKind COMPSOGNATHUS = legacy("compsognathus", ScaryDinosaurType.SMALL, "dinosaur_small",
            new Instinct(Set.of(ScaryDinosaurType.SMALL), Set.of(Target.ANIMALS, Target.MONSTERS), true),
            Rarity.COMMON, "biped_small", 0, List.of());
    public static final DinosaurKind UTAHRAPTOR = legacy("utahraptor", ScaryDinosaurType.MEDIUM, "dinosaur",
            new Instinct(Set.of(ScaryDinosaurType.SMALL, ScaryDinosaurType.MEDIUM),
                    Set.of(Target.ANIMALS, Target.MONSTERS, Target.PLAYERS), true),
            Rarity.COMMON, "biped_raptor", 3, List.of());
    public static final DinosaurKind TYRANNOSAURUS = legacy("tyrannosaurus", ScaryDinosaurType.LARGE, "dinosaur_large",
            new Instinct(EnumSet.allOf(ScaryDinosaurType.class),
                    Set.of(Target.ANIMALS, Target.MONSTERS, Target.PLAYERS), false),
            Rarity.UNCOMMON, "biped_heavy", 9, List.of(id("roar")));

    private static volatile List<DinosaurKind> server = List.of(COMPSOGNATHUS, UTAHRAPTOR, TYRANNOSAURUS);
    private static volatile List<DinosaurKind> client = List.of(COMPSOGNATHUS, UTAHRAPTOR, TYRANNOSAURUS);

    private DinosaurKinds() {}

    // As the data defines them (KINDS-v2): the default kind of a size that an old save names.
    private static DinosaurKind legacy(String name, ScaryDinosaurType size, String model, Instinct instinct, Rarity rarity,
            String family, int packSlots, List<ResourceLocation> orders) {
        return new DinosaurKind(id(name), KindList.LIVING, Body.GROUND, Set.of(size), id(model), null,
                1.0D, 1.0D, 1.0D, 0.0D, rarity.weight(), false, instinct, new Profile(Habitat.LAND, rarity, family,
                        Set.of(), Map.of(size, packSlots), orders, List.of(), null));
    }

    // Not ScaryMonstersAddon.id: that class's registries must stay unloaded in the plain kind check.
    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("scary_monsters", path);
    }

    public static DinosaurKind legacy(ScaryDinosaurType size) {
        return switch (size) {
            case SMALL -> COMPSOGNATHUS;
            case MEDIUM -> UTAHRAPTOR;
            case LARGE -> TYRANNOSAURUS;
        };
    }

    public static List<DinosaurKind> all(boolean clientSide) {
        return clientSide ? client : server;
    }

    @Nullable
    public static DinosaurKind get(boolean clientSide, @Nullable ResourceLocation id) {
        if (id == null) return null;
        for (DinosaurKind kind : all(clientSide)) {
            if (kind.id().equals(id)) return kind;
        }
        return null;
    }

    /** A saved or synced kind if it is known, else today's type of that size (old saves name no kind). */
    public static DinosaurKind resolve(boolean clientSide, @Nullable ResourceLocation id, ScaryDinosaurType size) {
        DinosaurKind kind = get(clientSide, id);
        return kind != null ? kind : legacy(size);
    }

    public static DinosaurKind pickRandom(KindList list, Body body, ScaryDinosaurType size, RandomSource random) {
        DinosaurKind kind = DinosaurKindRules.pickRandom(server, list, body, size, random::nextInt);
        return kind != null ? kind : legacy(size);
    }

    public static DinosaurKind pickChosen(@Nullable ResourceLocation chosen, KindList list, Body body,
            ScaryDinosaurType size, RandomSource random) {
        DinosaurKind kind = DinosaurKindRules.pickChosen(server, get(false, chosen), list, body, size, random::nextInt);
        return kind != null ? kind : legacy(size);
    }

    public static void replaceServer(List<DinosaurKind> kinds) {
        server = sorted(kinds);
    }

    public static void replaceClient(List<DinosaurKind> kinds) {
        client = sorted(kinds);
    }

    private static List<DinosaurKind> sorted(List<DinosaurKind> kinds) {
        Map<ResourceLocation, DinosaurKind> byId = new LinkedHashMap<>();
        for (DinosaurKind kind : kinds) byId.put(kind.id(), kind);
        for (DinosaurKind kind : List.of(COMPSOGNATHUS, UTAHRAPTOR, TYRANNOSAURUS)) byId.putIfAbsent(kind.id(), kind);
        List<DinosaurKind> list = new ArrayList<>(byId.values());
        list.sort(Comparator.comparing(kind -> kind.id().toString()));
        return List.copyOf(list);
    }

    public static final class ReloadListener extends SimpleJsonResourceReloadListener {
        public ReloadListener() {
            super(new Gson(), DIRECTORY);
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resources,
                ProfilerFiller profiler) {
            List<DinosaurKind> kinds = new ArrayList<>();
            files.forEach((id, json) -> {
                try {
                    kinds.add(DinosaurKind.parse(id, json.getAsJsonObject()));
                } catch (RuntimeException error) {
                    LOGGER.error("Skipping dinosaur kind {}: {}", id, error.getMessage());
                }
            });
            replaceServer(kinds);
            LOGGER.info("Loaded {} dinosaur kinds", server.size());
        }
    }
}
