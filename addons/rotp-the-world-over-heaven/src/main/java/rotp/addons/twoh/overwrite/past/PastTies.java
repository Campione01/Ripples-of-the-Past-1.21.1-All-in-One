package rotp.addons.twoh.overwrite.past;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.OverwriteStates.AuthoredRecord;
import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.OrderLimits;
import rotp.core.api.overwrite.OperationSchema.Label;

/**
 * Whose a being is when its own kind has no place to keep that: then its past says so, and nothing else. The bond, the
 * orders and the following come from there. Server thread.
 */
public final class PastTies {
    /** The bond of one that belongs to somebody by its past, and the name under which its master commands it. */
    public static final ResourceLocation MASTER = TheWorldOverHeavenAddon.id("past_master");
    /** The overwrite that makes a being obey, and the bond it gives. While it stands, it decides. */
    public static final ResourceLocation SWORN = TheWorldOverHeavenAddon.id("will_ally");
    /** What the ledger calls a rewrite that gives a being to somebody. */
    private static final Set<String> GIVEN_ROWS = Arrays.stream(PastOption.values()).filter(PastOption::givesMaster)
            .map(PastWords::row).map(Label::key).collect(Collectors.toUnmodifiableSet());

    /** The record that is just being undone and binds nobody any more. */
    @Nullable private static UUID loosened;

    private PastTies() {}

    static void register() {
        CreatureBonds.registerOverrideProvider(MASTER, PastTies::bond);
        OrderLimits free = OrderLimits.of(OrderLimits.UNLIMITED, 0, 0);
        var profile = CommanderProfile.builder(MASTER).creaturePage(true).stamina(CommanderProfile.StaminaPayer.FREE)
                .issuer((issuer, creature) -> {
                    Bond bond = bond(creature);
                    return bond != null && bond.owner().equals(issuer.getUUID());
                });
        for (var order : List.of(CoreOrders.FOLLOW, CoreOrders.STAY, CoreOrders.GO_TO, CoreOrders.ATTACK, CoreOrders.GUARD, CoreOrders.CLEAR)) {
            profile.order(order.getId(), free);
        }
        CreatureOrders.registerProfile(profile.build());
        CreaturePanels.registerOpener(MASTER, creature -> bond(creature) != null, true);
    }

    @Nullable
    private static Bond bond(Mob creature) {
        if (PastOwner.takesAny(creature) || !TwohConfig.enabled() && !TwohConfig.disabledKeepsEnforcing()) return null;
        PastLog log = PastLogs.rewritten(creature);
        PastRewrite tie = log == null ? null : log.tie(rewrite -> !rewrite.record().equals(loosened) && rewrite.stands(creature.getServer()));
        return tie == null ? null : tie.now().who().map(master -> new Bond(master.id(), MASTER)).orElse(null);
    }

    /**
     * How many beings belong to somebody by this author: those they made obey, and those whose past they rewrote so. This is
     * the number that {@code max_allies} of {@link #SWORN} limits.
     *
     * @param except one that does not count, because it is about to be given to somebody; null to count all
     */
    public static long given(ServerPlayer author, @Nullable Mob except) {
        return OverwriteStates.authored(author).stream().filter(row -> row.target() != null
                && (except == null || !row.target().equals(except.getUUID()))
                && (row.operation().equals(SWORN) || (row.operation().equals(PastProvider.PAST)
                        || row.operation().equals(RelationProvider.RELATION)) && gives(author, row)))
                .map(AuthoredRecord::target).distinct().count();
    }

    private static boolean gives(ServerPlayer author, AuthoredRecord row) {
        LivingEntity being = PastBeing.find(author.server, row.target());
        // Of one that is not loaded the row still knows what was written.
        if (being == null) return row.description().getContents() instanceof TranslatableContents words && GIVEN_ROWS.contains(words.getKey());
        PastLog log = PastLogs.of(being);
        PastRewrite tie = log == null ? null : log.tie();
        return tie != null && tie.record().equals(row.id()) && tie.now().who().isPresent();
    }

    /** Whose it is right now, by whatever keeps that; empty when it is nobody's. */
    public static Optional<UUID> masterOf(Mob mob) {
        CreatureBonds.invalidate(mob);
        return Optional.ofNullable(CreatureBonds.ownerOf(mob)).or(() -> PastOwner.of(mob).master());
    }

    /** Whether the overwrite that makes it obey binds it now. */
    public static boolean isSworn(Mob mob) {
        Bond bond = CreatureBonds.bondOf(mob);
        return bond != null && bond.source().equals(SWORN);
    }

    /**
     * Whether it is nobody's once its own kind and its past let go of its master. The bonds of others, such as the life
     * that Gold Experience gave, stay.
     */
    public static boolean canLetGo(Mob mob) {
        Bond bond = CreatureBonds.bondOf(mob);
        return bond == null || bond.source().equals(MASTER) || PastOwner.of(mob).master().filter(bond.owner()::equals).isPresent();
    }

    /** Its past says something new about whose it is. Who belongs to somebody now comes along and fights for them. */
    public static void changed(LivingEntity being) {
        CreatureBonds.invalidate(being);
        if (!(being instanceof Mob mob) || !mob.isAlive()) return;
        Bond bond = bond(mob);
        if (bond != null && mob.level().getPlayerByUUID(bond.owner()) instanceof ServerPlayer master) {
            CreaturePanels.setSettings(master, List.of(mob), true, FollowerMode.FIGHT);
        }
    }

    /** Runs an undo as if this record bound nobody any more: a being that is let go can turn on its master again. */
    public static void loosened(UUID record, @Nullable LivingEntity being, Runnable undo) {
        loosened = record;
        CreatureBonds.invalidate(being);
        try {
            undo.run();
        } finally {
            loosened = null;
            CreatureBonds.invalidate(being);
        }
    }
}
