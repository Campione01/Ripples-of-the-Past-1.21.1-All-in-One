package rotp.addons.twoh.overwrite;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.mixin.VehicleDropInvoker;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.customobjects.EntityStandVisibility;
import rotp.core.customobjects.EntityWithStandSkin;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.SummonedStand;

/** Which registered kinds of entities a change of form ends in: every creature and every thing that can be made, whoever registers it. */
public final class OverwriteEntityCatalogue {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The answers of {@link #thing}: the same on both sides, for as long as the game runs. */
    private static final Map<EntityType<?>, Optional<Item>> THINGS = new ConcurrentHashMap<>();
    private static final TagKey<EntityType<?>> STAND_PRODUCTS =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("stand_products"));
    /** A player and what belongs to one being or one skill, as a leash's knot or what somebody turns into for one kick. */
    private static final TagKey<EntityType<?>> FORBIDDEN_FORMS =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/form_forbidden"));

    private OverwriteEntityCatalogue() {}

    public static boolean standProduct(EntityType<?> type, ServerLevel level) {
        if (type == EntityType.PLAYER) {
            return false;
        }
        if (type.is(STAND_PRODUCTS)
                || type.builtInRegistryHolder().tags().anyMatch(tag -> tag.location().getPath().equals("summons"))) {
            return true;
        }
        // Reuse the core's detached type sample. Some Stands use an ordinary or no-op renderer.
        var probe = FormTrials.sample(type, level.getServer().overworld());
        return probe instanceof SummonedStand
                || probe instanceof LivingEntity && probe instanceof EntityWithStandSkin
                || probe instanceof EntityStandVisibility visible && visible.onlyVisibleToStandUsers()
                || probe instanceof DamagingEntity projectile && projectile.hasStandAbilitySource();
    }

    /** Whether a change of form can end in this kind: in a creature, or in a {@linkplain #thing thing}. */
    public static boolean formResult(EntityType<?> type, ServerLevel level) {
        if (!formKind(type, level.enabledFeatures()) || standProduct(type, level)) return false;
        var overworld = level.getServer().overworld();
        // The trial comes last: what is neither has not failed it.
        return (isCreature(type, level) || thing(type, overworld) != null || FormTrials.sample(type, overworld) == null)
                && FormTrials.makes(level.getServer(), type);
    }

    private static boolean isCreature(EntityType<?> type, ServerLevel level) {
        return LifeClassifier.of(type, level) == LifeClassifier.Verdict.LIFE;
    }

    /**
     * The item by which a player knows a thing that is no creature: the one the game gives him for it, as for a boat, a cart, a
     * frame; else what is left of a vehicle, or the item that its mod registers under the same name. Null for what nobody has
     * in his hand, as a falling block, a cloud of an effect or a mark that a mod puts down. Both sides.
     */
    @Nullable
    public static Item thing(EntityType<?> type, Level level) {
        return THINGS.computeIfAbsent(type, any -> Optional.ofNullable(picked(type, level))).orElse(null);
    }

    @Nullable
    private static Item picked(EntityType<?> type, Level level) {
        if (!type.canSerialize()) {
            return null;
        }
        try {
            var sample = FormTrials.sample(type, level);
            // what only an operator may set up is no thing of the world
            if (sample == null || sample.onlyOpCanSetNbt()) {
                return null;
            }
            var stack = sample.getPickedResult(new EntityHitResult(sample));
            Item item = stack == null ? Items.AIR : stack.getItem();
            if (item == Items.AIR && sample instanceof VehicleEntity vehicle) {
                item = ((VehicleDropInvoker) vehicle).rotpTwoh$getDropItem();
            }
            // what somebody has fired or lit is on its way and no thing to have
            if (item == Items.AIR && sample.isPickable() && !(sample instanceof TraceableEntity)) {
                item = BuiltInRegistries.ITEM.get(EntityType.getKey(type));
            }
            return item == null || item == Items.AIR || item instanceof SpawnEggItem ? null : item;
        }
        catch (RuntimeException | LinkageError e) {
            LOGGER.warn("{} does not say which item it is, no change of form ends in it", EntityType.getKey(type), e);
            return null;
        }
    }

    /**
     * Whether a body counts as a thing all the same: one that is no creature and that nothing attacks, as an armour stand or a
     * mod's mannequin. Both sides.
     */
    public static boolean isPuppet(LivingEntity body) {
        return !(body instanceof Mob || body instanceof Player || body instanceof StandEntity) && !body.attackable();
    }

    /** {@link #isPuppet(LivingEntity)} of a kind's own body. Both sides. */
    public static boolean isPuppet(EntityType<?> type, Level level) {
        return FormTrials.sample(type, level) instanceof LivingEntity body && isPuppet(body);
    }

    /** Whether using this item puts a {@linkplain #thing thing} down. Server thread; looks through all kinds. */
    public static boolean setsDown(Item item, ServerLevel level) {
        return BuiltInRegistries.ENTITY_TYPE.stream().anyMatch(type -> thing(type, level.getServer().overworld()) == item);
    }

    /** A form's kind before the tests that only the server can run. Both sides. */
    public static boolean formKind(EntityType<?> type, FeatureFlagSet enabled) {
        return type != EntityType.PLAYER && type != EntityType.ITEM && type.canSummon() && type.isEnabled(enabled)
                && !type.is(FORBIDDEN_FORMS);
    }

    public static Set<ResourceLocation> excludedKinds(ServerLevel level) {
        return BuiltInRegistries.ENTITY_TYPE.stream().filter(type -> standProduct(type, level))
                .map(EntityType::getKey).collect(Collectors.toSet());
    }

    /**
     * The kinds a change of form ends in, of those that have been tried yet ({@link FormTrials}).
     *
     * @param creatures the living ones, else the things
     */
    public static Set<ResourceLocation> offered(ServerLevel level, boolean creatures) {
        return BuiltInRegistries.ENTITY_TYPE.stream().filter(type -> FormTrials.knows(level.getServer(), type)
                && formResult(type, level) && isCreature(type, level) == creatures).map(EntityType::getKey)
                .collect(Collectors.toSet());
    }
}
