package rotp.addons.sbrextras.wardrobe;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Horse;

/** Match the actual name tag text on the server, independent of either player's language. */
final class CoatAliases {
    private record Coat(Class<? extends Mob> species, ResourceLocation look, String... names) {}

    private static final Map<String, Coat> NAMES = Stream.of(
            new Coat(Horse.class, StorySets.VALKYRIE,
                    "ヴァルキリー", "Valkyrie", "瓦爾基麗", "瓦尔基丽", "瓦爾基里", "瓦尔基里",
                    "女武神", "Валькирия", "Valquiria", "발키리", "Валькірія",
                    // Spin's horses in R773 and R774 worlds keep this translatable name.
                    "entity.rotp_spin.gyro_teacher.horse"),
            new Coat(Camel.class, StorySets.CAMEL,
                    "ウルムド・アブドゥルのラクダ", "Urmd's Camel", "Urmd Avdol's Camel", "Avdol's Camel",
                    "Верблюд Urmd", "Верблюд Урмда", "Camello de Urmd",
                    "阿布德爾的駱駝", "阿布德尔的骆驼", "烏爾姆德·阿布德爾的駱駝", "乌尔姆德·阿布德尔的骆驼",
                    "烏爾穆德·阿布德爾的駱駝", "乌尔穆德·阿布德尔的骆驼",
                    "アブドゥルのラクダ", "우르무드 압둘의 낙타", "압둘의 낙타",
                    "Dromedar von Urmd Avdol", "Avdols Dromedar", "Dromadaire d'Urmd Avdol", "Dromadaire d'Avdol",
                    "Camello de Urmd Avdol", "Camello de Avdol", "Верблюд Урмда Абдула", "Верблюд Абдула",
                    "Верблюд Урмда Авдола", "Верблюд Авдола"))
            .flatMap(coat -> Stream.concat(Stream.of(coat.names()),
                    Stream.of(coat.look().toLanguageKey("character"), coat.look().toLanguageKey("character", "short")))
                    .map(name -> Map.entry(normalize(name), coat)))
            .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));

    private CoatAliases() {}

    static Set<ResourceLocation> looks() {
        return NAMES.values().stream().map(Coat::look).collect(Collectors.toUnmodifiableSet());
    }

    // Input methods differ in the dot and the apostrophe they type; zh_tw's dot is U+2027.
    private static String normalize(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKC).strip()
                .replaceAll("[\u2027\u30FB\u2022\uFF65]", "\u00B7").replaceAll("[\u2018\u2019]", "'")
                .toLowerCase(Locale.ROOT);
    }

    static Optional<ResourceLocation> match(Mob mount, @Nullable Component name) {
        if (name == null) return Optional.empty();
        String key = name.getContents() instanceof TranslatableContents translation && name.getSiblings().isEmpty()
                ? translation.getKey() : name.getString();
        Coat coat = NAMES.get(normalize(key));
        return coat != null && coat.species().isInstance(mount) ? Optional.of(coat.look()) : Optional.empty();
    }
}
