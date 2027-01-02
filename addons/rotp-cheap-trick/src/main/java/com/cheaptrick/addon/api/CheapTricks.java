package com.cheaptrick.addon.api;

import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.logic.CheapTrickErasure;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.cheaptrick.addon.logic.CheapTrickRescue;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** What other add-ons may ask of Cheap Trick and do to it. There is one Cheap Trick a server at most. Server thread. */
public final class CheapTricks {
    private static final Map<ResourceLocation, BiPredicate<LivingEntity, LivingEntity>> NO_WITNESSES = new ConcurrentHashMap<>();

    private CheapTricks() {}

    /** Who has it on their back now; null when nobody has, or when they are not in the world. */
    @Nullable
    public static LivingEntity host(MinecraftServer server) {
        return CheapTrickManager.host(server);
    }

    /** Whether it is on this one's back. */
    public static boolean isCarriedBy(LivingEntity being) {
        return CheapTrickManager.isCarrier(being);
    }

    /** Whether this is Cheap Trick itself, on a back or loose. Both sides. */
    public static boolean isBody(@Nullable Entity entity) {
        return entity instanceof CheapTrickEntity;
    }

    /** On whose back this body is; null when it is loose or no body of Cheap Trick. Both sides. */
    @Nullable
    public static LivingEntity hostOf(@Nullable Entity entity) {
        return entity instanceof CheapTrickEntity body ? body.host() : null;
    }

    /**
     * Takes it as a Stand disc, which the caller has to put somewhere: it is nowhere else any more. The host is not hurt and
     * keeps the Stand of their own. Whether one may take it from them is the caller's to ask.
     *
     * @param hostOrBody who carries it, or the body itself, on a back or loose
     * @return the disc, empty when it is not there
     */
    public static ItemStack takeDisc(Entity hostOrBody) {
        return CheapTrickRescue.takeDisc(hostOrBody);
    }

    /**
     * Off this back, without any harm, and back to where it came from, as Crazy Diamond does it. The host has five seconds
     * of peace before it may come back to them.
     *
     * @return false when this one does not carry it
     */
    public static boolean sendHome(LivingEntity host) {
        return CheapTrickRescue.sendHome(host);
    }

    /**
     * Erases it for good, as The World Over Heaven does at the touch: it is nowhere any more, and never comes again by nature
     * in this world. Nobody is hurt.
     *
     * @param by the user of The World Over Heaven, null when there is nobody to name
     * @return false when there is no Cheap Trick in this world
     */
    public static boolean eraseForGood(MinecraftServer server, @Nullable LivingEntity by) {
        return CheapTrickErasure.erase(server, by);
    }

    /**
     * Names somebody whose look at a back counts for nothing.
     *
     * @param owner the rule's own name; a second rule of that name replaces the first
     * @param rule asked with the one who looks and the one who carries it, at every look that would count
     */
    public static void noWitness(ResourceLocation owner, BiPredicate<LivingEntity, LivingEntity> rule) {
        NO_WITNESSES.put(Objects.requireNonNull(owner, "owner"), Objects.requireNonNull(rule, "rule"));
    }

    /** Whether the look of this one at this carrier's back counts. */
    public static boolean isWitness(LivingEntity observer, LivingEntity carrier) {
        return NO_WITNESSES.values().stream().noneMatch(rule -> rule.test(observer, carrier));
    }
}
