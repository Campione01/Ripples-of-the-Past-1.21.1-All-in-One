package rotp.addons.twoh.overwrite.past;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.past.PastDeed.Born;
import rotp.addons.twoh.overwrite.past.PastDeed.Built;
import rotp.addons.twoh.overwrite.past.PastDeed.Cause;
import rotp.addons.twoh.overwrite.past.PastDeed.Converted;
import rotp.addons.twoh.overwrite.past.PastDeed.StandGained;
import rotp.addons.twoh.overwrite.past.PastDeed.Way;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.MutationQuery;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/** How a being came to be what it is, where the game itself forgets it: who built or bore it, what it was before, its Stand. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class PastOrigins {
    private static final double BUILT_WITHIN_BLOCKS = 8;

    @Nullable private static Player builder;
    private static long builtAt;
    @Nullable private static LivingEntity struck;
    private static long struckAt;
    @Nullable private static Grant grant;

    /** The core asks before a Stand is given and says what gives it; afterwards nobody can tell. */
    private record Grant(UUID user, ResourceLocation stand, ResourceLocation source) {}

    private PastOrigins() {}

    static void forget() {
        builder = null;
        struck = null;
        grant = null;
    }

    @SubscribeEvent
    static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> StandPowerTransitions.registerMutationVeto(PastLogs.ID, PastOrigins::hears));
    }

    private static boolean hears(MutationQuery query) {
        if (PastWatch.isOn() && query.target() != null && !query.target().level().isClientSide() && query.slot() == 0) {
            grant = new Grant(query.target().getUUID(), query.replacement().getStandId(), query.context().source());
        }
        return false;
    }

    /** Called by the core's own record of fates, which hears of every Stand gained, lost or changed. */
    public static void standChanged(LivingEntity user, Optional<StandInstance> now) {
        if (now.isEmpty() || !PastWatch.watches(user)) return;
        ResourceLocation stand = now.get().getStandId();
        Grant given = grant != null && grant.user().equals(user.getUUID()) && grant.stand().equals(stand) ? grant : null;
        grant = null;
        PastWatch.later(() -> {
            StandPower power = StandPower.get(user);
            if (power == null || power.getStandInstance().filter(held -> held.getStandId().equals(stand)).isEmpty()) return;
            Way way = power.healingDamageFromArrow ? Way.ARROW : given == null ? Way.OTHER
                    : CorpsePower.PART_IDS.contains(given.source()) ? Way.CORPSE
                    : PastRules.current().standWays().getOrDefault(given.source(), Way.OTHER);
            if (way != Way.SAME_STAND) PastLogs.add(user, Optional.empty(), new StandGained(stand, way));
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void places(PlayerInteractEvent.RightClickBlock event) {
        if (!PastWatch.isOn() || event.getLevel().isClientSide()) return;
        builder = event.getEntity();
        builtAt = PastWatch.now(builder);
    }

    /** The last block of a golem or a wither lets it stand up at once. One from an egg or a command says so itself. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void standsUp(EntityJoinLevelEvent event) {
        if (builder == null || event.loadedFromDisk() || !(event.getEntity() instanceof Mob mob)
                || !(mob instanceof AbstractGolem || mob instanceof WitherBoss) || mob.getSpawnType() != null || mob.tickCount > 0
                || !PastWatch.watches(mob) || builtAt != PastWatch.now(mob) || builder.level() != mob.level()
                || builder.distanceToSqr(mob) > BUILT_WITHIN_BLOCKS * BUILT_WITHIN_BLOCKS) return;
        PastLogs.add(mob, Optional.of(PastBeing.of(builder)), new Built());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void born(BabyEntitySpawnEvent event) {
        if (event.getChild() != null && PastWatch.watches(event.getParentA())) {
            PastLogs.add(event.getChild(), Optional.of(PastBeing.of(event.getParentA())), new Born());
        }
    }

    /** By now the new being has the old one's past, and the ledger what was written in it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void converted(LivingConversionEvent.Post event) {
        LivingEntity old = event.getEntity();
        LivingEntity now = event.getOutcome();
        PastLog log = PastLogs.rewritten(now);
        if (log != null && log.tie() != null) PastWatch.later(() -> PastTies.changed(now));
        if (!PastWatch.watches(now)) return;
        Cause cause = old == struck && struckAt == PastWatch.now(old) ? Cause.STRUCK
                : now instanceof ZombieVillager ? Cause.BITTEN
                : now instanceof Drowned || old instanceof Husk ? Cause.DROWNED
                : old instanceof ZombieVillager && now instanceof Villager ? Cause.CURED
                : old instanceof Tadpole ? Cause.GROWN : Cause.CHANGED;
        PastLogs.add(now, Optional.empty(), new Converted(BuiltInRegistries.ENTITY_TYPE.getKey(old.getType()), cause, PastBody.of(old)));
    }

    /** Lightning that makes no other creature of it leaves a creeper charged and a mooshroom in its other colour. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void struck(EntityStruckByLightningEvent event) {
        if (!(event.getEntity() instanceof LivingEntity being) || !PastWatch.watches(being)) return;
        struck = being;
        struckAt = PastWatch.now(being);
        Object before = mark(being);
        PastWatch.later(() -> {
            if (being.isAlive() && !Objects.equals(before, mark(being))) {
                PastLogs.add(being, Optional.empty(), new Converted(BuiltInRegistries.ENTITY_TYPE.getKey(being.getType()),
                        Cause.STRUCK, Optional.empty()));
            }
        });
    }

    @Nullable
    private static Object mark(LivingEntity being) {
        return being instanceof Creeper creeper ? (Object) creeper.isPowered() : being instanceof MushroomCow cow ? cow.getVariant() : null;
    }
}
