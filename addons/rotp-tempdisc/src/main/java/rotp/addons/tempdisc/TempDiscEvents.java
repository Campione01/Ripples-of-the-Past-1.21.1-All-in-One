package rotp.addons.tempdisc;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.TrainableAbility;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = TempDiscAddon.MOD_ID)
public final class TempDiscEvents {
    static final ResourceLocation SOURCE = ResourceLocation.fromNamespaceAndPath(TempDiscAddon.MOD_ID, "temporary_disc");
    private static final String KEY = "rotp_tempdisc";
    private static final String DISC = "Disc";
    private static final String TOKEN = "LoanToken";
    private static final String TICKS = "TicksLeft";
    private static final String COOLDOWN = "DiscCooldownTicks";

    private TempDiscEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDisc(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.getAbilities().instabuild) {
            return;
        }
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof StandDiscItem)) {
            return;
        }
        CompoundTag pending = state(player);
        if (pending != null) {
            refuse(event, player, pending.hasUUID(TOKEN) ? "jojo.disc.loan" : "jojo.disc.cannot_use");
            return;
        }
        StandPower power = StandPower.get(player);
        StandInstance borrowed = StandDiscItem.getStandInstance(stack);
        if (power == null || !power.hasPower() || borrowed == null
                || power.getPowerType().getId().equals(borrowed.getStandId())
                || StandUtil.isStandBanned(borrowed.getStandType(), false)) {
            return;
        }
        // Ask before the mutation veto, which would send the same holder notice itself.
        if (power.temporaryLoanId() == null && borrowed.standExists()) {
            var held = StandUniquenessApi.refusal(player, borrowed.getStandId());
            if (held.isPresent()) {
                refuse(event, player, held.get());
                return;
            }
        }
        if (StandDiscItem.isPutOut(stack)
                && StandHolders.get(player.serverLevel().getServer()).getOnDisc(borrowed.getStandId()) <= 0) {
            refuse(event, player, "jojo.disc.unavailable");
            return;
        }
        Tag disc = stack.copyWithCount(1).save(player.registryAccess());
        var started = StandPowerTransitions.beginTemporaryLoan(power, borrowed, context(player));
        if (!started.applied() || started.token() == null) {
            refuse(event, player, switch (started.status()) {
                case INVALID_REPLACEMENT -> borrowed.standExists() ? "jojo.disc.duplicate" : "jojo.disc.unavailable";
                case VETOED -> power.temporaryLoanId() != null ? "jojo.disc.loan"
                        : power.hasPower() ? "jojo.disc.protected" : "jojo.disc.unavailable";
                case STAND_ALREADY_PRESENT, NO_STAND, SOURCE_MISMATCH -> "jojo.disc.changed";
                default -> "jojo.disc.cannot_use";
            });
            return;
        }
        CompoundTag data = new CompoundTag();
        data.put(DISC, disc);
        data.putUUID(TOKEN, started.token());
        data.putInt(TICKS, TempDiscAddon.DURATION_SECONDS.get() * 20);
        putState(player, data);
        stack.shrink(1);
        cancel(event, InteractionResult.SUCCESS);
        copyProgression(power, started.originalResolveLevel(), started.originalProgressionSkipped());
    }

    private static void copyProgression(StandPower power, int level, boolean skipped) {
        if (skipped) {
            power.skipProgression();
            return;
        }
        power.setResolveLevel(Math.min(level, power.getMaxResolveLevel()));
        var data = power.getCurTypeData();
        if (data == null) {
            return;
        }
        Set<String> trained = new HashSet<>();
        for (Ability ability : power.getMoveset().abilities.values()) {
            if (ability instanceof TrainableAbility trainable && ability.isAbilityUnlocked(power)) {
                String key = trainable.getLearningAbilityName();
                if (key != null && data.getAbilityLearningProgressPoints(key) >= 0.0F && trained.add(key)) {
                    float max = trainable.getMaxTrainingPoints(power);
                    data.setAbilityLearningProgressPoints(key, max, max, power);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive()) {
            return;
        }
        ActionBarLine.tick(player);
        CompoundTag data = state(player);
        if (data == null) {
            return;
        }
        if (data.hasUUID(TOKEN)) {
            StandPower power = StandPower.get(player);
            // A command or a direct Stand change aborted the loan and the core already restored the Stand: only the
            // disc is owed, and an abort starts no cooldown.
            if (power != null && !StandPowerTransitions.isTemporaryLoanActive(power, data.getUUID(TOKEN))) {
                data.remove(TOKEN);
                data.remove(TICKS);
                deliverDisc(player, data);
                forgetEmpty(player, data);
                return;
            }
            int remaining = Math.max(0, data.getInt(TICKS) - 1);
            data.putInt(TICKS, remaining);
            if (remaining != 0) {
                showTimer(player, remaining);
                return;
            }
            if (power == null || !StandPowerTransitions.restoreTemporaryLoan(power, data.getUUID(TOKEN), context(player)).applied()) {
                return;
            }
            data.remove(TOKEN);
            data.remove(TICKS);
            int cooldown = TempDiscAddon.COOLDOWN_SECONDS.get() * 20;
            if (cooldown > 0) {
                data.putInt(COOLDOWN, cooldown);
            }
            deliverDisc(player, data);
            forgetEmpty(player, data);
            return;
        }
        if (data.contains(DISC)) {
            deliverDisc(player, data);
        }
        int cooldown = data.getInt(COOLDOWN);
        if (cooldown > 1) {
            data.putInt(COOLDOWN, cooldown - 1);
            showTimer(player, cooldown - 1);
        }
        else {
            data.remove(COOLDOWN);
        }
        forgetEmpty(player, data);
    }

    private static void deliverDisc(ServerPlayer player, CompoundTag data) {
        Tag encoded = data.get(DISC);
        if (encoded == null) {
            return;
        }
        ItemStack disc = ItemStack.parse(player.registryAccess(), encoded).orElse(ItemStack.EMPTY);
        if (disc.getCount() != 1 || !(disc.getItem() instanceof StandDiscItem)) {
            return; // Preserve undecodable escrow for recovery.
        }
        player.getInventory().add(disc);
        if (disc.isEmpty()) {
            data.remove(DISC);
            return;
        }
        ItemEntity returned = new ItemEntity(player.serverLevel(), player.getX(), player.getY() + 0.5D, player.getZ(), disc);
        returned.setDefaultPickUpDelay();
        if (player.serverLevel().addFreshEntity(returned)) {
            data.remove(DISC);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ActionBarLine.forget(player);
        }
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag old = state(event.getOriginal());
        if (old != null) {
            putState(event.getEntity(), old.copy());
        }
    }

    private static TransitionContext context(ServerPlayer player) {
        return new TransitionContext(SOURCE, player);
    }

    @Nullable
    private static CompoundTag state(Player player) {
        if (player.getPersistentData().get(Player.PERSISTED_NBT_TAG) instanceof CompoundTag persisted
                && persisted.get(KEY) instanceof CompoundTag data) {
            return data;
        }
        return null;
    }

    private static void putState(Player player, CompoundTag data) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        persisted.put(KEY, data);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    private static void forgetEmpty(Player player, CompoundTag data) {
        if (data.isEmpty()) {
            player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).remove(KEY);
        }
    }

    private static void showTimer(ServerPlayer player, int ticks) {
        if (ticks > 0 && ticks % 20 == 0 && !ActionBarLine.held(player)) {
            int seconds = ticks / 20;
            ActionBarLine.showCountdown(player, Component.literal(String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)));
        }
    }

    private static void refuse(PlayerInteractEvent.RightClickItem event, ServerPlayer player, String key) {
        refuse(event, player, Component.translatable(key));
    }

    private static void refuse(PlayerInteractEvent.RightClickItem event, ServerPlayer player, Component reason) {
        player.displayClientMessage(reason, true);
        ActionBarLine.hold(player);
        cancel(event, InteractionResult.FAIL);
    }

    private static void cancel(PlayerInteractEvent.RightClickItem event, InteractionResult result) {
        event.setCancellationResult(result);
        event.setCanceled(true);
    }
}
