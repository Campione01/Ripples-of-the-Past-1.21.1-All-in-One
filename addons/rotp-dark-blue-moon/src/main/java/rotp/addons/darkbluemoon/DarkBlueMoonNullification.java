package rotp.addons.darkbluemoon;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.darkbluemoon.effect.BarnacleBindEffect;
import rotp.addons.darkbluemoon.effect.DbmBoostEffect;
import rotp.addons.darkbluemoon.entity.DarkBlueMoonEntity;
import rotp.addons.darkbluemoon.entity.MiniTornadoEntity;
import rotp.addons.darkbluemoon.entity.WhirlpoolEntity;
import rotp.addons.darkbluemoon.util.BarnacleBinds;
import rotp.core.api.stand.StandAbilityFatigue;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Dark Blue Moon's rows of the Disabler table (R773), on the core's Stand nullification.
 * <ul>
 * <li>DB1: a Barnacle Bind on a creature in range ends by the Barnacle Cancel's own path (its barnacles fall off, the
 * bind and its record go), and the 20-tick cooldown lock the bind set on a bound Dark Blue Moon user is cleared. A bind
 * whose user is the caster stays.</li>
 * <li>DB2: the Whirlpools and Mini Tornadoes of other owners in range are discarded, as the Whirlpool Cancel discards a
 * whirlpool. Scale Shot and Barnacle Pull are the core's.</li>
 * <li>DB3: Vulnerability keeps no owner and comes off every creature in range. The water and rain boosts are the
 * user's and his Stand's own: they end on every creature in range but the caster and his Stand.</li>
 * <li>DB4: the Barnacle Trap of another user whose block is in range ends by the Trap Cancel's own path, and the
 * creatures it held are let go and, in the air, protected from the fall. The caster's own trap stays, and so do the
 * creatures held in its block's reach.</li>
 * </ul>
 */
@EventBusSubscriber(modid = DarkBlueMoonAddon.MOD_ID)
public final class DarkBlueMoonNullification {
    private DarkBlueMoonNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        List<DeferredHolder<MobEffect, DbmBoostEffect>> boosts = List.of(DarkBlueMoonAddon.DARK_BLUE_MOON_WATER_USER,
                DarkBlueMoonAddon.DARK_BLUE_MOON_WATER_STAND, DarkBlueMoonAddon.DARK_BLUE_MOON_RAIN_USER);
        // the traps end first, or the level tick binds a creature again within ticks of its release
        List<AABB> keptTraps = keptTraps(event, level);
        endAnotherUsersTraps(event, level);
        for (LivingEntity creature : level.getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            // a creature that a trap which stays holds keeps no bind record of its own and is not let go
            if (keptTraps.stream().noneMatch(creature.getBoundingBox()::intersects) || BarnacleBinds.userOf(creature) != null) {
                releaseBind(event, level, creature);
            }
            creature.removeEffect(DarkBlueMoonAddon.VULNERABILITY);
            if (!event.isCastersOwn(creature)) {
                boosts.forEach(boost -> DarkBlueMoonGameEvents.boost(creature, boost, false));
            }
        }
        for (WhirlpoolEntity whirlpool : level.getEntitiesOfClass(WhirlpoolEntity.class, event.getRegion(),
                whirlpool -> !whirlpool.isRemoved() && !event.isCaster(whirlpool.getOwnerUUID()))) {
            whirlpool.discard();
        }
        // a tornado whose owner is gone keeps no owner and ends with the rest
        for (MiniTornadoEntity tornado : level.getEntitiesOfClass(MiniTornadoEntity.class, event.getRegion(),
                tornado -> !tornado.isRemoved() && !event.isCastersOwn(tornado.getOwner()))) {
            tornado.discard();
        }
    }

    // DB4: the Barnacle Trap of another user whose block is in range ends by the Trap Cancel's own path (the trap is
    // cleared and its delay count reset), and what it held is let go like any bind. The caster's own trap stays, a
    // recalled Stand's trap that stays through the recall (DarkBlueMoonEntity.current) ends as well.
    private static void endAnotherUsersTraps(StandNullificationEvent event, ServerLevel level) {
        for (Player user : level.players()) {
            if (event.isCastersOwn(user)) {
                continue;
            }
            DarkBlueMoonEntity dbm = DarkBlueMoonEntity.current(user);
            if (dbm == null || !dbm.hasBarnacleTrap() || !event.isInRange(dbm.getBarnacleTrapPos())) {
                continue;
            }
            AABB area = trapArea(dbm);
            dbm.clearBarnacleTrap();
            dbm.resetBarnacleTrapDelay();
            // what the trap held may stand outside the box: it is let go with the trap
            for (LivingEntity held : level.getEntitiesOfClass(LivingEntity.class, area)) {
                releaseBind(event, level, held);
            }
        }
    }

    // The caster may be a creature; the other users whose traps end or stay are players.
    private static List<AABB> keptTraps(StandNullificationEvent event, ServerLevel level) {
        Set<LivingEntity> spared = new LinkedHashSet<>();
        spared.add(event.getCaster());
        for (Player user : level.players()) {
            if (event.isCastersOwn(user)) {
                spared.add(user);
            }
        }
        List<AABB> areas = new ArrayList<>();
        for (LivingEntity user : spared) {
            AABB area = trapArea(DarkBlueMoonEntity.current(user));
            if (area != null) {
                areas.add(area);
            }
        }
        return areas;
    }

    @Nullable
    private static AABB trapArea(@Nullable DarkBlueMoonEntity dbm) {
        return dbm != null && dbm.hasBarnacleTrap() ? new AABB(dbm.getBarnacleTrapPos()).inflate(1.0D) : null;
    }

    private static void releaseBind(StandNullificationEvent event, ServerLevel level, LivingEntity target) {
        if (!target.hasEffect(DarkBlueMoonAddon.BARNACLE_BIND) || event.isCaster(BarnacleBinds.userOf(target))) {
            return;
        }
        BarnacleBinds.removeAllBarnacles(level, target);
        BarnacleBinds.release(target);
        clearBindLock(target);
        if (!target.onGround()) {
            event.protectLanding(target);
        }
    }

    // the lock is a cooldown of at most LOCK_TICKS; a longer one on these abilities is the user's own use and stays
    private static void clearBindLock(LivingEntity target) {
        if (!(target instanceof Player player)) {
            return;
        }
        StandPower power = StandPower.get(player);
        if (power == null || !power.hasPower() || power.getPowerType() != DarkBlueMoonAddon.DARK_BLUE_MOON.get()) {
            return;
        }
        StandAbilityFatigue.withoutFatigue(() -> {
            for (String ability : DarkBlueMoonAddon.BARNACLE_BIND_COOLDOWN_ABILITIES) {
                if (power.getAbilityCooldown(ability) <= BarnacleBindEffect.LOCK_TICKS) {
                    power.setAbilityCooldown(ability, 0);
                }
            }
        });
    }
}
