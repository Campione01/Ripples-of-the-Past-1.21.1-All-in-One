package rotp.addons.twoh.client.overwrite.timeflow;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import rotp.addons.twoh.client.overwrite.page.SearchQuery;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;

import net.minecraft.client.Minecraft;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.neoforged.fml.ModList;

/**
 * Every kind of entity the game knows, for the exemption list: its id, its name in the player's language and its mod's
 * name (the page's search words: name, id, mod:name). Living kinds (the player's own kind among them) are the list a
 * player reads; every other kind (projectiles, carts, effect carriers) waits in a folded group at the end, still found
 * by a search. Stand kinds are not offered: a Stand follows its user's rate and exemption (the server's rule).
 */
final class TimeFlowKinds {
    enum Group { CREATURE, OTHER, HIDDEN }

    record Kind(ResourceLocation id, Component name, String sortName, String modName, boolean creature) {}

    /** The list's parts for one search: his edits, the default rows, the creatures, then the other kinds. */
    record Sections(List<Kind> edited, List<Kind> pinned, List<Kind> creatures, List<Kind> others,
            boolean othersOpen) {}

    private static List<Kind> all = List.of();
    private static String builtFor = "";
    private static Set<ResourceLocation> builtExclusions = Set.of();
    private static final Map<String, String> MOD_NAMES = new HashMap<>();

    private TimeFlowKinds() {}

    static List<Kind> all() {
        Minecraft minecraft = Minecraft.getInstance();
        String language = minecraft.getLanguageManager().getSelected();
        var exclusions = OwState.excludedEntityKinds();
        if (language.equals(builtFor) && exclusions.equals(builtExclusions) && !all.isEmpty()) {
            return all;
        }
        List<Kind> out = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            Group group = group(type == EntityType.PLAYER, DefaultAttributes.hasSupplier(type), exclusions.contains(id));
            if (group == Group.HIDDEN) {
                continue;
            }
            Component name = name(type, id);
            out.add(new Kind(id, name, name.getString().toLowerCase(Locale.ROOT), modName(id.getNamespace()),
                    group == Group.CREATURE));
        }
        out.sort(Comparator.comparing(Kind::sortName).thenComparing(k -> k.id().toString()));
        all = List.copyOf(out);
        builtFor = language;
        builtExclusions = exclusions;
        return all;
    }

    /** Where a kind goes: living kinds and the player's are creatures, a Stand's is not offered, the rest are other. */
    static Group group(boolean player, boolean living, boolean stand) {
        if (stand) {
            return Group.HIDDEN;
        }
        return player || living ? Group.CREATURE : Group.OTHER;
    }

    /**
     * Splits the kinds for a search: those his table names, the player row while speeding up (its default spares
     * players), the creatures, and the other kinds; a kind the table names that this client does not know still shows
     * among his edits. The other kinds open when he opened them or when a search finds some of them.
     */
    static Sections sections(List<Kind> kinds, Set<ResourceLocation> table, boolean speedsUp, SearchQuery query,
            boolean othersOpen) {
        List<Kind> edited = new ArrayList<>();
        List<Kind> pinned = new ArrayList<>();
        List<Kind> creatures = new ArrayList<>();
        List<Kind> others = new ArrayList<>();
        Set<ResourceLocation> known = new HashSet<>();
        var excluded = OwState.excludedEntityKinds();
        for (Kind k : kinds) {
            known.add(k.id());
            if (excluded.contains(k.id()) || !matches(query, k)) {
                continue;
            }
            if (table.contains(k.id())) {
                edited.add(k);
            }
            else if (speedsUp && TimeFlowDraft.PLAYER.equals(k.id())) {
                pinned.add(k);
            }
            else if (k.creature()) {
                creatures.add(k);
            }
            else {
                others.add(k);
            }
        }
        for (ResourceLocation id : table) {
            if (!known.contains(id) && !excluded.contains(id)) {
                edited.add(new Kind(id, unnamed(id), id.toString(), id.getNamespace(), true));
            }
        }
        // Deduplicate suggestions after searching so a registry-ID search can still select a distinct namesake.
        // Existing edits remain independently removable even when an old field contains two namesakes.
        var names = new HashSet<String>();
        edited.forEach(k -> names.add(k.sortName()));
        pinned.forEach(k -> names.add(k.sortName()));
        creatures.removeIf(k -> !names.add(k.sortName()));
        others.removeIf(k -> !names.add(k.sortName()));
        return new Sections(edited, pinned, creatures, others, othersOpen || !query.isEmpty() && !others.isEmpty());
    }

    static Component name(ResourceLocation id) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(type -> name(type, id)).orElseGet(() -> unnamed(id));
    }

    /**
     * The kind's name; when no language names it (many mods leave projectiles and markers unnamed), its id in words
     * ("Hamon Projectile Shield"), which a list row can wrap at its spaces. Only a search still knows the id.
     */
    private static Component name(EntityType<?> type, ResourceLocation id) {
        return I18n.exists(type.getDescriptionId()) ? type.getDescription() : unnamed(id);
    }

    private static Component unnamed(ResourceLocation id) {
        return Component.literal(OwText.words(id.toString()));
    }

    static String modName(String namespace) {
        return MOD_NAMES.computeIfAbsent(namespace, ns -> ModList.get().getModContainerById(ns)
                .map(c -> c.getModInfo().getDisplayName()).orElse(ns));
    }

    static boolean matches(SearchQuery query, Kind kind) {
        return query.isEmpty() || query.matches(kind.name().getString(), kind.id().toString(), kind.modName());
    }
}
