package rotp.addons.d4c.api;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.addons.d4c.D4CCorpseLoan;
import rotp.addons.d4c.D4CCorpseSlots;
import rotp.addons.d4c.D4CLoveTrainManga;
import rotp.addons.d4c.network.ExtractCompanionCorpsePartPayload;
import rotp.addons.d4c.network.OpenCompanionCorpsePayload;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The vessel of D4C's Love Train in manga mode (R773; Steel Ball Run 78-81): with Ticket to Ride loaded, Love Train
 * needs a living Ticket to Ride user within {@code loveTrain.vesselRadius} blocks of the D4C user, and every part of
 * the corpse with one of them. The D4C user's Love Train makes the nearest such user the vessel, whether it wants to or
 * not; only the D4C side ends it (deactivation, expiry, or a broken condition). The corpse goes into the vessel and
 * returns to whoever held it before when Love Train ends. The vessel mummifies while it carries Love Train and recovers
 * at half speed afterwards; it never dies of it.
 *
 * <p>For add-ons such as Maid in Heaven: an entity whose type is in {@code #rotp_d4c:love_train_vessel_requires_allow}
 * (the Touhou Little Maid maid by default) serves only after {@link #setAllowed} turned it on; an owned or tamed entity
 * serves only its own owner. Server side unless a method says otherwise.</p>
 */
public final class D4CLoveTrainVessel {
    public enum Reason {
        OK,
        MANGA_MODE_OFF,
        DEAD,
        SELF,
        NO_TICKET_TO_RIDE,
        NOT_ALLOWED,
        OWNED_BY_ANOTHER,
        ALREADY_SERVING,
        NOT_A_D4C_USER,
        OTHER_DIMENSION,
        OUT_OF_RANGE,
        NO_COMPLETE_CORPSE;

        /** {@code rotp_d4c.love_train_vessel.reason.<name>}, translated in en_us, zh_cn and zh_tw. */
        public String langKey() {
            return "rotp_d4c.love_train_vessel.reason." + name().toLowerCase(Locale.ROOT);
        }
    }

    /** The answer of {@link #canServe}: the first reason that refuses, or OK, and a line to show for it. */
    public record Check(Reason reason, Component message) {
        public boolean ok() {
            return reason == Reason.OK;
        }

        public static Check of(Reason reason) {
            return new Check(reason, Component.translatable(reason.langKey()));
        }
    }

    /** Where an add-on's mob keeps items that may be parts of the corpse (live stacks), and how one goes back. */
    public interface CorpseSource {
        Stream<ItemStack> stacks(LivingEntity holder);

        /** Puts the stack back into the holder; returns what did not fit (dropped at the holder). */
        ItemStack insert(LivingEntity holder, ItemStack stack);
    }

    private D4CLoveTrainVessel() {}

    /** An owned companion can manage its parts even without Ticket to Ride. Both sides use the same channel check. */
    public static boolean supportsCorpsePanel(Predicate<CustomPacketPayload.Type<?>> hasChannel) {
        return hasChannel.test(OpenCompanionCorpsePayload.TYPE)
                && hasChannel.test(ExtractCompanionCorpsePartPayload.TYPE);
    }

    /** The panel rechecks proximity, ownership, time stop and active transport on the server. */
    public static boolean openCorpsePanel(ServerPlayer owner, LivingEntity companion) {
        return D4CCorpseSlots.openCompanion(owner, companion);
    }

    /** Manga mode is on: the D4C config's {@code loveTrain.mangaMode} and Ticket to Ride loaded. Both sides. */
    public static boolean mangaMode() {
        return D4CLoveTrainManga.active();
    }

    /**
     * Whether the entity can be the vessel now, for this D4C user (all conditions) or for none ({@code d4cUser} null:
     * only the vessel's own side: alive, Ticket to Ride, allowed, not serving another).
     */
    public static Check canServe(LivingEntity vessel, @Nullable LivingEntity d4cUser) {
        return D4CLoveTrainManga.canServe(vessel, d4cUser);
    }

    /** The entity's type needs {@link #setAllowed} before it serves (on the corpse panel, or on Maid in Heaven's). */
    public static boolean requiresAllow(LivingEntity vessel) {
        return D4CLoveTrainManga.requiresAllow(vessel);
    }

    /**
     * Allows or forbids the entity to serve from now on (saved with it). Forbidding does not end a Love Train it
     * already carries: only the D4C side ends that.
     */
    public static void setAllowed(LivingEntity vessel, boolean allowed) {
        D4CLoveTrainManga.setAllowed(vessel, allowed);
    }

    public static boolean isAllowed(LivingEntity vessel) {
        return D4CLoveTrainManga.isAllowed(vessel);
    }

    /** The D4C user whose running Love Train the entity carries. */
    public static Optional<UUID> servingUser(LivingEntity vessel) {
        return D4CLoveTrainManga.servingUser(vessel);
    }

    /** A Love Train is running on the entity now. */
    public static boolean isCarrying(LivingEntity vessel) {
        return D4CLoveTrainManga.isCarrying(vessel);
    }

    /**
     * 0 to 4. On the server from the saved exposure; on a client from the stage synced for the vessel it sees.
     */
    public static int mummificationStage(LivingEntity entity) {
        return D4CLoveTrainManga.mummificationStage(entity);
    }

    /** 0 to 1 of the exposure that reaches the last stage. Server side. */
    public static float mummificationProgress(LivingEntity entity) {
        return D4CLoveTrainManga.mummificationProgress(entity);
    }

    /** Registers where an add-on's mobs keep items; call during setup, before the server starts. */
    public static void addCorpseSource(CorpseSource source) {
        D4CCorpseLoan.addSource(source);
    }
}
