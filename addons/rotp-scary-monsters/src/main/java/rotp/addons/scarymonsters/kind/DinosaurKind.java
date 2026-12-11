package rotp.addons.scarymonsters.kind;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.phys.Vec3;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;

/**
 * One kind of dinosaur a Scary Monsters user can make, read from {@code data/<ns>/dinosaur_kind/<id>.json}. Its size
 * classes are the source sizes it can be made from; its stats multiply the size class's config values.
 */
public record DinosaurKind(
        ResourceLocation id,
        KindList list,
        Body body,
        Set<ScaryDinosaurType> sizes,
        ResourceLocation model,
        @Nullable EntityDimensions dimensions,
        double health,
        double attack,
        double speed,
        double armor,
        int weight,
        boolean rideable,
        Instinct instinct,
        Profile profile) {
    /** The bounds of the variants a client is told (the names are short ids). */
    private static final int MAX_VARIANTS = 64;
    private static final int MAX_VARIANT_LENGTH = 64;

    /**
     * Living sources and objects (non-living entities, blocks, items) have separate kinds (owner, 2026-11-25); the
     * attack-born kinds (design 0.6.13) are made only from a turned ranged attack, never picked at random or chosen.
     */
    public enum KindList { LIVING, OBJECT, ATTACK }

    /** A flying source becomes a flying kind (the pterosaurs), an aquatic one an aquatic kind. */
    public enum Body { GROUND, FLYING, AQUATIC }

    /** Where a kind lives (design 0.6.1); its body's by default. */
    public enum Habitat {
        LAND, AIR, WATER, AMPHIBIOUS;

        public static Habitat of(Body body) {
            return switch (body) {
                case GROUND -> LAND;
                case FLYING -> AIR;
                case AQUATIC -> WATER;
            };
        }
    }

    /** How rare a kind is: its weight in a random pick unless it gives one (4, 2, 1), and its bite infection bonus. */
    public enum Rarity {
        COMMON(4), UNCOMMON(2), RARE(1);

        private final int weight;

        Rarity(int weight) {
            this.weight = weight;
        }

        public int weight() {
            return weight;
        }
    }

    /**
     * A kind's place in the taxonomy (design 0.6, KINDS-v2): habitat, rarity, body-plan animation family, the source
     * classes it is made for, backpack slots by size class, its own orders, its variants by source (the first is the
     * default; art v3), a bite infection chance in percent that overrides the one by size and rarity (null: none), and
     * the source colour's rules by bone (KindTint; empty: the whole model).
     */
    public static final ResourceLocation DEFAULT_CRUMBLE_BLOCK = ResourceLocation.withDefaultNamespace("gravel");

    /**
     * How often a melee swing shows the bite and how often the strike (CONTROLLER-SPEC 4; visual only, the damage is the
     * same): weights, even when the kind gives none. A kind whose model has no bite clip always strikes.
     */
    public record Melee(int bite, int attack) {
        public static final Melee EVEN = new Melee(1, 1);
        static final int MAX_WEIGHT = 100;

        public Melee {
            if (bite < 0 || attack < 0 || bite > MAX_WEIGHT || attack > MAX_WEIGHT || bite + attack == 0) {
                throw new IllegalArgumentException("melee: weights from 0 to " + MAX_WEIGHT + ", not both 0");
            }
        }
    }

    public record Profile(Habitat habitat, Rarity rarity, String family, Set<SourceClass> classes,
            Map<ScaryDinosaurType, Integer> backpack, List<ResourceLocation> orders, List<String> variants,
            @Nullable Double infection, Map<String, String> tint, List<Vec3> seats, ResourceLocation crumbleBlock,
            List<String> morphs, Melee melee) {
        public Profile {
            if (melee == null) throw new IllegalArgumentException("melee: missing weights");
            classes = classes.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(classes));
            tint = Map.copyOf(tint);
            seats = List.copyOf(seats);
            if (seats.size() > 2) throw new IllegalArgumentException("seats: at most two seats");
            for (Vec3 seat : seats) {
                if (!(Math.abs(seat.x) <= 16 && Math.abs(seat.y) <= 16 && Math.abs(seat.z) <= 16)) {
                    throw new IllegalArgumentException("seat coordinates must be finite and within 16 blocks");
                }
            }
            if (tint.size() > KindTint.MAX_BONES) throw new IllegalArgumentException("tint: too many bones");
            for (Map.Entry<String, String> rule : tint.entrySet()) {
                if (rule.getKey().isEmpty() || rule.getKey().length() > KindTint.MAX_NAME) {
                    throw new IllegalArgumentException("tint: bad bone name " + rule.getKey());
                }
                if (!KindTint.valid(rule.getValue())) throw new IllegalArgumentException("tint: unknown rule " + rule.getValue());
            }
            backpack = Map.copyOf(backpack);
            orders = List.copyOf(orders);
            variants = List.copyOf(variants);
            morphs = List.copyOf(morphs);
            if (morphs.size() > MAX_VARIANTS || Set.copyOf(morphs).size() != morphs.size()) {
                throw new IllegalArgumentException("morphs: too many or duplicate names");
            }
            for (String morph : morphs) {
                if (!morph.matches("[a-z0-9_]+") || morph.length() > MAX_VARIANT_LENGTH) {
                    throw new IllegalArgumentException("morphs: bad name " + morph);
                }
            }
            for (String variant : variants) {
                if (!variant.matches("[a-z0-9_]+")) throw new IllegalArgumentException("variants: bad name " + variant);
            }
            for (int slots : backpack.values()) {
                if (slots < 0) throw new IllegalArgumentException("backpack slots must not be negative");
            }
            if (infection != null && !(infection >= 0.0D && infection <= 100.0D)) {
                throw new IllegalArgumentException("infection must be a percentage from 0 to 100");
            }
        }

        public Profile(Habitat habitat, Rarity rarity, String family, Set<SourceClass> classes,
                Map<ScaryDinosaurType, Integer> backpack, List<ResourceLocation> orders, List<String> variants,
                @Nullable Double infection, Map<String, String> tint, List<Vec3> seats, ResourceLocation crumbleBlock,
                List<String> morphs) {
            this(habitat, rarity, family, classes, backpack, orders, variants, infection, tint, seats, crumbleBlock,
                    morphs, Melee.EVEN);
        }

        public Profile(Habitat habitat, Rarity rarity, String family, Set<SourceClass> classes,
                Map<ScaryDinosaurType, Integer> backpack, List<ResourceLocation> orders, List<String> variants,
                @Nullable Double infection, Map<String, String> tint, List<Vec3> seats) {
            this(habitat, rarity, family, classes, backpack, orders, variants, infection, tint,
                    seats, DEFAULT_CRUMBLE_BLOCK, List.of());
        }

        public Profile(Habitat habitat, Rarity rarity, String family, Set<SourceClass> classes,
                Map<ScaryDinosaurType, Integer> backpack, List<ResourceLocation> orders, List<String> variants,
                @Nullable Double infection, Map<String, String> tint) {
            this(habitat, rarity, family, classes, backpack, orders, variants, infection, tint, List.of());
        }

        /** A profile whose source colour covers the whole model. */
        public Profile(Habitat habitat, Rarity rarity, String family, Set<SourceClass> classes,
                Map<ScaryDinosaurType, Integer> backpack, List<ResourceLocation> orders, List<String> variants,
                @Nullable Double infection) {
            this(habitat, rarity, family, classes, backpack, orders, variants, infection, Map.of());
        }

        public static Profile of(Body body) {
            return new Profile(Habitat.of(body), Rarity.COMMON, "", Set.of(), Map.of(), List.of(), List.of(), null);
        }

        public int backpackSlots(ScaryDinosaurType size) {
            return backpack.getOrDefault(size, 0);
        }
    }

    /** What a kind's instinct lets it hunt; who it hunts is further bounded by {@link Instinct#hunts}. */
    public enum Target { ANIMALS, AQUATIC, MONSTERS, PLAYERS }

    public record Instinct(Set<ScaryDinosaurType> hunts, Set<Target> targets, boolean pack) {
        public static final Instinct NONE = new Instinct(Set.of(), Set.of(), false);

        public Instinct {
            hunts = hunts.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(hunts));
            targets = targets.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(targets));
        }

        public boolean active() {
            return !hunts.isEmpty() && !targets.isEmpty();
        }
    }

    public DinosaurKind {
        if (sizes.isEmpty()) throw new IllegalArgumentException("a kind needs at least one size class");
        sizes = Set.copyOf(EnumSet.copyOf(sizes));
        if (weight < 0) throw new IllegalArgumentException("weight must not be negative");
        if (!(health > 0.0D) || !(attack >= 0.0D) || !(speed >= 0.0D) || !(armor >= 0.0D)) {
            throw new IllegalArgumentException("stats must be health > 0 and attack, speed, armor >= 0");
        }
    }

    /** A kind of the first part-2 builds, before the taxonomy: habitat by body, common, no classes. */
    public DinosaurKind(ResourceLocation id, KindList list, Body body, Set<ScaryDinosaurType> sizes,
            ResourceLocation model, @Nullable EntityDimensions dimensions, double health, double attack, double speed,
            double armor, int weight, boolean rideable, Instinct instinct) {
        this(id, list, body, sizes, model, dimensions, health, attack, speed, armor, weight, rideable, instinct,
                Profile.of(body));
    }

    public boolean fits(ScaryDinosaurType size) {
        return sizes.contains(size);
    }

    public String translationKey() {
        return "dinosaur_kind." + id.getNamespace() + "." + id.getPath();
    }

    public static DinosaurKind parse(ResourceLocation id, JsonObject json) {
        KindList list = constant(KindList.class, string(json, "list", "living"), "list");
        Body body = constant(Body.class, string(json, "body", "ground"), "body");
        Set<ScaryDinosaurType> sizes = sizes(json.get("sizes"), "sizes");
        String model = string(json, "model", null);
        if (model == null) throw new IllegalArgumentException("model is missing");
        EntityDimensions dimensions = null;
        if (json.has("dimensions")) {
            JsonArray box = json.getAsJsonArray("dimensions");
            if (box.size() != 2) throw new IllegalArgumentException("dimensions must be [width, height]");
            float width = box.get(0).getAsFloat();
            float height = box.get(1).getAsFloat();
            if (!(width > 0.0F) || !(height > 0.0F)) throw new IllegalArgumentException("dimensions must be positive");
            dimensions = EntityDimensions.scalable(width, height);
        }
        Instinct instinct = Instinct.NONE;
        if (json.has("instinct")) {
            JsonObject data = json.getAsJsonObject("instinct");
            Set<Target> targets = EnumSet.noneOf(Target.class);
            if (data.has("targets")) {
                for (JsonElement element : data.getAsJsonArray("targets")) {
                    targets.add(constant(Target.class, element.getAsString(), "instinct.targets"));
                }
            }
            instinct = new Instinct(data.has("hunts") ? sizes(data.get("hunts"), "instinct.hunts") : Set.of(), targets,
                    data.has("pack") && data.get("pack").getAsBoolean());
        }
        Profile profile = profile(json, body);
        return new DinosaurKind(id, list, body, sizes, ResourceLocation.parse(model), dimensions,
                number(json, "health", 1.0D), number(json, "attack", 1.0D), number(json, "speed", 1.0D),
                number(json, "armor", 0.0D), json.has("weight") ? json.get("weight").getAsInt() : profile.rarity().weight(),
                json.has("rideable") && json.get("rideable").getAsBoolean(), instinct, profile);
    }

    private static Profile profile(JsonObject json, Body body) {
        Habitat habitat = json.has("habitat") ? constant(Habitat.class, json.get("habitat").getAsString(), "habitat")
                : Habitat.of(body);
        Rarity rarity = constant(Rarity.class, string(json, "rarity", "common"), "rarity");
        Set<SourceClass> classes = EnumSet.noneOf(SourceClass.class);
        if (json.has("classes")) {
            for (JsonElement element : json.getAsJsonArray("classes")) {
                classes.add(constant(SourceClass.class, element.getAsString(), "classes"));
            }
        }
        Map<ScaryDinosaurType, Integer> backpack = new EnumMap<>(ScaryDinosaurType.class);
        if (json.has("backpack")) {
            JsonObject slots = json.getAsJsonObject("backpack");
            for (String size : slots.keySet()) backpack.put(size(size, "backpack"), slots.get(size).getAsInt());
        }
        List<ResourceLocation> orders = new ArrayList<>();
        if (json.has("orders")) {
            for (JsonElement element : json.getAsJsonArray("orders")) {
                String order = element.getAsString();
                orders.add(order.contains(":") ? ResourceLocation.parse(order)
                        : ResourceLocation.fromNamespaceAndPath("scary_monsters", order));
            }
        }
        List<String> variants = new ArrayList<>();
        if (json.has("variants")) {
            for (JsonElement element : json.getAsJsonArray("variants")) variants.add(element.getAsString());
        }
        List<String> morphs = new ArrayList<>();
        if (json.has("morphs")) {
            for (JsonElement element : json.getAsJsonArray("morphs")) morphs.add(element.getAsString());
        }
        Double infection = json.has("infection") ? json.get("infection").getAsDouble() : null;
        Map<String, String> tint = new java.util.LinkedHashMap<>();
        if (json.has("tint")) {
            JsonObject rules = json.getAsJsonObject("tint");
            for (String bone : rules.keySet()) tint.put(bone, rules.get(bone).getAsString());
        }
        return new Profile(habitat, rarity, string(json, "family", ""), classes, backpack, orders, variants, infection,
                tint, parseSeats(json), json.has("crumbleBlock")
                        ? ResourceLocation.parse(json.get("crumbleBlock").getAsString()) : DEFAULT_CRUMBLE_BLOCK, morphs,
                parseMelee(json));
    }

    private static Melee parseMelee(JsonObject json) {
        if (!json.has("melee")) return Melee.EVEN;
        JsonObject weights = json.getAsJsonObject("melee");
        for (String key : weights.keySet()) {
            if (!key.equals("bite") && !key.equals("attack")) throw new IllegalArgumentException("melee: unknown clip " + key);
        }
        return new Melee(weights.has("bite") ? weights.get("bite").getAsInt() : 0,
                weights.has("attack") ? weights.get("attack").getAsInt() : 0);
    }

    private static List<Vec3> parseSeats(JsonObject json) {
        Vec3 primary = json.has("seat") ? parseSeat(json.getAsJsonArray("seat")) : null;
        if (!json.has("seats")) return primary == null ? List.of() : List.of(primary);
        JsonArray all = json.getAsJsonArray("seats");
        if (all.size() != 2) throw new IllegalArgumentException("seats: expected the two seat positions");
        Vec3 first = parseSeat(all.get(0).getAsJsonArray());
        if (primary != null && !first.equals(primary)) throw new IllegalArgumentException("seat must match the first seats entry");
        return List.of(first, parseSeat(all.get(1).getAsJsonArray()));
    }

    private static Vec3 parseSeat(JsonArray values) {
        if (values.size() != 3) throw new IllegalArgumentException("seat must be [x, y, z]");
        return new Vec3(values.get(0).getAsDouble(), values.get(1).getAsDouble(), values.get(2).getAsDouble());
    }

    /**
     * What a client needs: id, list, body, sizes, model, box, habitat, rarity, variants, morphs, seats, tint rules and
     * melee weights. The rest stays on the server.
     */
    public void write(FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(id);
        buffer.writeEnum(list);
        buffer.writeEnum(body);
        int mask = 0;
        for (ScaryDinosaurType size : sizes) mask |= 1 << size.ordinal();
        buffer.writeVarInt(mask);
        buffer.writeResourceLocation(model);
        buffer.writeBoolean(dimensions != null);
        if (dimensions != null) {
            buffer.writeFloat(dimensions.width());
            buffer.writeFloat(dimensions.height());
        }
        buffer.writeBoolean(rideable);
        buffer.writeEnum(profile.habitat());
        buffer.writeEnum(profile.rarity());
        buffer.writeVarInt(profile.variants().size());
        for (String variant : profile.variants()) buffer.writeUtf(variant, MAX_VARIANT_LENGTH);
        buffer.writeVarInt(profile.tint().size());
        for (Map.Entry<String, String> rule : profile.tint().entrySet()) {
            buffer.writeUtf(rule.getKey(), KindTint.MAX_NAME);
            buffer.writeUtf(rule.getValue(), KindTint.MAX_NAME);
        }
        buffer.writeVarInt(profile.seats().size());
        for (Vec3 seat : profile.seats()) {
            buffer.writeDouble(seat.x);
            buffer.writeDouble(seat.y);
            buffer.writeDouble(seat.z);
        }
        buffer.writeVarInt(profile.morphs().size());
        for (String morph : profile.morphs()) buffer.writeUtf(morph, MAX_VARIANT_LENGTH);
        buffer.writeVarInt(profile.melee().bite());
        buffer.writeVarInt(profile.melee().attack());
    }

    public static DinosaurKind read(FriendlyByteBuf buffer) {
        ResourceLocation id = buffer.readResourceLocation();
        KindList list = buffer.readEnum(KindList.class);
        Body body = buffer.readEnum(Body.class);
        int mask = buffer.readVarInt();
        Set<ScaryDinosaurType> sizes = EnumSet.noneOf(ScaryDinosaurType.class);
        for (ScaryDinosaurType size : ScaryDinosaurType.values()) {
            if ((mask & 1 << size.ordinal()) != 0) sizes.add(size);
        }
        ResourceLocation model = buffer.readResourceLocation();
        EntityDimensions dimensions = buffer.readBoolean()
                ? EntityDimensions.scalable(buffer.readFloat(), buffer.readFloat()) : null;
        boolean rideable = buffer.readBoolean();
        Habitat habitat = buffer.readEnum(Habitat.class);
        Rarity rarity = buffer.readEnum(Rarity.class);
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_VARIANTS) throw new IllegalArgumentException("variants: " + count);
        List<String> variants = new ArrayList<>();
        for (int i = 0; i < count; i++) variants.add(buffer.readUtf(MAX_VARIANT_LENGTH));
        int rules = buffer.readVarInt();
        if (rules < 0 || rules > KindTint.MAX_BONES) throw new IllegalArgumentException("tint: " + rules);
        Map<String, String> tint = new java.util.LinkedHashMap<>();
        for (int i = 0; i < rules; i++) tint.put(buffer.readUtf(KindTint.MAX_NAME), buffer.readUtf(KindTint.MAX_NAME));
        int seatCount = buffer.readVarInt();
        if (seatCount < 0 || seatCount > 2) throw new IllegalArgumentException("seats: " + seatCount);
        List<Vec3> seats = new ArrayList<>(seatCount);
        for (int i = 0; i < seatCount; i++) seats.add(new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()));
        int morphCount = buffer.readVarInt();
        if (morphCount < 0 || morphCount > MAX_VARIANTS) throw new IllegalArgumentException("morphs: " + morphCount);
        List<String> morphs = new ArrayList<>(morphCount);
        for (int i = 0; i < morphCount; i++) morphs.add(buffer.readUtf(MAX_VARIANT_LENGTH));
        Melee melee = new Melee(buffer.readVarInt(), buffer.readVarInt());
        return new DinosaurKind(id, list, body, sizes, model, dimensions, 1.0D, 1.0D, 1.0D, 0.0D, 1, rideable,
                Instinct.NONE, new Profile(habitat, rarity, "", Set.of(), Map.of(), List.of(), variants, null, tint,
                        seats, DEFAULT_CRUMBLE_BLOCK, morphs, melee));
    }

    private static Set<ScaryDinosaurType> sizes(@Nullable JsonElement element, String field) {
        if (element == null || !element.isJsonArray()) throw new IllegalArgumentException(field + " must be a list");
        Set<ScaryDinosaurType> sizes = EnumSet.noneOf(ScaryDinosaurType.class);
        for (JsonElement entry : element.getAsJsonArray()) sizes.add(size(entry.getAsString(), field));
        return sizes;
    }

    private static ScaryDinosaurType size(String value, String field) {
        return switch (value) {
            case "small" -> ScaryDinosaurType.SMALL;
            case "medium" -> ScaryDinosaurType.MEDIUM;
            case "large" -> ScaryDinosaurType.LARGE;
            default -> throw new IllegalArgumentException(field + ": unknown size " + value);
        };
    }

    private static <E extends Enum<E>> E constant(Class<E> type, String value, String field) {
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException(field + ": unknown value " + value);
        }
    }

    @Nullable
    private static String string(JsonObject json, String field, @Nullable String fallback) {
        return json.has(field) ? json.get(field).getAsString() : fallback;
    }

    private static double number(JsonObject json, String field, double fallback) {
        return json.has(field) ? json.get(field).getAsDouble() : fallback;
    }
}
