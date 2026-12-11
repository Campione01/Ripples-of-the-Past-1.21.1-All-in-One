package rotp.addons.twoh.overwrite.conversion.species;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Comparator;
import java.util.TreeMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

import static net.minecraft.commands.Commands.literal;

public final class MorphSpeciesReport {
    private MorphSpeciesReport() {}

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return literal("form").then(literal("report").executes(context -> report(context.getSource())));
    }

    static int report(CommandSourceStack source) {
        var types = VanillaSpeciesAudit.IDS.stream()
                .map(net.minecraft.resources.ResourceLocation::parse)
                .map(id -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElseThrow())
                .sorted(Comparator.comparing(net.minecraft.world.entity.EntityType::getKey))
                .toList();
        source.sendSuccess(() -> Component.translatable("command.rotp_twoh.form.report", types.size()), false);
        for (var type : types) {
            var profile = MorphSpecies.resolve(source.getLevel(), type);
            String value = profile.entityId() + " | " + (profile.allowed() ? "allowed" : profile.refusal()) + " | "
                    + new TreeMap<>(profile.traits()) + " | " + new TreeMap<>(profile.weaknesses()) + " | "
                    + profile.relations() + " | " + new TreeMap<>(profile.abilities());
            source.sendSuccess(() -> Component.literal(value), false);
        }
        return types.size();
    }
}
