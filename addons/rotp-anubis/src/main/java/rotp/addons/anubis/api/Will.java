package rotp.addons.anubis.api;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.core.powersystem.ability.Ability;

/** The spirit's own mind: what it lets its holder do, and what it does with them. Server only. */
public interface Will {
    /**
     * A grip has just begun. Decides the first phase. A mob is taken for as long as it holds the sword; how it fights then is
     * the mobs' part.
     *
     * @param backAgain the holder has come into the world with the sword in hand, they did not draw it just now
     */
    void begin(Wielder wielder, boolean backAgain);

    /** Every server tick of a live grip, before the level ticks; not while time is stopped for the holder. */
    void tick(Wielder wielder);

    /**
     * Ends a fit, if there is one. When the reason ends the grip as well, the sword also keeps what it has learnt about this
     * holder; the stack in the wielder is then empty if the sword has been taken away.
     */
    void end(Wielder wielder, EndReason why);

    /**
     * How long ago it last had this holder, in ticks: 0 while it has them, {@link Integer#MAX_VALUE} when it never has since they
     * drew it.
     */
    int ticksSinceFit(Wielder wielder);

    /** Whom it is after now, or null. */
    @Nullable
    LivingEntity target(Wielder wielder);

    /**
     * Whether its mind is on somebody now, which everybody sees by its second blade: whom it is after itself, and for a holder it
     * obeys whoever they fight. The one place that decides it.
     */
    boolean isAfterSomebody(Wielder wielder);

    /**
     * Whether the sword leaves this being alone when it acts by itself, in a fit or with a mob: the wielder, whom the holder
     * protects, and whom the server protects; with a mob also everybody whom that mob is not after. No question of distance or
     * sight.
     */
    boolean spares(Wielder wielder, LivingEntity being);

    /**
     * What the will gives to the stroke that falls now, times its damage; 1 for nothing. More when a holder in a fit strikes
     * along with it.
     */
    float strokeScale(Wielder wielder);

    /**
     * The one place that says no to a holder: the line that tells them why, or null when they may. Asked exactly once for each
     * thing they try, so an answer may leave its mark (it refuses the first draw, not the second). Never asked about
     * {@link HolderAct#SHEATHE}.
     *
     * @param sword the stack in question; the spirit in it may still be asleep
     */
    @Nullable
    Component refuses(LivingEntity holder, ItemStack sword, HolderAct act);

    /** Whether the will itself is pressing this move of the holder's Stand now, so that no refusal may stop it. */
    boolean presses(LivingEntity holder, Ability ability);
}
