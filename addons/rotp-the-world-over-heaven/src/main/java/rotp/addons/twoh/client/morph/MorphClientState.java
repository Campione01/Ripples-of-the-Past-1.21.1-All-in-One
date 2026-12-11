package rotp.addons.twoh.client.morph;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import rotp.addons.twoh.overwrite.conversion.species.MorphSpeciesPayload;
import rotp.addons.twoh.overwrite.conversion.species.SpeciesEntry;

/**
 * What this client knows of the players' morphs (rotp_twoh:morph_species, sent on a change of form, on login and
 * respawn, when a player comes into view and after a data reload): the species and its resolved passive traits, by
 * the player's UUID (an entity id is reused). Render thread only. A player who leaves the view is forgotten (his next
 * snapshot comes when he is seen again); the local player is kept across a change of dimension.
 */
@OnlyIn(Dist.CLIENT)
public final class MorphClientState {
    /** One player's form: its species and the passive traits resolved on the server. */
    public record Form(long revision, ResourceLocation species, EntityType<?> type, Map<String, SpeciesEntry> traits) {}

    private static final Map<UUID, Form> FORMS = new HashMap<>();

    private MorphClientState() {}

    public static void accept(MorphSpeciesPayload payload) {
        EntityType<?> type = payload.species() == null ? null
                : BuiltInRegistries.ENTITY_TYPE.getOptional(payload.species()).orElse(null);
        if (type == null) {
            FORMS.remove(payload.entityUuid());
        } else {
            FORMS.put(payload.entityUuid(), new Form(payload.revision(), payload.species(), type, payload.traits()));
        }
    }

    @Nullable
    public static Form form(@Nullable Entity entity) {
        return entity instanceof Player ? FORMS.get(entity.getUUID()) : null;
    }

    /** The species a player is on this client, or null. */
    @Nullable
    public static EntityType<?> type(@Nullable Entity entity) {
        Form form = form(entity);
        return form == null ? null : form.type();
    }

    public static Optional<SpeciesEntry> trait(@Nullable Entity entity, String id) {
        Form form = form(entity);
        return form == null ? Optional.empty() : Optional.ofNullable(form.traits().get(id));
    }

    public static boolean has(@Nullable Entity entity, String id) {
        return trait(entity, id).isPresent();
    }

    /** A player left this client's view (not the local player, who leaves only with his level). */
    static void forget(Entity entity) {
        if (entity instanceof Player && !(entity instanceof LocalPlayer)) {
            FORMS.remove(entity.getUUID());
        }
    }

    static void clear() {
        FORMS.clear();
    }

    static int size() {
        return FORMS.size();
    }
}
