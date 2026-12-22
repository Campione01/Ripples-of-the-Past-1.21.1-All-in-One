package rotp.core.impl.stands.goldexperience.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformPreview;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformVariants;
import rotp.core.util.mod.LogOnce;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * What Choose Lifeform shows of a kind's forms: its appearances and whether it has a baby form, as the user's lifeform
 * state gives them. A kind with either opens a strip of them under its slot; one with neither is chosen at once.
 */
public interface LifeformVariantsView {
    /** One appearance: its id for the server and its name. */
    record Variant(String id, Component name) {}

    List<Variant> variants(String kindId);

    boolean hasBaby(String kindId);

    /** The creature this form draws as; null draws the kind's own. */
    @Nullable
    default Entity creature(String kindId, @Nullable String variantId, boolean baby) {
        return null;
    }

    default boolean expands(String kindId) {
        return hasBaby(kindId) || !variants(kindId).isEmpty();
    }

    LifeformVariantsView NONE = new LifeformVariantsView() {
        @Override
        public List<Variant> variants(String kindId) {
            return List.of();
        }

        @Override
        public boolean hasBaby(String kindId) {
            return false;
        }
    };

    static LifeformVariantsView of(GoldExperienceLifeformState state, Level level) {
        return new Live(state, level);
    }

    /**
     * The state's forms, each kind asked once (asking makes a creature to look at), and each form's creature made once
     * and kept while the window is open.
     */
    final class Live implements LifeformVariantsView {
        private static final GoldExperienceLifeformVariants NO_FORMS = new GoldExperienceLifeformVariants(false, List.of());
        private final GoldExperienceLifeformState state;
        private final Level level;
        private final Map<String, GoldExperienceLifeformVariants> forms = new HashMap<>();
        private final Map<String, Optional<Entity>> creatures = new HashMap<>();

        private Live(GoldExperienceLifeformState state, Level level) {
            this.state = state;
            this.level = level;
        }

        private GoldExperienceLifeformVariants forms(String kindId) {
            return forms.computeIfAbsent(kindId, id -> {
                try {
                    return state.variants(id);
                }
                catch (RuntimeException cannotBeMade) {
                    LogOnce.warn(JojoMod.getLogger(), id, "The forms of {} cannot be listed", id, cannotBeMade);
                    return NO_FORMS;
                }
            });
        }

        @Override
        public List<Variant> variants(String kindId) {
            return forms(kindId).appearances().stream()
                    .map(appearance -> new Variant(appearance.id(), appearance.displayName())).toList();
        }

        @Override
        public boolean hasBaby(String kindId) {
            return forms(kindId).supportsBaby();
        }

        @Override
        @Nullable
        public Entity creature(String kindId, @Nullable String variantId, boolean baby) {
            if (variantId == null && !baby) {
                return null;
            }
            return creatures.computeIfAbsent(kindId + '|' + variantId + '|' + baby,
                    key -> Optional.<Entity>ofNullable(GoldExperienceLifeformPreview.create(kindId, level, variantId, baby)))
                    .orElse(null);
        }
    }
}
