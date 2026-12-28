package rotp.addons.madeinheaven.state;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.CatVariantTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.CatVariant;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.TropicalFish;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.Markings;
import net.minecraft.world.entity.animal.horse.Variant;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.DyeColor;

/**
 * Small differences in nature (DESIGN E.3): at the cut, a share of the old universe's vanilla animals (reroll.share,
 * 25%) take another coat than their own, one they could have been born with (RerollRules). NoAI or a summons is no
 * reason to keep a mob as it is. Loaded mobs change at UniverseEvent.Cut, the
 * rest when they next load from disk; each is stamped with the epoch it has seen, so it is decided once per universe,
 * and a mob born in the new universe is stamped at birth and left as it is. Only the types in rotp_mih:rerollable
 * that have a rule here, never one in rotp_mih:never_reroll, and never a tame, named, leashed, persistent,
 * bucket-born, riding or ridden mob. ResetVariants handles the local changes around the singularity separately.
 */
public final class NatureRerollService {
    public static final TagKey<EntityType<?>> REROLLABLE =
            TagKey.create(Registries.ENTITY_TYPE, MadeInHeavenAddon.id("rerollable"));
    public static final TagKey<EntityType<?>> NEVER_REROLL =
            TagKey.create(Registries.ENTITY_TYPE, MadeInHeavenAddon.id("never_reroll"));
    static final String STAMP = MadeInHeavenAddon.MOD_ID + ":reroll_epoch";

    private static final Logger LOGGER = LogUtils.getLogger();
    @Nullable private static final MethodHandle HORSE_COAT_AND_MARKINGS = horseCoatAndMarkings();

    private NatureRerollService() {}

    /** UniverseEvent.Cut, step (f): every loaded mob of the old universe. */
    public static void onCut(MinecraftServer server, int epoch) {
        UniverseSavedData data = UniverseSavedData.get(server);
        double share = MadeInHeavenServerConfig.universe().rerollShare();
        for (ServerLevel level : server.getAllLevels()) {
            List<Entity> entities = new ArrayList<>();
            level.getAllEntities().forEach(entities::add);
            for (Entity entity : entities) {
                if (entity instanceof Mob mob) {
                    visitFromCut(mob, data, epoch, share);
                }
            }
        }
    }

    /** A mob joining a level: from disk it may be one the cut did not reach; a new one belongs to this universe. */
    public static void onJoin(Entity entity, boolean loadedFromDisk, UniverseSavedData data) {
        int epoch = data.epoch();
        if (epoch <= 0 || !(entity instanceof Mob mob)) {
            return;
        }
        if (loadedFromDisk) {
            visitFromCut(mob, data, epoch, MadeInHeavenServerConfig.universe().rerollShare());
        }
        else if (!mob.getPersistentData().contains(STAMP)) {
            mob.getPersistentData().putInt(STAMP, epoch);
        }
    }

    private static void visitFromCut(Mob mob, UniverseSavedData data, int epoch, double share) {
        if (data.exemptFromCut(mob) || data.resetOrbit.handlesVariant(mob)) {
            CompoundTag persistent = mob.getPersistentData();
            if (persistent.getInt(STAMP) < epoch) {
                persistent.putInt(STAMP, epoch);
            }
            return;
        }
        visit(mob, epoch, share);
    }

    /** Whether the mob took a new look. */
    static boolean visit(Mob mob, int epoch, double share) {
        CompoundTag persistent = mob.getPersistentData();
        if (persistent.getInt(STAMP) >= epoch) {
            return false;
        }
        persistent.putInt(STAMP, epoch);
        RerollRules.Kind kind = kindOf(mob);
        if (kind == null || !guard(mob).allows()) {
            return false;
        }
        long seed = RerollRules.seed(mob.getUUID(), epoch);
        if (!RerollRules.picked(seed, share)) {
            return false;
        }
        return changeLook(mob, kind, seed);
    }

    static boolean changeLook(Mob mob, RerollRules.Kind kind, long seed) {
        List<Holder<CatVariant>> cats = kind == RerollRules.Kind.CAT ? catVariants() : List.of();
        RerollRules.Look look = RerollRules.draw(kind, seed, currentLook(mob, cats), rabbitBiome(mob), cats.size());
        if (look == null) {
            return false;
        }
        apply(mob, look, cats);
        return true;
    }

    static RerollRules.Guard guard(Mob mob) {
        return guard(mob, mob.getType().is(REROLLABLE));
    }

    static RerollRules.Guard guard(Mob mob, boolean listed) {
        EntityType<?> type = mob.getType();
        boolean tame = mob instanceof TamableAnimal pet && pet.isTame()
                || mob instanceof AbstractHorse horse && horse.isTamed()
                || mob instanceof OwnableEntity owned && owned.getOwnerUUID() != null;
        return new RerollRules.Guard(
                listed,
                type.is(NEVER_REROLL),
                tame,
                mob.hasCustomName(),
                mob.isLeashed(),
                mob.isPersistenceRequired(),
                mob instanceof Bucketable bucketable && bucketable.fromBucket(),
                mob.isPassenger() || mob.isVehicle());
    }

    @Nullable
    static RerollRules.Kind kindOf(Mob mob) {
        if (mob instanceof Cat) {
            return RerollRules.Kind.CAT;
        }
        if (mob instanceof Horse) {
            return RerollRules.Kind.HORSE;
        }
        if (mob instanceof Llama) {
            return RerollRules.Kind.LLAMA;
        }
        if (mob instanceof Parrot) {
            return RerollRules.Kind.PARROT;
        }
        if (mob instanceof Rabbit) {
            return RerollRules.Kind.RABBIT;
        }
        if (mob instanceof Axolotl) {
            return RerollRules.Kind.AXOLOTL;
        }
        if (mob instanceof Sheep) {
            return RerollRules.Kind.SHEEP;
        }
        if (mob instanceof Panda) {
            return RerollRules.Kind.PANDA;
        }
        if (mob instanceof TropicalFish) {
            return RerollRules.Kind.TROPICAL_FISH;
        }
        return null;
    }

    /** The cat variants a cat is born with outside a full moon, in a fixed order on every server. */
    static List<Holder<CatVariant>> catVariants() {
        List<Holder<CatVariant>> variants = new ArrayList<>();
        BuiltInRegistries.CAT_VARIANT.getTag(CatVariantTags.DEFAULT_SPAWNS)
                .ifPresent(tag -> tag.forEach(variants::add));
        variants.sort(Comparator.comparing(holder -> holder.unwrapKey()
                .map(key -> key.location().toString()).orElse("")));
        return variants;
    }

    /** The mob's look now, in the terms of RerollRules.Look; {@code cats} as catVariants() gives them, for a cat. */
    @Nullable
    static RerollRules.Look currentLook(Mob mob, List<Holder<CatVariant>> cats) {
        if (mob instanceof Cat cat) {
            var own = cat.getVariant().unwrapKey();
            for (int i = 0; i < cats.size(); i++) {
                if (own.isPresent() && own.equals(cats.get(i).unwrapKey())) {
                    return RerollRules.Look.at(i);
                }
            }
            return RerollRules.Look.at(-1);
        }
        if (mob instanceof Horse horse) {
            return RerollRules.Look.of(horse.getVariant().name(), horse.getMarkings().name());
        }
        if (mob instanceof Llama llama) {
            return RerollRules.Look.of(llama.getVariant().name());
        }
        if (mob instanceof Parrot parrot) {
            return RerollRules.Look.of(parrot.getVariant().name());
        }
        if (mob instanceof Rabbit rabbit) {
            return RerollRules.Look.of(rabbit.getVariant().name());
        }
        if (mob instanceof Axolotl axolotl) {
            return RerollRules.Look.of(axolotl.getVariant().name());
        }
        if (mob instanceof Sheep sheep) {
            return RerollRules.Look.of(sheep.getColor().name());
        }
        if (mob instanceof Panda panda) {
            return RerollRules.Look.of(panda.getMainGene().name(), panda.getHiddenGene().name());
        }
        if (mob instanceof TropicalFish fish) {
            int common = -1;
            for (int i = 0; i < TropicalFish.COMMON_VARIANTS.size(); i++) {
                TropicalFish.Variant variant = TropicalFish.COMMON_VARIANTS.get(i);
                if (variant.pattern() == fish.getVariant() && variant.baseColor() == fish.getBaseColor()
                        && variant.patternColor() == fish.getPatternColor()) {
                    common = i;
                    break;
                }
            }
            return new RerollRules.Look(null, null, common, fish.getVariant().ordinal(),
                    fish.getBaseColor().ordinal(), fish.getPatternColor().ordinal());
        }
        return null;
    }

    static RerollRules.RabbitBiome rabbitBiome(Mob mob) {
        if (!(mob instanceof Rabbit)) {
            return RerollRules.RabbitBiome.OTHER;
        }
        var biome = mob.level().getBiome(mob.blockPosition());
        if (biome.is(BiomeTags.SPAWNS_WHITE_RABBITS)) {
            return RerollRules.RabbitBiome.WHITE;
        }
        return biome.is(BiomeTags.SPAWNS_GOLD_RABBITS) ? RerollRules.RabbitBiome.GOLD : RerollRules.RabbitBiome.OTHER;
    }

    private static void apply(Mob mob, RerollRules.Look look, List<Holder<CatVariant>> cats) {
        if (mob instanceof Cat cat) {
            cat.setVariant(cats.get(look.index()));
        }
        else if (mob instanceof Horse horse) {
            setHorse(horse, Variant.valueOf(look.first()), Markings.valueOf(look.second()));
        }
        else if (mob instanceof Llama llama) {
            llama.setVariant(Llama.Variant.valueOf(look.first()));
        }
        else if (mob instanceof Parrot parrot) {
            parrot.setVariant(Parrot.Variant.valueOf(look.first()));
        }
        else if (mob instanceof Rabbit rabbit) {
            rabbit.setVariant(Rabbit.Variant.valueOf(look.first()));
        }
        else if (mob instanceof Axolotl axolotl) {
            axolotl.setVariant(Axolotl.Variant.valueOf(look.first()));
        }
        else if (mob instanceof Sheep sheep) {
            sheep.setColor(DyeColor.valueOf(look.first()));
        }
        else if (mob instanceof Panda panda) {
            setPanda(panda, Panda.Gene.valueOf(look.first()), Panda.Gene.valueOf(look.second()));
        }
        else if (mob instanceof TropicalFish fish) {
            TropicalFish.Variant variant = look.index() >= 0
                    ? TropicalFish.COMMON_VARIANTS.get(look.index())
                    : new TropicalFish.Variant(TropicalFish.Pattern.values()[look.pattern()],
                            DyeColor.values()[look.base()], DyeColor.values()[look.patternColour()]);
            // the one public way to the packed variant; a tag with only it changes nothing else
            CompoundTag bucket = new CompoundTag();
            bucket.putInt(TropicalFish.BUCKET_VARIANT_TAG, variant.getPackedId());
            fish.loadFromBucketTag(bucket);
        }
    }

    static void setHorse(Horse horse, Variant coat, Markings markings) {
        if (HORSE_COAT_AND_MARKINGS != null) {
            try {
                HORSE_COAT_AND_MARKINGS.invoke(horse, coat, markings);
                return;
            }
            catch (Throwable failure) {
                LOGGER.warn("Could not set a horse's markings; only its coat changes", failure);
            }
        }
        horse.setVariant(coat);
    }

    // The genes decide a panda's health and speed (Panda.setAttributes lowers them for weak and lazy ones only).
    private static void setPanda(Panda panda, Panda.Gene main, Panda.Gene hidden) {
        panda.setMainGene(main);
        panda.setHiddenGene(hidden);
        var defaults = DefaultAttributes.getSupplier(EntityType.PANDA);
        panda.getAttribute(Attributes.MAX_HEALTH).setBaseValue(defaults.getBaseValue(Attributes.MAX_HEALTH));
        panda.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(defaults.getBaseValue(Attributes.MOVEMENT_SPEED));
        panda.setAttributes();
        if (panda.getHealth() > panda.getMaxHealth()) {
            panda.setHealth(panda.getMaxHealth());
        }
    }

    // Horse's coat-and-markings setter is private; NeoForge runs with Mojang's names.
    @Nullable
    private static MethodHandle horseCoatAndMarkings() {
        try {
            var method = Horse.class.getDeclaredMethod("setVariantAndMarkings", Variant.class, Markings.class);
            method.setAccessible(true);
            return MethodHandles.lookup().unreflect(method);
        }
        catch (ReflectiveOperationException | RuntimeException failure) {
            LOGGER.warn("Horse.setVariantAndMarkings is not reachable; re-rolled horses keep their markings", failure);
            return null;
        }
    }
}
