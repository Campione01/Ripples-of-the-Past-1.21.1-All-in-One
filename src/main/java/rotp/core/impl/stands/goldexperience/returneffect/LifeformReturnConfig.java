package rotp.core.impl.stands.goldexperience.returneffect;

import java.util.EnumMap;

import rotp.core.impl.stands.goldexperience.returneffect.LifeformReturnEffect.Category;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class LifeformReturnConfig {
    public static final String SECTION = "lifeformReturn";

    private final EnumMap<Category, ModConfigSpec.BooleanValue> settings = new EnumMap<>(Category.class);

    public LifeformReturnConfig(ModConfigSpec.Builder builder) {
        builder.translation("jojo.config." + SECTION).push(SECTION);
        for (Category category : Category.values()) {
            settings.put(category, builder.translation("jojo.config." + SECTION + "." + category.path)
                    .define(category.path, true));
        }
        builder.pop();
    }

    boolean enabled(Category category) {
        return settings.get(category).get();
    }
}
