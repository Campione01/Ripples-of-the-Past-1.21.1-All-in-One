package rotp.addons.twoh;

import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.block.BlockLooks;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

public final class TwohSwitch {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation SOURCE = TheWorldOverHeavenAddon.id("master_switch");
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final Supplier<AttachmentType<UUID>> SUSPENDED = ATTACHMENTS.register("ascension_suspended",
            () -> AttachmentType.builder(() -> Util.NIL_UUID).serialize(UUIDUtil.STRING_CODEC).copyOnDeath().build());

    private TwohSwitch() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        modBus.addListener(ModConfigEvent.Loading.class, TwohSwitch::onConfig);
        modBus.addListener(ModConfigEvent.Reloading.class, TwohSwitch::onConfig);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> apply(event.getEntity()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> apply(event.getEntity()));
        AbilityRefusals.register(SOURCE, (ability, power, user) -> !TwohConfig.enabled()
                && ability.abilityType.registryKey.getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID)
                ? ConditionCheck.NEGATIVE : null);
    }

    private static void onConfig(ModConfigEvent event) {
        if (event.getConfig().getSpec() == TwohConfig.SERVER) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                server.execute(() -> refresh(server));
            }
        }
    }

    public static void refresh(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            apply(player);
        }
        LivingOverwriteHandlers.refreshEnforcement(server);
        BlockOverwrites.refreshSeals(server);
        BlockLooks.refresh(server);
        rotp.addons.twoh.worldrules.TwohWorldRules.resync(server);
    }

    private static void apply(Player entity) {
        if (entity instanceof ServerPlayer player) {
            apply(player);
        }
    }

    static void apply(ServerPlayer player) {
        boolean enabled = TwohConfig.enabled();
        if (!enabled) {
            rotp.addons.twoh.overwrite.OverwriteMarks.clear(player);
            TwohOverwriteRuntime.clear(player);
        }
        StandPower power = StandPower.get(player);
        if (power == null || !player.isAlive()) {
            return;
        }
        UUID token = player.getExistingData(SUSPENDED).orElse(null);
        if (token != null && !StandPowerTransitions.isTemporaryLoanActive(power, token)) {
            // The core has already ended this loan, for example through an operator's Stand command.
            player.removeData(SUSPENDED);
            token = null;
        }
        TransitionContext context = new TransitionContext(SOURCE, player);
        if (enabled) {
            if (token != null) {
                var restored = StandPowerTransitions.restoreTemporaryLoan(power, token, context);
                if (restored.applied()) {
                    player.removeData(SUSPENDED);
                }
                else {
                    LOGGER.warn("TWOH restoration deferred for {} ({})", player.getGameProfile().getName(), restored.status());
                }
            }
            return;
        }

        if (token == null && TheWorldOverHeavenAddon.isTwoh(player)) {
            // The core saves the original progression before cancelling its active Stand state.
            var suspended = StandPowerTransitions.beginTemporaryLoan(power, new StandInstance(ModStands.THE_WORLD.get()), context);
            if (suspended.applied()) {
                player.setData(SUSPENDED, suspended.token());
            }
            else {
                LOGGER.warn("TWOH suspension using ability refusals for {} ({})", player.getGameProfile().getName(), suspended.status());
            }
        }
        TwohTimeStop.endOvertime(player);
    }

    static boolean isSuspended(ServerPlayer player) {
        StandPower power = StandPower.get(player);
        return power != null && player.getExistingData(SUSPENDED)
                .filter(token -> StandPowerTransitions.isTemporaryLoanActive(power, token)).isPresent();
    }
}
