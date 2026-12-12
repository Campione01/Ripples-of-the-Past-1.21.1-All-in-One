package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.FormKind;
import rotp.addons.twoh.overwrite.OverwriteCost.Price;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.conversion.ConversionPrices;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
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
    record Quote(Code code, long cost, @Nullable ConversionResult result,
            @Nullable UUID realm, @Nullable Item createdItem) {
        private Quote(Code code) {
            this(code, 0, null, null, null);
        }
    }

    private TwohLivingForms() {}

    static Quote quote(ServerPlayer caster, LivingEntity target, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order) {
        var selection = order.resultRef();
        if (selection == null) return new Quote(Code.WRONG_TARGET);
        var result = ConversionResult.fromWire(caster.serverLevel(), selection).orElse(null);
        if (result == null) return new Quote(Code.FORM_FORBIDDEN);
        var status = status(caster, target, definition, order, result);
        if (status != Code.OK) return new Quote(status);
        status = code(ConversionService.refusal(caster, target, result, () -> true));
        if (status != Code.OK) return new Quote(status);

        var formula = TwohOverwriteView.cost();
        var kind = TwohOverwriteView.livingKind(ReviveSnapshot.kindBitsOf(target));
        double maxHealth = target.getMaxHealth();
        double multiplier = TwohOverwriteView.multiplier();
        var type = result.entityType().orElse(null);
        var values = TwohItemScarcity.payload(caster.server);
        double scarcity = switch (result.kind()) {
            case CREATURE, OBJECT -> value(values.entityTypes(), selection.registryIndex(), 5);
            case BLOCK -> value(values.blocks(), selection.registryIndex(), 3);
            case ITEM -> value(values.items(), selection.registryIndex(), 1);
        };

        if (target instanceof ServerPlayer && result.kind() == ConversionResult.Kind.CREATURE) {
            long souls = ConversionPrices.morph(formula, kind, maxHealth, caster == target, type, scarcity, multiplier).souls();
            return new Quote(Code.OK, souls, result, null, null);
        }

        Item item = createdItem(result);
        Price creation = item == null ? null : new Price(
                ItemCreation.price(caster, item, 1, TwohItemScarcity.value(caster.server, item)), true);
        FormKind formKind = switch (result.kind()) {
            case CREATURE -> FormKind.LIFE;
            case OBJECT -> FormKind.OBJECT;
            case ITEM -> FormKind.ITEM;
            case BLOCK -> FormKind.MATTER;
        };
        var realm = RealmPricing.formCreation(caster, target, formKind, order.permanent());
        double resultFactor = result.kind() == ConversionResult.Kind.CREATURE ? resultFactor(caster, formula, type) : 1.0;
        long souls = ConversionPrices.vesselOrCreature(formula, kind, target.getHealth(), maxHealth, result,
                scarcity, resultFactor, realm.factor(), multiplier, creation).souls();
        return new Quote(Code.OK, souls, result, realm.binding().orElse(null), item);
    }

    static Code status(ServerPlayer caster, LivingEntity target, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order, ConversionResult result) {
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
            if (source != Code.OK) return source;
        }
        if (result.kind() == ConversionResult.Kind.CREATURE) {
            var type = result.entityType().orElse(null);
            return type == null ? Code.FORM_FORBIDDEN : creatureStatus(caster, limits, type);
        }
        Item item = createdItem(result);
        var refused = item == null ? null : ItemCreation.releaseRefusal(caster, item, 1);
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
            case FORM_FORBIDDEN -> Code.FORM_FORBIDDEN;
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
