package rotp.addons.twoh;

import rotp.addons.twoh.item.DioDiaryItem;
import rotp.addons.twoh.item.DioDiaryItem.DiaryOwner;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerSoulCreditedEvent;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;
import rotp.core.subsystems.timestop.TimeStopLearning;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class TwohAscension {
    public static final ResourceLocation REGRESSION_SOURCE = TheWorldOverHeavenAddon.id("regression");
    private static final ResourceLocation ASCENSION_SOURCE = TheWorldOverHeavenAddon.id("dio_diary");
    private static final String PENDING_REGRESSION = REGRESSION_SOURCE.toString();

    private TwohAscension() {}

    static void register() {
        SinnerVessels.register(ASCENSION_SOURCE, 100, TwohAscension::findDiary);
        TwohAscensionRite.register();
    }

    private static ItemStack findDiary(Player killer, LivingEntity victim) {
        StandPower power = StandPower.get(killer);
        if (power != null && power.getPowerType() == ModStands.THE_WORLD.get()) {
            Inventory inventory = killer.getInventory();
            for (int index = 0; index < inventory.getContainerSize(); index++) {
                ItemStack diary = inventory.getItem(index);
                if (diary.is(TwohItems.DIO_DIARY.get()) && !SinnerSoulLedger.isComplete(diary)) {
                    return diary;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    @SubscribeEvent
    public static void onSinnerSoulCredited(SinnerSoulCreditedEvent event) {
        TwohDiaryProgress.credited(event);
        if (!(event.killer() instanceof ServerPlayer player) || !event.stack().is(TwohItems.DIO_DIARY.get())) {
            return;
        }
        if (event.result() != SinnerSoulLedger.Result.CREDITED_KIND
                && event.result() != SinnerSoulLedger.Result.CREDITED_WILDCARD) {
            return;
        }

        ItemStack diary = event.stack();
        if (DioDiaryItem.owner(diary).isEmpty()) {
            diary.set(TwohItems.DIARY_OWNER.get(), new DiaryOwner(player.getUUID(), player.getGameProfile().getName()));
        }
        int current = SinnerSoulLedger.effective(diary);
        TwohVoice.diaryCredit(player, current - 1, current);
        if (current == SinnerQuotas.current().total()) {
            broadcast(player, "message.rotp_twoh.diary_full.broadcast");
        }
    }

    public static boolean ascend(ServerPlayer player, ItemStack diary) {
        if (player.getUseItemRemainingTicks() > 0 || !TwohAscensionRite.readyToFinish(player, diary)) {
            return false;
        }
        boolean completed = false;
        try {
            completed = ascendFromTheWorld(player, diary);
            return completed;
        } finally {
            TwohAscensionRite.end(player, completed);
        }
    }

    /** Command entry point for evolving The World without a diary. */
    public static boolean ascend(ServerPlayer player) {
        return ascendFromTheWorld(player, ItemStack.EMPTY);
    }

    private static boolean ascendFromTheWorld(ServerPlayer player, ItemStack diary) {
        if (!TwohConfig.enabled()) {
            player.displayClientMessage(Component.translatable("message.rotp_twoh.twoh_disabled"), true);
            return false;
        }
        StandPower power = StandPower.get(player);
        if (power == null || power.getPowerType() != ModStands.THE_WORLD.get()
                || !player.isAlive() || !power.canUsePower()) {
            return false;
        }
        ResourceLocation destination = TheWorldOverHeavenAddon.STAND_ID;
        // Grandfathered holders can evolve within their family. The exact query also checks the destination form.
        var refusal = StandUniquenessApi.refusal(player, destination)
                .or(() -> StandUniquenessApi.exactStandRefusal(player, destination));
        if (refusal.isPresent()) {
            player.displayClientMessage(refusal.get(), true);
            player.displayClientMessage(Component.translatable("message.rotp_twoh.ascension.unique_taken"), false);
            return false;
        }

        StandTypePersistentData oldProgress = power.getCurTypeData();
        float trained = oldProgress == null ? 0 : oldProgress.getAbilityLearningProgressPoints(
                TimeStopLearning.getDefaultLearningName(power));
        var result = StandPowerTransitions.replace(power, ModStands.THE_WORLD.getId(),
                new StandInstance(TheWorldOverHeavenAddon.TWOH.get()), new TransitionContext(ASCENSION_SOURCE, player));
        if (!result.applied() || !TheWorldOverHeavenAddon.isTwoh(player)) {
            return false;
        }

        if (!diary.isEmpty() && !player.isCreative()) {
            diary.shrink(1);
        }
        preserveTimeStopTraining(power, trained);
        TwohSoulEnergy.grantAscension(player);
        var twoh = TheWorldOverHeavenAddon.TWOH.get();
        twoh.summon(player, power, entity -> {}, false);
        StandEntity stand = power.getSummonedStandEntity();
        if (stand != null) {
            // The ascension sound takes the place of the ordinary character summon shout.
            twoh.finalizeStandSummonFromAction(player, power, stand, true);
            TwohPayloads.sendAscension(player, stand.getId());
        }
        TwohVoice.ascensionFlash(player);
        if (stand != null) {
            TwohUtilityAbilities.playAscension(stand);
        }

        player.displayClientMessage(Component.translatable("message.rotp_twoh.ascension.success"), true);
        broadcast(player, "message.rotp_twoh.ascension.broadcast");
        return true;
    }

    static java.util.Optional<Component> announcement(ServerPlayer player, String key) {
        return TwohConfig.announceAscension() ? java.util.Optional.of(Component.translatable(key, player.getDisplayName()))
                : java.util.Optional.empty();
    }

    private static void broadcast(ServerPlayer player, String key) {
        announcement(player, key).ifPresent(message ->
                player.serverLevel().getServer().getPlayerList().broadcastSystemMessage(message, false));
    }

    private static void preserveTimeStopTraining(StandPower power, float trained) {
        StandTypePersistentData progress = power.getCurTypeData();
        if (progress != null && trained >= 0.0F) {
            String name = TimeStopLearning.getDefaultLearningName(power);
            int maximum = TimeStopLearning.getMaxTrainingPoints(power);
            float points = Math.min(Math.max(trained, progress.getAbilityLearningProgressPoints(name)), maximum);
            progress.setAbilityLearningProgressPoints(name, points, maximum, power);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        TwohAscensionRite.cancelled(player);
        if (!TwohConfig.regressOnDeath() || !TheWorldOverHeavenAddon.isTwoh(player)) {
            return;
        }
        Player killer = SinnerVessels.responsiblePlayer(event.getSource());
        if (killer != null && !killer.getUUID().equals(player.getUUID())) {
            CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            persisted.putBoolean(PENDING_REGRESSION, true);
            player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TwohAscensionRite.loggedOut(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.isEndConquered() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (persisted.getBoolean(PENDING_REGRESSION)) {
            persisted.remove(PENDING_REGRESSION);
            if (regress(player, true)) {
                player.displayClientMessage(Component.translatable("message.rotp_twoh.regress"), true);
            }
        }
    }

    public static boolean regress(ServerPlayer player) {
        return regress(player, false);
    }

    private static boolean regress(ServerPlayer player, boolean respawning) {
        StandPower power = PowerClass.STAND.attachGet(player);
        StandInstance world = new StandInstance(ModStands.THE_WORLD.get());
        TransitionContext context = new TransitionContext(REGRESSION_SOURCE, player);
        StandPowerTransitions.Result result;
        if (TheWorldOverHeavenAddon.isTwoh(player)) {
            result = StandPowerTransitions.replace(power, TheWorldOverHeavenAddon.STAND_ID, world, context);
        } else if (respawning && !power.hasPower()) {
            // The core may discard the player's current Stand on death before the respawn event.
            result = StandPowerTransitions.insert(power, world, context);
        } else {
            return false;
        }
        if (!result.applied() || power.getPowerType() != ModStands.THE_WORLD.get()) {
            return false;
        }
        TwohSoulEnergy.set(player, 0);
        return true;
    }
}
