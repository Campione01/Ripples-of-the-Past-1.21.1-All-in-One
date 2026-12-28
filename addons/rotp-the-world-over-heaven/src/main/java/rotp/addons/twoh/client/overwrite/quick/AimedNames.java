package rotp.addons.twoh.client.overwrite.quick;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.line.LineTarget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

/** What he aims at, by the name the server gives it as the target of a write. Client thread only. */
final class AimedNames {
    private AimedNames() {}

    /** Null for nothing, and for what is gone. */
    @Nullable
    static Component name(@Nullable LineTarget aimed) {
        ClientLevel level = aimed == null ? null : Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        return switch (aimed) {
            case LineTarget.Being being when level.getEntity(being.entityId()) instanceof Entity entity ->
                    entity instanceof ItemEntity item ? item.getItem().getHoverName() : entity.getDisplayName();
            case LineTarget.Blocks blocks -> level.getBlockState(blocks.pos()).getBlock().getName();
            default -> null;
        };
    }

    /** That this very thing is rewritten; with nothing to name, whatever stands before him. */
    static Component rewrite(@Nullable LineTarget aimed) {
        Component name = name(aimed);
        return name == null ? Component.translatable("rotp_twoh.quick.rewrite.any")
                : Component.translatable("rotp_twoh.quick.rewrite.this", name);
    }
}
