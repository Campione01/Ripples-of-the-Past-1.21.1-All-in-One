package rotp.addons.d4c;

import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import rotp.addons.d4c.network.D4CPayloads;
import rotp.addons.d4c.network.ReleasedStandPayload;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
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
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Stands awakened by the Saint's Corpse in a Standless player or companion. The left arm with the Spin power gives
 * Tusk ACT1, the absorbed heart gives D4C, both at half health or below. The left eye can seal a dying user's Stand
 * and give it to the next Standless recipient who absorbs it. Stands move through the core's contextual transitions,
 * as discs do. Only particles show the Resolve start. The effect would grant an unearned Resolve level.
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
        atHalfHealth(player, D4CSaintCorpse.hasPart(player, D4CAddon.SAINT_CORPSE_LEFT_ARM.getId()),
                D4CSaintCorpse.hasAbsorbed(player, D4CAddon.SAINT_CORPSE_HEART.get()));
    }

    static void atHalfHealth(LivingEntity holder, boolean hasLeftArm, boolean absorbedHeart) {
        if (hasLeftArm && hasSpin(holder) && awaken(holder, TUSK, D4CAddon.SAINT_CORPSE_LEFT_ARM.getId())) {
            return;
        }
        if (absorbedHeart) {
            awaken(holder, D4CAddon.D4C.getId(), D4CAddon.SAINT_CORPSE_HEART.getId());
        }
    }

    /** Tried again with every scan and hit, so a Stand that has a user already is passed over without a word. */
    private static boolean awaken(LivingEntity holder, ResourceLocation standId, ResourceLocation source) {
        return !(holder instanceof ServerPlayer player && !StandUniquenessApi.canPlayerGain(player, standId))
                && grant(holder, StandInstance.fromExistingStandId(standId), source);
    }

    @SubscribeEvent
    public static void onDamaged(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getNewDamage() > 0.0F) {
            check(player);
        }
        // A companion crosses half health on the hit too, not only on its next 20-tick scan.
        else if (event.getNewDamage() > 0.0F && event.getEntity().isAlive()
                && D4CCompanions.isCompanion(event.getEntity()) && !hasStand(event.getEntity())
                && underHalf(event.getEntity())) {
            D4CCompanions.scan(event.getEntity());
        }
    }

    static boolean underHalf(LivingEntity entity) {
        return entity.getHealth() <= entity.getMaxHealth() * D4CConfig.awakenHealthFraction();
    }

    static boolean hasStand(LivingEntity holder) {
        StandPower power = PowerClass.STAND.get(holder);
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

    /** All three companion routes share the same mob rules and contextual ownership change. */
    static boolean grant(LivingEntity holder, @Nullable StandInstance stand, ResourceLocation source) {
        if (!(holder.level() instanceof ServerLevel level) || stand == null || !stand.standExists()
                || StandUtil.isStandBanned(stand.getStandType(), false)
                || !(holder instanceof ServerPlayer) && !D4CCompanionAwakening.allows(holder, stand.getStandId())) {
            return false;
        }
        StandPower power = PowerClass.STAND.attachGet(holder);
        if (power == null || power.getStandInstance().isPresent()) {
            return false;
        }
        if (!StandPowerTransitions.insert(power, stand, new StandPowerTransitions.TransitionContext(source, holder))
                .applied()) {
            return false;
        }
        resolveStart(level, holder);
        if (holder instanceof ServerPlayer player) {
            player.sendSystemMessage(Component.translatable("message.rotp_d4c.corpse.awakened",
                    stand.getStandName(false)).withStyle(ChatFormatting.GOLD));
        }
        return true;
    }

    private static void resolveStart(ServerLevel level, LivingEntity holder) {
        level.sendParticles(ModParticles.RESOLVE.get(), holder.getX(), holder.getY(0.6D), holder.getZ(),
                48, 1.0D, 0.8D, 1.0D, 0.0D);
        level.sendParticles(D4CAddon.GOLD_LIGHT.get(), holder.getX(), holder.getY(0.6D), holder.getZ(),
                30, 0.5D, 0.8D, 0.5D, 0.02D);
        level.playSound(null, holder.getX(), holder.getY(), holder.getZ(), SoundEvents.BEACON_ACTIVATE,
                holder.getSoundSource(), 0.8F, 1.4F);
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
        sealEffects(level, from, 1.2F);
        return true;
    }

    private static void sealEffects(ServerLevel level, LivingEntity from, float volume) {
        level.sendParticles(D4CAddon.GOLD_LIGHT.get(), from.getX(), from.getY(0.6D), from.getZ(),
                40, 0.4D, 0.8D, 0.4D, 0.05D);
        level.playSound(null, from.getX(), from.getY(), from.getZ(), SoundEvents.SOUL_ESCAPE.value(),
                SoundSource.PLAYERS, volume, 0.6F);
    }

    static void released(ServerPlayer player, LivingEntity holder, @Nullable StandInstance stand) {
        sealEffects(player.serverLevel(), holder, 0.6F);
        if (stand != null && D4CPayloads.canReceive(player, ReleasedStandPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new ReleasedStandPayload(StandInstance.NetworkData.wrap(stand)));
        }
    }

    // Custody and space in the body have already been checked. A failed grant keeps the seal intact.
    static boolean acceptSeal(ServerPlayer player, LivingEntity holder, ItemStack eye) {
        StandInstance stand = sealedIn(eye);
        if (stand != null && !hasStand(holder)) {
            return holder == player ? grant(player, stand, D4CSaintCorpse.id(eye.getItem()))
                    : D4CCompanionAwakening.grantSealed(holder, eye, stand);
        }
        released(player, holder, stand);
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
        Stream<ItemStack> cursor = Stream.of(player.containerMenu.getCarried()).filter(stack -> usableEmptyEyes(player, stack));
        return Stream.concat(carried, cursor)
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
