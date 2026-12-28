package rotp.addons.anubis.stand;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.core.api.history.HistoryPreservation;

/**
 * A loan that its holder has not ended themself: their Stand was called back, beaten, taken, sealed or too far away, or they left
 * the game with it. As soon as a Stand of theirs can take that sword again it has it, without a word. Lies on the player, is
 * saved with them and dies with their body. Server thread only.
 */
final class OpenLoan {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, AnubisAddon.MOD_ID);
    /** Of which sword. Has no default: it is there exactly while a loan is open. */
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<SwordIdentity>> OF = TYPES.register("open_loan",
            () -> AttachmentType.<SwordIdentity>builder(() -> {
                throw new IllegalStateException("A loan is open only when it has been broken off");
            }).serialize(SwordIdentity.CODEC).build());

    private OpenLoan() {}

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** The sword stays with whoever has it when time is turned back, and so does what is open about it. */
    static void keepThroughRewinds() {
        HistoryPreservation.keepPlayerAttachments(OF.getId().toString());
    }

    static void leave(LivingEntity holder, SwordIdentity sword) {
        if (holder instanceof Player) {
            holder.setData(OF, sword);
        }
    }

    static boolean isOpenFor(LivingEntity holder) {
        return holder.hasData(OF);
    }

    /**
     * Whether a Stand that comes to them now has the sword at once. In the tick in which the last one went, its loan is not broken
     * off yet.
     */
    static boolean waitsForAStand(Player player) {
        Grip grip = Grips.of(player);
        return grip == null ? sword(player) != null : grip.loan() != null && !FitLoan.isRunning(grip);
    }

    /** The sword of the loan that is open. Null when none is, or when they do not have it with them. */
    @Nullable
    private static ItemStack sword(Player player) {
        SwordIdentity sword = player.getExistingDataOrNull(OF);
        return sword == null ? null
                : Wielders.storage(player).stream().filter(stack -> sword.equals(SwordStacks.identity(stack))).findFirst().orElse(null);
    }

    /** Once a tick, after the grips. */
    static void tick(ServerPlayer player) {
        if (!isOpenFor(player) || !player.isAlive() || player.isSpectator() || Grips.timeStandsStillFor(player)) {
            return;
        }
        // Else they have taken it into their own hand since, or have given it away anew themself.
        if (Grips.of(player) == null) {
            if (!AnubisServices.loans().check(player).done()) {
                return;
            }
            ItemStack sword = sword(player);
            if (sword != null) {
                Grips.lend(player, sword);
            }
        }
        // Only now: until then a Stand that gets the sword gets back what it has had.
        player.removeData(OF);
    }
}
