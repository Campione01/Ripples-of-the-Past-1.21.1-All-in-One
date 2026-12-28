package rotp.addons.twoh.overwrite.race;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOperatorOverwrites;
import rotp.addons.twoh.TwohOperatorOverwrites.Outcome;
import rotp.addons.twoh.TwohOperatorOverwrites.Query;
import rotp.addons.twoh.TwohOperatorOverwrites.Row;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;

/** Changed races, their training and weakened weaknesses for the operator commands. */
public final class RaceOperatorWrites {
    private RaceOperatorWrites() {}

    /** @param body null while the being is not here */
    private record Write(UUID id, UUID author, long created, ResourceLocation operation, UUID being, @Nullable LivingEntity body,
            BooleanSupplier undo) {}

    public static List<Row> operatorRows(Query query) {
        return writes(query.server(), any -> true).stream().filter(write -> query.asks(write.author(), write.body()))
                .map(write -> new Row(write.id(), write.operation(), name(query.server(), write), write.author(), write.created(),
                        Set.of(write.being()))).toList();
    }

    public static Outcome revoke(MinecraftServer server, UUID id) {
        var found = writes(server, id::equals);
        if (found.isEmpty()) return Outcome.MISSING;
        Write write = found.getFirst();
        return write.body() == null ? Outcome.AWAY : write.undo().getAsBoolean() ? Outcome.DONE : Outcome.REFUSED;
    }

    private static Component name(MinecraftServer server, Write write) {
        if (write.body() != null) return write.body().getDisplayName();
        return Component.literal(Optional.ofNullable(server.getProfileCache()).flatMap(cache -> cache.get(write.being()))
                .map(GameProfile::getName).orElseGet(write.being()::toString));
    }

    /** Training belongs to the race it was given to, so it is undone before the race. */
    private static List<Write> writes(MinecraftServer server, Predicate<UUID> asked) {
        var writes = new ArrayList<Write>();
        // Training is kept on the body alone: one that is not loaded cannot be asked.
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity body : level.getAllEntities()) {
                if (body instanceof LivingEntity being) addTraining(writes, being, asked);
            }
        }
        for (var write : WeaknessWrites.get(server).all()) {
            var row = write.row();
            if (!asked.test(row.id())) continue;
            var body = body(server, write.target());
            writes.add(new Write(row.id(), row.author(), row.created(), RaceWeaknesses.limitId(write.weakness()), write.target(), body,
                    () -> RaceWeaknesses.revoke(body, write.weakness(), row)));
        }
        var archives = RaceArchives.existing(server);
        if (archives == null) return writes;
        for (UUID holder : archives.activeHolders()) {
            var rewrite = archives.view(holder).rewrite().orElseThrow();
            if (!asked.test(rewrite.id())) continue;
            var body = body(server, holder);
            writes.add(new Write(rewrite.id(), rewrite.author(), rewrite.created(), RaceChange.ID, holder, body,
                    () -> RaceChange.revoke(body, rewrite)));
        }
        return writes;
    }

    private static void addTraining(List<Write> writes, LivingEntity being, Predicate<UUID> asked) {
        for (Operation operation : Operation.values()) {
            RaceRecords.find(being, operation).ifPresent(row -> {
                // Nothing but the being and the kind of training tells these records apart.
                UUID id = UUID.nameUUIDFromBytes((being.getUUID() + " " + operation.id()).getBytes(StandardCharsets.UTF_8));
                if (!asked.test(id)) return;
                writes.add(new Write(id, row.getUUID("Author"), row.getLong("Created"), operation.id(), being.getUUID(), being, () -> {
                    RaceOverwrites.endRecord(being, operation, row);
                    return true;
                }));
            });
        }
    }

    @Nullable
    private static LivingEntity body(MinecraftServer server, UUID being) {
        return TwohOperatorOverwrites.loaded(server, being) instanceof LivingEntity body ? body : null;
    }
}
