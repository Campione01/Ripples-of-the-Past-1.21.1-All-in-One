package rotp.addons.twoh.overwrite;

import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.AttributeEditorPayloads;
import rotp.addons.twoh.overwrite.growth.GrowthOverwrite;
import rotp.addons.twoh.overwrite.limits.CorpseAttributeLimits;
import rotp.addons.twoh.overwrite.limits.CorpseAttributeLimits.Bounds;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

public final class AttributeEditor {
    private AttributeEditor() {}

    public static AttributeEditorPayloads.Catalogue view(ServerPlayer author, @Nullable LivingEntity target,
            AttributeEditorPayloads.Query request) {
        var absoluteOperation = OverwriteDefinitions.current().operation(id("attr_set"));
        var rows = RegistryAttributes.ids().stream().map(attributeId -> {
            var attribute = BuiltInRegistries.ATTRIBUTE.get(attributeId);
            boolean toggle = RegistryAttributes.toggle(attribute);
            var relative = toggle ? new Bounds(0, 1) : CorpseAttributeLimits.percentBounds(author, target, attributeId);
            var instance = target == null ? null : RegistryAttributes.instance(target, attributeId);
            var current = instance == null ? null : new AttributeEditorPayloads.Current(AttributeWrites.current(target, attributeId),
                    CorpseAttributeLimits.absoluteBounds(author, target, attributeId));
            int sentiment = absoluteOperation == null ? RegistryAttributes.sentiment(attribute)
                    : absoluteOperation.attributeGoodDirection(attributeId.toString());
            return new AttributeEditorPayloads.AttributeRow(attributeId, toggle, RegistryAttributes.contextual(attribute),
                    sentiment, relative, current);
        }).toList();
        var slotRange = CuriosSlotOverwrites.limits(author);
        return new AttributeEditorPayloads.Catalogue(request.nonce(), request.requestId(), request.target(), rows,
                CuriosSlotOverwrites.slotIds(), target == null ? List.of() : CuriosSlotOverwrites.slots(target),
                slotRange.min(), slotRange.max(), target != null && GrowthOverwrite.canApply(target, "adult"),
                target != null && GrowthOverwrite.canApply(target, "baby"));
    }
}
