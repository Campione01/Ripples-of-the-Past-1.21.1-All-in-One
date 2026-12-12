package rotp.addons.d4c;

import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModParticles;
import rotp.core.mechanics.standdisc.StandWrittenOnDisc;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Stands awakened by the Saint's Corpse (owner 2026-11-25; R773 corpse design, section 8), only for a player with no
 * Stand: the left arm with the Spin power gives Tusk ACT1, the absorbed heart gives D4C, both at half health or below;
 * each eye can seal the Stand of a Stand user dying near its carrier (or of its carrier) and give it to the next
 * Standless player who absorbs it. Stands move through the core's contextual transitions, as discs do. The Resolve
 * start is shown by its particles only: the Resolve effect would hand out a Resolve level that was not earned.
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CCorpseAwakenings {
    static final ResourceLocation TUSK = ResourceLocation.fromNamespaceAndPath("rotp_t", "tusk");
    private static final String SPIN_DATA = "rotp.addons.spin.power.SpinData";
    @Nullable
    private static Method spinOf;
    private static boolean spinMissing;

    private D4CCorpseAwakenings() {}

    // ------------------------------------------------------------------ the left arm and the heart

    /** The routes that need half health: from the 20-tick scan, a hit and an absorption. */
    static void check(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || hasStand(player) || !underHalf(player)) {
            return;
        }
        if (D4CSaintCorpse.hasPart(player, D4CSaintCorpse.id(D4CAddon.SAINT_CORPSE_LEFT_ARM.get()))
                && hasSpin(player)
                && grant(player, StandInstance.fromExistingStandId(TUSK), D4CAddon.SAINT_CORPSE_LEFT_ARM.getId())) {
            return;
        }
        if (D4CSaintCorpse.hasAbsorbed(player, D4CAddon.SAINT_CORPSE_HEART.get())) {
            grant(player, StandInstance.fromExistingStandId(D4CAddon.D4C.getId()), D4CAddon.SAINT_CORPSE_HEART.getId());
        }
    }

    @SubscribeEvent
    public static void onDamaged(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getNewDamage() > 0.0F) {
            check(player);
        }
    }

    static boolean underHalf(LivingEntity entity) {
        return entity.getHealth() <= entity.getMaxHealth() * D4CConfig.awakenHealthFraction();
    }

    static boolean hasStand(Player player) {
        StandPower power = PowerClass.STAND.get(player);
        return power != null && power.getStandInstance().isPresent();
    }

    /** The Spin power, as the Spin add-on keeps it; false without that add-on. */
    static boolean hasSpin(LivingEntity entity) {
        if (spinMissing || !ModList.get().isLoaded("rotp_spin")) {
            return false;
        }
        try {
            if (spinOf == null) {
                spinOf = Class.forName(SPIN_DATA).getMethod("of", LivingEntity.class);
            }
            return spinOf.invoke(null, entity) instanceof Optional<?> data && data.isPresent();
        }
        catch (ReflectiveOperationException | LinkageError error) {
            spinMissing = true;
            LogUtils.getLogger().warn("D4C could not read the Spin power for the corpse's Tusk awakening", error);
            return false;
        }
    }

    /** Gives a Standless player the Stand through the disc's path and shows the Resolve start. */
    static boolean grant(ServerPlayer player, @Nullable StandInstance stand, ResourceLocation source) {
        if (stand == null || StandUtil.isStandBanned(stand.getStandType(), false)) {
            return false;
        }
        PowerClass.STAND.attachPower(player);
        StandPower power = PowerClass.STAND.get(player);
        if (power == null || power.getStandInstance().isPresent()) {
            return false;
        }
        if (!StandPowerTransitions.insert(power, stand, new StandPowerTransitions.TransitionContext(source, player))
                .applied()) {
            return false;
        }
        resolveStart(player);
        player.sendSystemMessage(Component.translatable("message.rotp_d4c.corpse.awakened",
                stand.getStandName(false)).withStyle(ChatFormatting.GOLD));
        return true;
    }

    private static void resolveStart(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.sendParticles(ModParticles.RESOLVE.get(), player.getX(), player.getY(0.6D), player.getZ(),
                48, 1.0D, 0.8D, 1.0D, 0.0D);
        level.sendParticles(D4CAddon.GOLD_LIGHT.get(), player.getX(), player.getY(0.6D), player.getZ(),
                30, 0.5D, 0.8D, 0.5D, 0.02D);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.PLAYERS, 0.8F, 1.4F);
    }

    // ------------------------------------------------------------------ the eyes

    /** Seals before death custody moves the left eye into another inventory or into the world. */
    static void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (event.isCanceled() || !(dead.level() instanceof ServerLevel level)) {
            return;
        }
        StandPower power = StandPower.get(dead);
        if (power == null || power.getStandInstance().isEmpty()) {
            return;
        }
        ItemStack eyes = dead instanceof ServerPlayer player ? emptyCarriedEyes(player) : eyesNear(level, dead);
        if (eyes.isEmpty()) {
            return;
        }
        seal(power, dead, eyes);
    }

    static boolean seal(StandPower power, LivingEntity from, ItemStack eyes) {
        ResourceLocation standId = power.getStandInstance().map(StandInstance::getStandId).orElse(null);
        if (standId == null || !(from.level() instanceof ServerLevel level)
                || eyes.getCount() != 1 || !eyes.is(D4CAddon.SAINT_CORPSE_LEFT_EYE.get())
                || eyes.has(D4CSaintCorpse.SEALED_STAND.get())) {
            return false;
        }
        var registry = D4CCorpseRegistry.get(level.getServer());
        if (!registry.canSeal(eyes, level)) {
            return false;
        }
        StandPowerTransitions.Result taken = StandPowerTransitions.extract(power, standId,
                new StandPowerTransitions.TransitionContext(D4CSaintCorpse.id(eyes.getItem()), from));
        Optional<StandInstance> sealed = taken.applied() ? taken.previous() : Optional.empty();
        if (sealed.isEmpty()) {
            return false;
        }
        var disc = new StandWrittenOnDisc(sealed.get());
        registry.sealed(eyes, disc, level);
        eyes.set(D4CSaintCorpse.SEALED_STAND.get(), disc);
        level.sendParticles(D4CAddon.GOLD_LIGHT.get(), from.getX(), from.getY(0.6D), from.getZ(),
                40, 0.4D, 0.8D, 0.4D, 0.05D);
        level.playSound(null, from.getX(), from.getY(), from.getZ(), SoundEvents.SOUL_ESCAPE.value(),
                SoundSource.PLAYERS, 1.2F, 0.6F);
        return true;
    }

    private static ItemStack eyesNear(ServerLevel level, LivingEntity dead) {
        double radius = D4CConfig.sealRadius();
        return level.getEntitiesOfClass(ServerPlayer.class, dead.getBoundingBox().inflate(radius),
                        player -> player.distanceToSqr(dead) <= radius * radius).stream()
                .sorted(Comparator.comparingDouble((ServerPlayer player) -> player.distanceToSqr(dead))
                        .thenComparing(ServerPlayer::getUUID))
                .map(D4CCorpseAwakenings::emptyCarriedEyes)
                .filter(stack -> !stack.isEmpty())
                .findFirst().orElse(ItemStack.EMPTY);
    }

    private static boolean usableEmptyEyes(ServerPlayer player, ItemStack stack) {
        if (stack.getCount() != 1 || !stack.is(D4CAddon.SAINT_CORPSE_LEFT_EYE.get())
                || stack.has(D4CSaintCorpse.SEALED_STAND.get())) {
            return false;
        }
        var registry = D4CCorpseRegistry.get(player.server);
        return registry.canSeal(stack, player.serverLevel()) && registry.mayUseStack(player, stack);
    }

    /** An empty, verified left eye. Any seal on a right eye predates left-only sealing. */
    static ItemStack emptyCarriedEyes(ServerPlayer player) {
        var inventory = player.getInventory();
        Stream<ItemStack> carried = IntStream.range(0, inventory.getContainerSize())
                .mapToObj(inventory::getItem).filter(stack -> usableEmptyEyes(player, stack));
        Stream<ItemStack> worn = CuriosApi.getCuriosInventory(player)
                .stream().flatMap(handler -> handler.findCurios(stack -> usableEmptyEyes(player, stack)).stream())
                .map(curio -> curio.stack());
        Stream<ItemStack> nearbyInventory = Stream.of(D4CCorpseSlots.stack(player, D4CAddon.SAINT_CORPSE_LEFT_EYE.get()),
                player.containerMenu.getCarried()).filter(stack -> usableEmptyEyes(player, stack));
        return Stream.concat(Stream.concat(carried, worn), nearbyInventory)
                .min(Comparator.comparing(stack -> stack.get(D4CSaintCorpse.TOKEN.get()),
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .orElse(ItemStack.EMPTY);
    }

    /** The Stand sealed in these eyeballs, or null. */
    @Nullable
    static StandInstance sealedIn(ItemStack eyes) {
        StandWrittenOnDisc sealed = eyes.get(D4CSaintCorpse.SEALED_STAND.get());
        return D4CSaintCorpse.isEye(eyes.getItem()) && sealed != null && sealed.isValid()
                ? sealed.copyStandInstance() : null;
    }
}
