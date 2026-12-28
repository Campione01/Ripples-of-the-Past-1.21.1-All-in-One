package rotp.addons.twoh;

import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

import net.minecraft.network.chat.Component;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.HeavenPlace.Missing;
import rotp.addons.twoh.TwohAscensionRequirements.DiaryData;
import rotp.addons.twoh.item.DioDiaryItem;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.api.stand.StandSummonCommandBlocker;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;

/** Server-owned use of a single diary stack, while its original Stand stays in the player's power slot. */
public final class TwohAscensionRite {
    private static final Component STAND_LOCKED = Component.translatable("message.rotp_twoh.ascension_stand_surrendered");
    private static final Map<ServerPlayer, Rite> ACTIVE = new WeakHashMap<>();

    public interface Presentation {
        default void recitationStarted(ServerPlayer player) {}
        default void recitationEnded(ServerPlayer player, boolean completed) {}
        default void diaryStatus(ServerPlayer player, InteractionHand hand, DiaryData data, boolean open) {}
    }

    private static volatile Presentation presentation = new Presentation() {};

    private TwohAscensionRite() {}

    public static Presentation installPresentation(Presentation hooks) {
        Presentation previous = presentation;
        presentation = Objects.requireNonNull(hooks);
        return previous;
    }

    static void register() {
        var id = TheWorldOverHeavenAddon.id("ascension_rite");
        StandSummonCommandBlockers.register(id, StandSummonCommandBlocker.withMessage(
                (user, power, summoning) -> summoning && user instanceof ServerPlayer player && isReciting(player),
                STAND_LOCKED));
        AbilityRefusals.register(id, (ability, power, user) -> power instanceof StandPower
                && user instanceof ServerPlayer player && isReciting(player)
                ? ConditionCheck.createNegative(STAND_LOCKED) : null);
    }

    public static boolean isReciting(ServerPlayer player) {
        return ACTIVE.containsKey(player);
    }

    public static int useDuration(LivingEntity user) {
        Rite active = user instanceof ServerPlayer player ? ACTIVE.get(player) : null;
        return active != null ? active.duration : TwohAscensionRequirements.settings().holdTicks();
    }

    public static Missing begin(ServerPlayer player, InteractionHand hand, ItemStack diary) {
        if (isReciting(player)) {
            return Missing.NONE;
        }
        Missing missing = HeavenPlace.firstMissing(player, diary);
        if (missing != Missing.NONE) {
            presentation.diaryStatus(player, hand, TwohAscensionRequirements.diaryData(player, diary),
                    missing == Missing.FRIEND || missing == Missing.PASSWORDS);
            return missing;
        }
        StandPower power = StandPower.get(player);
        if (player.isUsingItem() || !(power.getPowerType() instanceof EntityStandType type)
                || power.getSummonedStandEntity() == null) {
            return Missing.COURAGE;
        }
        var world = power.getStandInstance().orElseThrow();
        boolean armsOnly = power.getSummonedStandEntity().isArmsOnlyMode();
        int duration = useDuration(player);
        player.startUsingItem(hand);
        if (!player.isUsingItem() || player.getUseItem() != diary) {
            return Missing.COURAGE;
        }
        Rite rite = new Rite(diary, hand, world, type, armsOnly, duration);
        ACTIVE.put(player, rite);
        var actions = LivingComponentAction.getExistingComponent(player, PowerClass.STAND);
        if (actions != null && actions.getAction() != null) {
            actions.setAction(null, SyncType.TRACKING_AND_SELF);
        }
        type.forceUnsummon(player, power);
        if (power.isSummoned()) {
            ACTIVE.remove(player);
            player.stopUsingItem();
            return Missing.COURAGE;
        }
        rite.voice = TwohVoice.startAscensionPhrases(player);
        presentation.recitationStarted(player);
        presentation.diaryStatus(player, hand, TwohAscensionRequirements.diaryData(player, diary), false);
        return Missing.NONE;
    }

    public static void tick(ServerPlayer player, ItemStack diary) {
        Rite rite = ACTIVE.get(player);
        if (rite == null || !rite.matches(player, diary) || !rite.surrendered(player)) {
            player.stopUsingItem();
        } else {
            rite.heldTicks++;
        }
    }

    static boolean readyToFinish(ServerPlayer player, ItemStack diary) {
        Rite rite = ACTIVE.get(player);
        return rite != null && rite.heldTicks >= rite.duration && rite.matches(player, diary)
                && rite.surrendered(player) && SinnerSoulLedger.isComplete(diary) && DioDiaryItem.hasStar(diary);
    }

    public static void cancelled(ServerPlayer player) {
        end(player, false);
    }

    /** This body does not come back: he logs out, or a rewind gives him another. No Stand returns to it. */
    static void abandoned(ServerPlayer player) {
        Rite rite = ACTIVE.remove(player);
        if (rite != null) {
            TwohVoice.stopAscensionPhrases(player, rite.voice);
            presentation.recitationEnded(player, false);
        }
    }

    static void end(ServerPlayer player, boolean completed) {
        Rite rite = ACTIVE.remove(player);
        if (rite == null) {
            return;
        }
        TwohVoice.stopAscensionPhrases(player, rite.voice);
        if (!completed && player.isAlive() && rite.surrendered(player)) {
            StandPower power = StandPower.get(player);
            if (rite.type.summon(player, power, stand -> stand.setArmsOnlyMode(rite.armsOnly), false)) {
                rite.type.finalizeStandSummonFromAction(player, power, power.getSummonedStandEntity(), true);
            }
        }
        presentation.recitationEnded(player, completed);
    }

    private static final class Rite {
        private final ItemStack diary;
        private final InteractionHand hand;
        private final StandInstance world;
        private final EntityStandType type;
        private final boolean armsOnly;
        private final int duration;
        private int heldTicks;
        private Holder<SoundEvent> voice;

        private Rite(ItemStack diary, InteractionHand hand, StandInstance world, EntityStandType type,
                boolean armsOnly, int duration) {
            this.diary = diary;
            this.hand = hand;
            this.world = world;
            this.type = type;
            this.armsOnly = armsOnly;
            this.duration = duration;
        }

        private boolean matches(ServerPlayer player, ItemStack useItem) {
            return useItem == diary && player.isUsingItem() && player.getUseItem() == diary
                    && player.getUsedItemHand() == hand && player.getItemInHand(hand) == diary;
        }

        private boolean surrendered(ServerPlayer player) {
            StandPower power = StandPower.get(player);
            return power != null && power.getStandInstance().orElse(null) == world && !power.isSummoned();
        }
    }
}
