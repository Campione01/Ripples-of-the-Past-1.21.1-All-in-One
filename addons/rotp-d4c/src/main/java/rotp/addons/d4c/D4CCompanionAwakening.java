package rotp.addons.d4c;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** Companion custody supplies the authenticated items and body parts, never the owner's inventory. */
final class D4CCompanionAwakening {
    static final ResourceLocation TWOH = ResourceLocation.parse("rotp_twoh:the_world_over_heaven");
    // The corpse is a natural awakening item. Use the core's item rule even on servers that exempt commands.
    private static final MobStandSource SOURCE = MobStandSource.ARROW;

    private D4CCompanionAwakening() {}

    static void received(LivingEntity npc, List<ItemStack> stacks, Set<ResourceLocation> absorbed) {
        if (stacks.isEmpty() && absorbed.isEmpty() || !eligible(npc)) {
            return;
        }
        // Recheck the health threshold on later scans, even after a failed first-receipt roll.
        if (!D4CCorpseAwakenings.hasStand(npc) && D4CCorpseAwakenings.underHalf(npc)) {
            boolean arm = absorbed.contains(D4CAddon.SAINT_CORPSE_LEFT_ARM.getId())
                    || stacks.stream().anyMatch(stack -> stack.is(D4CAddon.SAINT_CORPSE_LEFT_ARM.get())
                            || stack.is(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
            D4CCorpseAwakenings.atHalfHealth(npc, arm, absorbed.contains(D4CAddon.SAINT_CORPSE_HEART.getId()));
        }
        D4CSaintCorpseAwakeningService.onReceived(npc, stacks, absorbed);
    }

    /** Call after validating custody and the seal, before consuming either. Only the caller commits the item move. */
    static boolean grantSealed(LivingEntity npc, ItemStack eye) {
        return eye.getCount() == 1 && eye.is(D4CAddon.SAINT_CORPSE_LEFT_EYE.get())
                && eligible(npc) && !D4CCorpseAwakenings.hasStand(npc)
                && D4CCorpseAwakenings.grant(npc, D4CCorpseAwakenings.sealedIn(eye),
                        D4CAddon.SAINT_CORPSE_LEFT_EYE.getId());
    }

    private static boolean eligible(LivingEntity npc) {
        return npc.level() instanceof ServerLevel level && level.getServer().isSameThread()
                && npc.isAlive() && !npc.isSpectator() && D4CCompanions.isCompanion(npc)
                && (!MobRules.LOADED || Boolean.TRUE.equals(MobRules.call(MobRules.ELIGIBLE, npc)));
    }

    static boolean allows(LivingEntity npc, ResourceLocation stand) {
        // The recipient-aware check includes the Maid in Heaven exemption, even for an ownerless maid.
        return !TWOH.equals(stand) && npc.level() instanceof ServerLevel level
                && (!MobRules.LOADED || Boolean.TRUE.equals(MobRules.call(MobRules.ALLOWS, npc, stand)))
                && StandUniquenessApi.canMobGain(level.getServer(), stand, SOURCE);
    }

    static void awakenRandom(LivingEntity npc, ResourceLocation source) {
        // An empty creature pool is a valid result. Never redraw from an unrestricted pool.
        if (MobRules.LOADED) {
            if (MobRules.call(MobRules.RANDOM, npc, SOURCE) instanceof StandType stand) {
                D4CCorpseAwakenings.grant(npc, new StandInstance(stand), source);
            }
            return;
        }
        List<StandType> pool = fallbackPool(npc);
        double total = pool.stream().mapToDouble(D4CCompanionAwakening::weight).sum();
        if (total <= 0.0D || !Double.isFinite(total)) {
            return;
        }
        double draw = npc.getRandom().nextDouble() * total;
        for (StandType stand : pool) {
            draw -= weight(stand);
            if (draw < 0.0D || stand == pool.getLast()) {
                D4CCorpseAwakenings.grant(npc, new StandInstance(stand), source);
                return;
            }
        }
    }

    static List<StandType> fallbackPool(LivingEntity npc) {
        // Without Stand-bearing Creatures the core has no generic mob picker. Use its enabled Arrow
        // candidates, weights, exclusions and player-held rule without creating a surrogate player.
        return StandUtil.standsForPlayerArrow()
                .filter(stand -> !StandUniquenessApi.isOnExcludedDisc(npc.getServer(), stand.getId()))
                .filter(stand -> allows(npc, stand.getId()) && weight(stand) > 0.0D).toList();
    }

    private static double weight(StandType stand) {
        double value = stand.getStandStats().getRandomWeight();
        return Double.isFinite(value) ? value : 0.0D;
    }

    /** Cache public method lookups only. The server can change its mob list and Stand choices while playing. */
    private static final class MobRules {
        static final boolean LOADED = ModList.get().isLoaded("rotp_mwp");
        private static boolean warned;
        @Nullable static final Method ELIGIBLE = find("isEligibleMob", Entity.class);
        @Nullable static final Method ALLOWS = find("allowsStand", LivingEntity.class, ResourceLocation.class);
        @Nullable static final Method RANDOM = find("randomStand", LivingEntity.class, MobStandSource.class);

        @Nullable
        private static Method find(String name, Class<?>... parameters) {
            if (!LOADED) return null;
            try {
                return Class.forName("rotp.addons.stand_bearing_creatures.util.MobPowerUtil").getMethod(name, parameters);
            }
            catch (ReflectiveOperationException | LinkageError error) {
                warn(error);
                return null;
            }
        }

        @Nullable
        static Object call(@Nullable Method method, Object... arguments) {
            if (method == null) return null;
            try {
                return method.invoke(null, arguments);
            }
            catch (ReflectiveOperationException | LinkageError error) {
                warn(error);
                return null;
            }
        }

        private static void warn(Throwable error) {
            if (!warned) {
                warned = true;
                LogUtils.getLogger().warn("D4C cannot verify the companion's Stand rules with rotp_mwp", error);
            }
        }
    }
}
