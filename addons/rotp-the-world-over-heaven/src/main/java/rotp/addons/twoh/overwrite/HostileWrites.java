package rotp.addons.twoh.overwrite;

import java.util.UUID;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandNullificationEvent;

/** Whom a write that harms may reach: the one answer for every kind of write. Server side. */
public final class HostileWrites {
    /** It takes a write off somebody and lays none on them; most of them have no other way out of it than its author. */
    private static final ResourceLocation RESTORE_TRUTH = TheWorldOverHeavenAddon.id("restore_truth");

    private HostileWrites() {}

    /** False only for another player, where the operators keep hostile writes off players or {@link #reaches} refuses. */
    public static boolean allowed(ServerPlayer author, Entity target) {
        return !(target instanceof Player) || target == author
                || TwohConfig.overwriteHostileOnPlayers() && reaches(author, target);
    }

    /** False only for another player: one in creative mode, one he may not fight, or one where a rule forbids it. */
    public static boolean reaches(ServerPlayer author, Entity target) {
        return !(target instanceof Player player) || player == author
                || !player.isCreative() && author.server.isPvpAllowed() && author.canHarmPlayer(player)
                        && !TwohWorldRules.deniesHostileOverwrite(author, player);
    }

    /**
     * Whether the target is, or is the Stand of, somebody else with the whole Saint's Corpse: as long as they have all of it
     * nobody writes on them but they themselves (owner, R775). That holds for the owner of such a creature too.
     *
     * @param author whoever writes; null where it is not known, and then it is anybody else
     */
    public static boolean hasWholeCorpse(@Nullable ServerPlayer author, Entity target) {
        return SaintCorpseHolders.isStandUserWithAll(target) && StandNullificationEvent.standUserOf(target) != author;
    }

    /**
     * Whether a seal on a Stand that somebody wrote earlier has no power now: its user has the whole Saint's Corpse and did not
     * write it themselves. The record stays, and has its power again once a part is gone.
     */
    public static boolean liftsSeal(UUID author, LivingEntity user) {
        return !user.getUUID().equals(author) && hasWholeCorpse(null, user);
    }

    /** The last question before a write is paid for. The ways to write ask {@link #hasWholeCorpse} themselves, for the page. */
    static void beforeWrite(RealityOverwriteEvent.Pre event) {
        if (event.target() != null && !event.operation().equals(RESTORE_TRUTH) && hasWholeCorpse(event.user(), event.target())) {
            event.setCanceled(true);
        }
    }
}
