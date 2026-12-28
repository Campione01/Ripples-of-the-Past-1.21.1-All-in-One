package rotp.addons.twoh;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.Price;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphTraits;
import rotp.addons.twoh.overwrite.conversion.ConversionPrices;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.FormTarget;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

/** Quotes the living-source FORM operation with the shared affordability and corpse rules. */
final class TwohLivingForms {
    /** {@code realm}: the arena the form ends with, null when it lasts. */
    record Quote(Code code, long cost, @Nullable ConversionResult result,
            @Nullable UUID realm, @Nullable Item createdItem) {
        private Quote(Code code) {
            this(code, 0, null, null, null);
        }
    }

    private TwohLivingForms() {}

    /** Whether a being would be a portal then, for a time or until that is undone. */
    static boolean isPortal(@Nullable ResultRef result) {
        return result != null && result.kind() == OverwriteWire.FormKind.BLOCK
                && PortalForm.Kind.of(BuiltInRegistries.BLOCK.byId(result.registryIndex())) != null;
    }

    /** A small portal instead of one block of it. */
    static boolean isPatch(TwohOverwriteOrder order) {
        return order.answers().patch();
    }

    /**
     * What the target gets of what was asked: a time past the server's longest, or past what his parts allow him on himself as a
     * thing, is shortened.
     */
    static FormAnswers granted(ServerPlayer caster, LivingEntity target, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order, ConversionResult result) {
        Map<String, Double> own = target == caster && result.kind() != ConversionResult.Kind.CREATURE
                ? TwohCorpseLimits.limitsFor(caster, definition).values() : Map.of();
        return order.answers().withSeconds(TwohCorpseLimits.formSeconds(own, order.answers().seconds(),
                TwohConfig.value(TwohConfig.FORM_MAX_SECONDS)));
    }

    static Quote quote(ServerPlayer caster, LivingEntity target, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order) {
        var selection = order.resultRef();
        if (selection == null) return new Quote(Code.WRONG_TARGET);
        var result = ConversionResult.fromWire(caster.serverLevel(), selection).orElse(null);
        if (result == null) return new Quote(Code.FORM_FORBIDDEN);
        if (order.answers().looksOnly()) return TwohLooks.quote(caster, target, definition, order, result);
        var status = status(caster, target, definition, order, result);
        if (status != Code.OK) return new Quote(status);
        status = code(ConversionService.refusal(caster, target, result, order.answers(), () -> true));
        if (status != Code.OK) return new Quote(status);

        var formula = TwohOverwriteView.cost();
        var kind = TwohOverwriteView.livingKind(caster, target);
        double maxHealth = target.getMaxHealth();
        double multiplier = TwohOverwriteView.multiplier();
        var type = result.entityType().orElse(null);
        var values = TwohItemScarcity.payload(caster.server);
        double scarcity = switch (result.kind()) {
            case CREATURE, OBJECT -> value(values.entityTypes(), selection.registryIndex(), 5);
            case BLOCK -> value(values.blocks(), selection.registryIndex(), 3);
            case ITEM -> value(values.items(), selection.registryIndex(), 1);
        };
        double time = OverwriteCost.timeFactor(20L * granted(caster, target, definition, order, result).seconds(), caster != target);
        var realm = RealmPricing.written(caster, definition.realmPrice(), target, null, order.permanent());
        UUID arena = realm.binding().orElse(null);

        if (isPortal(selection)) {
            Price price = ConversionPrices.portal(formula, kind, target.getHealth(), maxHealth, scarcity, isPatch(order), time,
                    multiplier);
            return new Quote(Code.OK, price.times(realm.factor()).souls(), result, arena, null);
        }

        if (target instanceof ServerPlayer && result.kind() == ConversionResult.Kind.CREATURE) {
            Price price = ConversionPrices.morph(formula, kind, target.getHealth(), maxHealth, type,
                    ConversionMorphTraits.flies(caster, type), scarcity, time, multiplier);
            return new Quote(Code.OK, price.times(realm.factor()).souls(), result, arena, null);
        }

        Item item = createdItem(result);
        Price creation = item == null ? null : new Price(
                ItemCreation.price(caster, item, 1, TwohItemScarcity.value(caster.server, item)), true);
        double resultFactor = result.kind() == ConversionResult.Kind.CREATURE ? resultFactor(caster, formula, type) : 1.0;
        Price price = ConversionPrices.vesselOrCreature(formula, kind, target.getHealth(), maxHealth, result,
                scarcity, resultFactor, time, multiplier, creation);
        return new Quote(Code.OK, price.times(realm.factor()).souls(), result, arena, item);
    }

    static Code status(ServerPlayer caster, LivingEntity target, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order, ConversionResult result) {
        if (target == caster && result.kind() != ConversionResult.Kind.CREATURE) return ownStatus(caster, definition, order, result);
        var params = TwohCorpseLimits.formParams(FormTarget.ENTITY, targetKind(result),
                target instanceof ServerPlayer, order.magnitude(), 1);
        var decision = TwohCorpseLimits.check(caster, definition, params);
        if (decision.status() == TwohCorpseLimits.Status.DENY) {
            return switch (decision.requirement().rejection()) {
                case CORPSE_PART_REQUIRED -> Code.CORPSE_PART_REQUIRED;
                case CORPSE_SPINE_AND_THREE_REQUIRED -> Code.CORPSE_SPINE_AND_THREE_REQUIRED;
                case CORPSE_ALL_NINE_REQUIRED -> Code.CORPSE_ALL_NINE_REQUIRED;
            };
        }
        if (decision.params().targetCount() < 1) return Code.NO_PERMISSION;
        var limits = TwohCorpseLimits.limitsFor(caster, definition);
        if (!(target instanceof ServerPlayer)) {
            var source = creatureStatus(caster, limits, target.getType());
            // the parts lift the scarcity of what he may change as well as that of what it becomes
            if (source != Code.OK) return Code.CORPSE_SPINE_AND_THREE_REQUIRED;
        }
        if (result.kind() == ConversionResult.Kind.CREATURE) {
            var type = result.entityType().orElse(null);
            return type == null ? Code.FORM_FORBIDDEN : creatureStatus(caster, limits, type);
        }
        if (isForbidden(result)) return Code.FORM_FORBIDDEN;
        Item item = createdItem(result);
        return itemStatus(item == null ? null : ItemCreation.releaseRefusal(caster, item, 1));
    }

    /**
     * A thing he makes of himself he can make from the start: of what he has owned, and rare ones with the left arm, as when he
     * changes a block. Fire, fluids, portals and what has no item need nothing. A small portal and more time come with the parts.
     */
    private static Code ownStatus(ServerPlayer caster, OverwriteOperationDefinition definition, TwohOverwriteOrder order,
            ConversionResult result) {
        if (isPortal(order.resultRef())) {
            return isPatch(order) && !TwohCorpseLimits.portalPatch(TwohCorpseLimits.limitsFor(caster, definition).values())
                    ? Code.CORPSE_PART_REQUIRED : Code.OK;
        }
        if (isForbidden(result)) return Code.FORM_FORBIDDEN;
        Item item = createdItem(result);
        return itemStatus(item == null ? null : TwohItemForms.changeRefusal(caster, item, 1));
    }

    private static boolean isForbidden(ConversionResult result) {
        return result.blockState().filter(state -> state.is(TwohBlockForms.FORM_FORBIDDEN)
                && PortalForm.Kind.of(state.getBlock()) == null).isPresent();
    }

    private static Code itemStatus(@Nullable ItemCreation.Refusal refused) {
        if (refused == null) return Code.OK;
        return switch (refused) {
            case NOT_OWNED -> Code.NOT_OWNED;
            case TOO_RARE -> Code.TOO_RARE;
            case SPECIAL -> Code.SPECIAL;
            case FORM_FORBIDDEN -> Code.FORM_FORBIDDEN;
            case INVALID_COUNT -> Code.WRONG_TARGET;
        };
    }

    static Code creatureStatus(ServerPlayer caster, OverwriteOperationDefinition definition, EntityType<?> type) {
        return creatureStatus(caster, TwohCorpseLimits.limitsFor(caster, definition), type);
    }

    private static Code creatureStatus(ServerPlayer caster, Limits limits, EntityType<?> type) {
        if (BossLikeEntities.is(type)) {
            return limits.number("boss", 1) == 0 ? Code.CORPSE_SPINE_AND_THREE_REQUIRED : Code.OK;
        }
        double scarcity = TwohItemScarcity.entityValue(caster.server, EntityType.getKey(type));
        return scarcity <= limits.number("max_creature_scarcity", Double.MAX_VALUE) ? Code.OK : Code.TOO_RARE;
    }

    static Code code(ResultCode result) {
        return switch (result) {
            case SUCCESS -> Code.OK;
            case SPECIAL -> Code.SPECIAL;
            case TARGET_LOST -> Code.TARGET_LOST;
            case OFFLINE -> Code.OFFLINE;
            case ALREADY_EXISTS -> Code.ALREADY_EXISTS;
            case FORM_DECIDES -> Code.FORM_DECIDES;
            case FORM_FORBIDDEN -> Code.FORM_FORBIDDEN;
            case POSITION_UNSAFE -> Code.POSITION_UNSAFE;
            case REFUSED_PROTECTED -> Code.PROTECTED;
            default -> Code.NO_PERMISSION;
        };
    }

    private static @Nullable Item createdItem(ConversionResult result) {
        return result.itemStack().map(stack -> stack.getItem()).orElse(null);
    }

    private static FormTarget targetKind(ConversionResult result) {
        return switch (result.kind()) {
            case CREATURE -> FormTarget.ENTITY;
            case OBJECT -> FormTarget.OBJECT;
            case ITEM -> FormTarget.ITEM;
            case BLOCK -> result.blockState().map(state -> {
                if (state.is(BlockTags.FIRE)) return FormTarget.FIRE;
                return state.getFluidState().isEmpty() ? FormTarget.BLOCK : FormTarget.FLUID;
            }).orElse(FormTarget.BLOCK);
        };
    }

    private static double value(List<Double> values, int index, double fallback) {
        return index >= 0 && index < values.size() ? values.get(index) : fallback;
    }

    @SuppressWarnings("unchecked")
    static double resultFactor(ServerPlayer caster, OverwriteCost formula, EntityType<?> type) {
        var attributes = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
        double health = attributes != null && attributes.hasAttribute(Attributes.MAX_HEALTH)
                ? attributes.getValue(Attributes.MAX_HEALTH) : 1.0;
        var example = EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), caster.level());
        boolean humanoid = example instanceof LivingEntity living
                && (ReviveSnapshot.kindBitsOf(living) & ReviveSnapshot.HUMANOID) != 0;
        var kind = OverwriteCost.livingKind(BossLikeEntities.is(type), false, false,
                humanoid, type.getCategory() == MobCategory.MONSTER);
        return formula.livingFactor(kind, health, false);
    }
}
