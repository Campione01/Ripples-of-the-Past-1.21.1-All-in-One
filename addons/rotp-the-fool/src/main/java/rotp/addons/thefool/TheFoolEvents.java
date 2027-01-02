package rotp.addons.thefool;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.thefool.entity.SandCloneEntity;
import rotp.addons.thefool.entity.SandSpikeEntity;
import rotp.addons.thefool.network.SandSyncPayload;
import rotp.addons.thefool.sand.SandConstructs;
import rotp.addons.thefool.sand.SandData;
import rotp.addons.thefool.sand.SandManager;
import rotp.addons.thefool.sand.SandPrisons;
import rotp.addons.thefool.sand.SandUtil;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.standpower.StandPower;

@EventBusSubscriber(modid = TheFoolAddon.MOD_ID)
public final class TheFoolEvents {
    private static final int GLIDE_GRACE_TICKS = 40;

    private TheFoolEvents() {}

    public static boolean isFoolOwner(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.getPowerType() == TheFoolAddon.STAND.get();
    }

    public static boolean isFoolActive(LivingEntity user) {
        return isFoolOwner(user) && StandPower.get(user).isSummoned();
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            SandPrisons.get(level).tick(level);
            if (level.getGameTime() % 5L == 0L) {
                SandConstructs.get(level).tick(level);
            }
        }
    }

    @SubscribeEvent
    public static void onNullification(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        SandPrisons prisons = SandPrisons.get(level);
        // Contact applies to the supplied bodies, even if another prisoner overlaps one of them.
        List<LivingEntity> bodies = event.isContact() ? event.getContactBodies()
                : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(), LivingEntity::isAlive);
        for (LivingEntity body : bodies) {
            if (!body.isAlive() || !event.isInRange(body)) {
                continue;
            }
            prisons.releaseOnNullification(event, body);
            if (body instanceof SandCloneEntity clone && clone.getOwnerId() != null
                    && !event.isCaster(clone.getOwnerId())) {
                clone.crumble();
            }
            else if (!event.isCastersOwn(body)) {
                clearPersonalStates(event, body);
            }
        }
        if (!event.isContact()) {
            var spikes = level.getEntitiesOfClass(SandSpikeEntity.class, event.getRegion(),
                    spike -> spike.isAlive() && event.isInRange(spike)
                            && spike.getOwnerId() != null && !event.isCaster(spike.getOwnerId()));
            spikes.forEach(SandSpikeEntity::discard);
            SandConstructs.get(level).dispelWallsInRange(event);
        }
    }

    private static void clearPersonalStates(StandNullificationEvent.Others event, LivingEntity body) {
        boolean wasGliding = SandData.isGliding(body);
        if (wasGliding || SandData.isArmorActive(body)) {
            SandData.clearActiveStates(body);
            if (wasGliding) {
                event.protectLanding(body);
            }
            if (body instanceof ServerPlayer player) {
                sync(player);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!event.getEntity().level().isClientSide()) {
            tickPersonalStates(event.getEntity());
        }
    }

    /** The donor's player tick: personal states end without a manifested Fool, then glide and armor upkeep, then the sync. */
    public static void tickPersonalStates(Player player) {
        boolean changed = false;
        if ((SandData.isGliding(player) || SandData.isArmorActive(player)) && !isFoolActive(player)) {
            SandData.clearActiveStates(player);
            changed = true;
        }
        if (SandData.isGliding(player)) {
            changed |= SandData.getGlideTicks(player) == 1;
            changed |= tickGlide(player);
        }
        if (SandData.isArmorActive(player)) {
            changed |= SandData.getArmorTicks(player) == TheFoolConfig.COMMON.armorMaxTicks.get();
            changed |= tickArmor(player);
        }
        if (player instanceof ServerPlayer serverPlayer && (changed || player.tickCount % 10 == 0)) {
            sync(serverPlayer);
        }
    }

    private static boolean tickGlide(Player player) {
        if (!player.onGround() && !player.isInWater() && !player.isInLava() && !player.isPassenger()
                && SandManager.consume(player, TheFoolConfig.COMMON.costGlideTick.get())) {
            SandData.setGlideTicks(player, SandData.getGlideTicks(player) + 1);
            SandData.setLastGlideTime(player, player.level().getGameTime());
            player.fallDistance = 0.0F;
            // As slow as on the player's client: the server falls by itself too, and at its full speed it would touch
            // the ground blocks above it.
            Vec3 motion = player.getDeltaMovement();
            double fall = TheFoolConfig.COMMON.glideFall(SandData.isGlideImproved(player));
            if (motion.y < -fall) {
                player.setDeltaMovement(motion.x, -fall, motion.z);
            }
            if (player.tickCount % 3 == 0) {
                SandUtil.sandBurst(player.level(), player.getX(), player.getY() + 0.2, player.getZ(), 3, 0.35, 0.02);
            }
            return false;
        }
        SandData.setGlideTicks(player, 0);
        SandData.setLastGlideTime(player, player.level().getGameTime());
        return true;
    }

    private static boolean tickArmor(Player player) {
        int left = SandData.getArmorTicks(player) - 1;
        if (left > 0 && SandManager.consume(player, TheFoolConfig.COMMON.costArmorTick.get())) {
            SandData.setArmorTicks(player, left);
            if (player.tickCount % 4 == 0) {
                SandUtil.sandBurst(player.level(), player.getX(), player.getY() + 1.0, player.getZ(), 2, 0.4, 0.01);
            }
            return false;
        }
        SandData.setArmorTicks(player, 0);
        return true;
    }

    public static void sync(ServerPlayer player) {
        if (player.connection == null) {
            return;
        }
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        // whoever has lost The Fool still has to hear that he glides no more, but nobody searches the land for him
        int around = isFoolOwner(player) ? SandManager.countWorldBlocksCached(player) : 0;
        PacketDistributor.sendToPlayer(player, new SandSyncPayload(
                SandData.getReservoir(player), cfg.reservoirMax.get(), SandManager.countInventoryBlocks(player),
                around, cfg.unitsPerBlock.get(), SandData.isGliding(player),
                SandData.isGlideImproved(player), SandData.isArmorActive(player), SandData.getArmorTicks(player)));
    }

    /**
     * The donor's hurt hook ran on an admitted hit before armor. Here it is the admitted hit (LivingDamageEvent.Pre): the prison
     * threshold and the armor's cost read the hit's own amount before armor, and the armor takes its share off what is left.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDamage(LivingDamageEvent.Pre event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        var container = event.getContainer();
        float raw = container.getOriginalDamage();
        if (event.getSource() instanceof DamageSourceModified modified && modified.jojo_ripples$standPower() != null) {
            StandPower attackerPower = modified.jojo_ripples$standPower();
            LivingEntity attackerUser = attackerPower.getUser();
            SandPrisons.get(level).onTargetHurtByStand(level, victim, attackerUser, raw);
        }
        if (armorMeets(victim, event.getSource(), event.getNewDamage())) {
            if (SandManager.consume(victim, armorCost(victim, raw))) {
                event.setNewDamage(event.getNewDamage() * (1.0F - armorReduction(victim)));
                SandUtil.sandBurst(level, victim.getX(), victim.getY() + 1.0, victim.getZ(), 10, 0.4, 0.05);
            }
            else {
                SandData.setArmorTicks(victim, 0);
            }
        }
    }

    private static boolean armorMeets(LivingEntity victim, DamageSource source, float amount) {
        return SandData.isArmorActive(victim) && amount > 0.0F && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    private static float armorReduction(LivingEntity victim) {
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        return (float) (double) (SandData.isArmorImproved(victim) ? cfg.armorReductionImproved.get() : cfg.armorReduction.get());
    }

    /** In sand units, for a hit of this many health points before armor. */
    private static int armorCost(LivingEntity victim, float raw) {
        return (int) Math.ceil(raw * armorReduction(victim) / 2.0F) * TheFoolConfig.COMMON.armorSandPer2Hp.get();
    }

    /**
     * What {@link #onLivingDamage} will leave of a blow, told before it lands; changes nothing, server only. Only the amount
     * left by his armor is known here, so the sand is reckoned from that: with too little for the whole hit it is told too low.
     */
    static float pastArmor(LivingEntity victim, DamageSource source, float amount) {
        return armorMeets(victim, source, amount) && SandManager.canAfford(victim, armorCost(victim, amount))
                ? amount * (1.0F - armorReduction(victim)) : amount;
    }

    @SubscribeEvent
    public static void onKnockBack(LivingKnockBackEvent event) {
        LivingEntity e = event.getEntity();
        if (!e.level().isClientSide() && SandData.isArmorActive(e)) {
            TheFoolConfig cfg = TheFoolConfig.COMMON;
            double resist = SandData.isArmorImproved(e) ? cfg.armorKnockbackResistImproved.get() : cfg.armorKnockbackResist.get();
            event.setStrength((float) (event.getStrength() * (1.0 - resist)));
        }
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        LivingEntity e = event.getEntity();
        if (e instanceof Player && !e.level().isClientSide()) {
            long since = e.level().getGameTime() - SandData.getLastGlideTime(e);
            if (SandData.isGliding(e) || since >= 0L && since < GLIDE_GRACE_TICKS) {
                event.setDamageMultiplier(0.25F);
                event.setDistance(Math.min(event.getDistance(), 6.0F));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level() instanceof ServerLevel level) {
            SandPrisons prisons = SandPrisons.get(level);
            prisons.release(level, e.getUUID());
            prisons.releaseAllOf(level, e.getUUID());
            SandData.clearActiveStates(e);
            SandManager.forgetOwner(e.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            SandData.clearActiveStates(p);
            sync(p);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Player p = event.getEntity();
        if (p.level() instanceof ServerLevel level) {
            SandPrisons prisons = SandPrisons.get(level);
            prisons.releaseAllOf(level, p.getUUID());
            prisons.release(level, p.getUUID());
        }
        SandData.clearActiveStates(p);
        SandManager.forgetOwner(p.getUUID());
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        SandData.copy(event.getOriginal(), event.getEntity(), event.isWasDeath(), TheFoolConfig.COMMON.keepReservoirOnDeath.get());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            SandData.clearActiveStates(p);
            sync(p);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            sync(p);
        }
    }
}
