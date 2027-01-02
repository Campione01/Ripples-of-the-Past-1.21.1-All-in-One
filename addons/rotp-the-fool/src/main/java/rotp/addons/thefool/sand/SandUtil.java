package rotp.addons.thefool.sand;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.EventHooks;
import rotp.addons.thefool.TheFoolConfig;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;

public final class SandUtil {
    public static final String MSG_NO_SAND = "rotp_the_fool.message.not_enough_sand";
    public static final String MSG_NO_STAMINA = "rotp_the_fool.message.not_enough_stamina";
    private static final String MSG_NO_ABILITY_SAND = "rotp_the_fool.message.not_enough_sand_for";

    private SandUtil() {}

    public static ConditionCheck requireSand(Power<?> context, int moveCost) {
        LivingEntity user = context.getUser();
        // A punch pays before the new body joins the level, a sand attack after it joins.
        int units = moveCost + (context instanceof StandPower power && !power.isSummoned() ? TheFoolConfig.COMMON.costSummon.get() : 0);
        if (units <= 0 || SandManager.isFree(user)) {
            return ConditionCheck.POSITIVE;
        }
        boolean enough;
        if (user.level().isClientSide()) {
            long total = (long) ClientSandState.reservoir
                    + (long) ClientSandState.unitsPerBlock * (ClientSandState.inventoryBlocks + ClientSandState.worldBlocks);
            enough = total >= units;
        }
        else {
            enough = SandManager.canAfford(user, units);
        }
        return enough ? ConditionCheck.POSITIVE : ConditionCheck.createNegative(Component.translatable(MSG_NO_ABILITY_SAND, units));
    }

    public static ConditionCheck requireStamina(Ability ability, StandPower power, float stamina) {
        return stamina <= 0 || StandAbilityStamina.canPay(ability, power, stamina, false) ? ConditionCheck.POSITIVE
                : ConditionCheck.createNegative(Component.translatable(MSG_NO_STAMINA));
    }

    public static ConditionCheck requireBoth(Ability ability, StandPower power, int units, float stamina) {
        ConditionCheck sand = requireSand(power, units);
        return !sand.isPositive() ? sand : requireStamina(ability, power, stamina);
    }

    /** Whether the owner may put a sand construct there: a player where he may build, a mob where mobs may grief. */
    public static boolean mayBuild(LivingEntity owner, BlockPos pos) {
        if (!(owner.level() instanceof ServerLevel level)) {
            return false;
        }
        if (owner instanceof ServerPlayer player) {
            return level.mayInteract(player, pos)
                    && !player.blockActionRestricted(level, pos, player.gameMode.getGameModeForPlayer());
        }
        return EventHooks.canEntityGrief(level, owner);
    }

    public static void sandBurst(Level level, double x, double y, double z, int count, double spread, double speed) {
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState()),
                    x, y, z, count, spread, spread, spread, speed);
        }
    }

    public static void crumbleSound(Level level, double x, double y, double z) {
        level.playSound(null, x, y, z, SoundEvents.SAND_BREAK, SoundSource.NEUTRAL, 0.9F, 0.8F + level.random.nextFloat() * 0.4F);
    }
}
