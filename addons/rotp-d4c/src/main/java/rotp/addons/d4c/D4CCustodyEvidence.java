package rotp.addons.d4c;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import rotp.addons.d4c.D4CCorpseRegistry.Entry;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.network.CustodyViewPayload.Part;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Read-only evidence for private views. The ordinary custody scan can stamp, move or adopt an item. */
final class D4CCustodyEvidence {
    private D4CCustodyEvidence() {}

    static List<BlockPos> springs(ServerPlayer writer, double radius) {
        var registry = D4CCorpseRegistry.existing(writer.server);
        if (registry == null) return List.of();
        return registry.knownInstances().stream()
                .filter(entry -> entry.state() == State.SPRING && entry.trial() == null && entry.token() != null)
                .map(Entry::spring)
                .filter(source -> source != null && source.dimension().equals(writer.level().dimension()))
                .distinct().map(GlobalPos::pos)
                .filter(pos -> pos.distToCenterSqr(writer.position()) <= radius * radius)
                .sorted().toList();
    }

    static boolean companion(LivingEntity holder) {
        return !(holder instanceof Player || holder instanceof StandEntity) && holder.isAlive()
                && !holder.isRemoved() && D4CCompanions.isCompanion(holder);
    }

    static boolean allied(ServerPlayer writer, LivingEntity holder) {
        // The general combat relation also protects strangers on a PvP-disabled server. Relief needs a live bond
        // or an actual team, and must recheck ownership even if a cached combat relation has not expired.
        UUID owner = holder instanceof OwnableEntity ownable ? ownable.getOwnerUUID() : null;
        if (writer.getUUID().equals(owner)) return true;
        var team = writer.getTeam();
        if (team == null) return false;
        if (team.isAlliedTo(holder.getTeam())) return true;
        var player = owner == null ? null : writer.server.getPlayerList().getPlayer(owner);
        return player != null && team.isAlliedTo(player.getTeam());
    }

    private record Source(String slot, boolean equipped, UUID token, int version) {}

    record Report(List<Part> parts, Set<Item> equipped, String generation) {
        boolean offersMissing(Set<Item> held) {
            return parts.stream().anyMatch(part -> !held.contains(D4CSaintCorpse.part(part.part())));
        }
    }

    static Report report(LivingEntity holder) {
        var registry = D4CCorpseRegistry.existing(holder.getServer());
        if (registry == null) return new Report(List.of(), Set.of(), "");
        Map<Item, Source> sources = new LinkedHashMap<>();
        for (Item part : D4CSaintCorpse.parts()) {
            Entry entry = body(registry, holder, part, HolderKind.NPC);
            if (entry != null) {
                sources.put(part, new Source("body/" + D4CSaintCorpse.id(part).getPath(),
                        true, entry.token(), entry.version()));
            }
        }
        D4CNpcCustody.visitSlots(holder, (slot, stack) -> {
            if (!D4CSaintCorpse.isCorpse(stack)) return;
            Entry entry = registry.observedStack(holder, stack);
            if (entry == null) return;
            Source source = new Source(slot, D4CMaidBaubles.isMaid(holder), entry.token(), entry.version());
            for (Item item : expand(stack)) {
                sources.merge(item, source, (first, next) -> next.equipped && !first.equipped ? next : first);
            }
        });
        boolean suppressed = D4CNpcCustody.suppressed(holder);
        Set<Item> equipped = new HashSet<>();
        var evidence = new StringBuilder();
        var rows = D4CSaintCorpse.parts().stream().filter(sources::containsKey).map(item -> {
            Source source = sources.get(item);
            if (source.equipped) equipped.add(item);
            var id = D4CSaintCorpse.id(item);
            evidence.append(id).append('/').append(source.slot).append('/').append(source.token)
                    .append('/').append(source.version).append(';');
            return new Part(id, source.slot, source.equipped && !suppressed);
        }).toList();
        // No original identity is ever placed in the public rows, a conflict key or an undo receipt.
        String fingerprint = UUID.nameUUIDFromBytes(evidence.toString().getBytes(StandardCharsets.UTF_8)).toString();
        return new Report(rows, Set.copyOf(equipped), fingerprint);
    }

    private static @Nullable Entry body(D4CCorpseRegistry registry, LivingEntity holder, Item part, HolderKind kind) {
        if (!D4CSaintCorpse.hasAbsorbed(holder, part)) return null;
        Entry entry = registry.body(part, holder.getUUID());
        return entry != null && entry.state() == State.ABSORBED && entry.holderKind() == kind
                && !entry.pendingConfirmation() && entry.token() != null ? entry : null;
    }

    private static List<Item> expand(ItemStack stack) {
        Item item = stack.getItem();
        return D4CCorpseRegistry.isWrapper(item) ? D4CCorpseRegistry.wrappedKinds(item) : List.of(item);
    }

    /** The physical slots may have changed since the last published held-parts attachment. */
    static Set<Item> held(ServerPlayer writer) {
        var registry = D4CCorpseRegistry.existing(writer.server);
        if (registry == null) return Set.of();
        Set<Item> parts = new HashSet<>();
        for (Item item : D4CSaintCorpse.parts()) {
            if (body(registry, writer, item, HolderKind.PLAYER) != null) parts.add(item);
        }
        java.util.function.Consumer<ItemStack> include = stack -> {
            if (D4CSaintCorpse.isCorpse(stack) && registry.observedStack(writer, stack) != null) {
                parts.addAll(expand(stack));
            }
        };
        for (int i = 0; i < writer.getInventory().getContainerSize(); i++) {
            include.accept(writer.getInventory().getItem(i));
        }
        include.accept(writer.containerMenu.getCarried());
        return parts;
    }

    record DirectionTarget(UUID holder, String generation) {}

    static @Nullable DirectionTarget nearest(ServerPlayer writer, double radius) {
        Set<Item> held = held(writer);
        if (held.size() == D4CSaintCorpse.parts().size()) return null;
        var nearby = writer.serverLevel().getEntitiesOfClass(LivingEntity.class, writer.getBoundingBox().inflate(radius),
                candidate -> companion(candidate) && writer.distanceToSqr(candidate) <= radius * radius);
        nearby.sort(Comparator.comparingDouble((LivingEntity entity) -> writer.distanceToSqr(entity))
                .thenComparing(LivingEntity::getUUID));
        for (var candidate : nearby) {
            var report = report(candidate);
            if (report.offersMissing(held)) return new DirectionTarget(candidate.getUUID(), report.generation());
        }
        return null;
    }

    static @Nullable ServerPlayer linkedUser(LivingEntity vessel) {
        var user = D4CLoveTrainManga.runningUser(vessel);
        return user != null && user.isAlive() && user.level() == vessel.level() ? user : null;
    }
}
