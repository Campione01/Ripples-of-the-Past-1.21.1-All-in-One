package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWire.MAX_WORLD_RULES;
import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

import java.util.List;
import org.jetbrains.annotations.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Rules;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.worldrules.WorldRuleViews.PriceDefinition;

public record OverwriteDefsPayload(List<OverwriteOperationDefinition> operations, List<WorldRuleDefinition> worldRules,
        Rules rules, List<PriceDefinition> priceDefinitions,
        @Nullable ItemRules itemRules, long catalogRevision, long operationRevision)
        implements CustomPacketPayload {
    public static final Type<OverwriteDefsPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_defs"));

    public static final StreamCodec<FriendlyByteBuf, OverwriteDefsPayload> STREAM_CODEC = codec();

    private static StreamCodec<FriendlyByteBuf, OverwriteDefsPayload> codec() {
        var operations = list(DEFINITION, MAX_DEFINITIONS);
        var worldRules = list(WORLD_RULE, MAX_WORLD_RULES);
        var prices = list(WORLD_RULE_PRICE, MAX_WORLD_RULES);
        var itemRules = nullable(ITEM_RULES);
        return StreamCodec.of((buf, value) -> {
            operations.encode(buf, value.operations());
            worldRules.encode(buf, value.worldRules());
            RULES.encode(buf, value.rules());
            prices.encode(buf, value.priceDefinitions());
            itemRules.encode(buf, value.itemRules());
            LONG.encode(buf, value.catalogRevision());
            LONG.encode(buf, value.operationRevision());
        }, buf -> new OverwriteDefsPayload(operations.decode(buf), worldRules.decode(buf), RULES.decode(buf),
                prices.decode(buf), itemRules.decode(buf), LONG.decode(buf),
                LONG.decode(buf)));
    }

    public OverwriteDefsPayload(List<OverwriteOperationDefinition> operations, List<WorldRuleDefinition> worldRules,
            Rules rules, List<PriceDefinition> priceDefinitions,
            @Nullable ItemRules itemRules, long catalogRevision) {
        this(operations, worldRules, rules, priceDefinitions, itemRules, catalogRevision,
                OverwriteDefinitions.revision());
    }

    public OverwriteDefsPayload(List<OverwriteOperationDefinition> operations, List<WorldRuleDefinition> worldRules,
            Rules rules, List<PriceDefinition> priceDefinitions,
            @Nullable ItemRules itemRules) {
        this(operations, worldRules, rules, priceDefinitions, itemRules, 0);
    }

    public OverwriteDefsPayload {
        operations = List.copyOf(operations);
        worldRules = List.copyOf(worldRules);
        priceDefinitions = List.copyOf(priceDefinitions);
    }

    public OverwriteDefsPayload(List<OverwriteOperationDefinition> operations, List<WorldRuleDefinition> worldRules,
            Rules rules) {
        this(operations, worldRules, rules, List.of(), null);
    }

    @Override
    public Type<OverwriteDefsPayload> type() {
        return TYPE;
    }
}
