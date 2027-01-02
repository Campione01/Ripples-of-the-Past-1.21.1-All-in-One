package rotp.addons.heyya;

import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;

public final class HeyYaAbility extends Ability {
    private final int cost;
    private static final DustParticleOptions LIME = new DustParticleOptions(new Vector3f(.64F, .84F, .22F), .85F);
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(.99F, .90F, .49F), .85F);

    HeyYaAbility(AbilityType<?> type, AbilityId id, int cost, int cooldown) {
        super(type, id);
        this.cost = cost;
        usageGroup = AbilityUsageGroup.UTILITY;
        if (cost == 0) passive();
        else cooldown(0, cooldown, 1.0F);
    }

    @Override public float getStaminaCost(Power<?> power) { return cost; }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        if (isPassive()) return ConditionCheck.NEGATIVE;
        ConditionCheck stun = checkPerformerStun(context);
        if (!stun.isPositive()) return stun;
        if (!(context instanceof StandPower power) || !power.isSummoned()) {
            // the core calls it for the press and asks again (StandCalledByPress)
            return ConditionCheck.NEGATIVE;
        }
        if (name().equals("lucky_break") && !power.getUser().level().isClientSide()
                && FortuneWrites.misfortune(power.getUser())) return ConditionCheck.NEGATIVE;
        if (name().equals("detour") && !Detour.canUse(power.getUser())) {
            return ConditionCheck.createNegative(Component.translatable("rotp_heyya.message.ride"));
        }
        return ConditionCheck.POSITIVE;
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf input) {
        if (!(level instanceof ServerLevel server)) return;
        perform(server, user, user, null, null);
    }

    /** A companion chooses its recipient on the server. Player input never supplies an ally or a mark. */
    public void advise(StandPower power, LivingEntity recipient, LivingEntity threat, BlockPos treasure) {
        LivingEntity user = power.getUser();
        perform((ServerLevel) user.level(), user, recipient, threat, treasure);
        setCooldownOnUse(power);
    }

    private void perform(ServerLevel server, LivingEntity user, LivingEntity recipient,
            LivingEntity threat, BlockPos treasure) {
        long now = server.getGameTime();
        HeyYaState state = HeyYaState.view(user);
        switch (name()) {
            case "cheer_on" -> {
                recipient.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
                recipient.removeEffect(MobEffects.WEAKNESS);
                recipient.removeEffect(MobEffects.DIG_SLOWDOWN);
                WindowEffects.cheer(recipient, user, now);
                if (recipient == user) state.cheer(user, now);
                AdviceState.cheered(user, recipient, now);
                server.playSound(null, user.blockPosition(), HeyYaMod.CHEER_VOICE.get(), SoundSource.VOICE, 1, 1);
                // A simultaneous private warning keeps the action bar. The cheer still plays its voice and sparks.
                if (user == recipient || state.pingAt() != now) message(recipient, "cheer");
                sparks(recipient, recipient.getY(.6));
            }
            case "foresight" -> {
                state.ping(user, now);
                if (user instanceof ServerPlayer player) Foresight.ping(player);
                else if (recipient instanceof ServerPlayer player) {
                    ForesightPayload.send(player, treasure, threat, user);
                    message(player, threat != null ? "foresight.warning" : "foresight.treasure");
                }
            }
            case "lucky_break" -> {
                if (FortuneWrites.misfortune(user)) return;
                state.prepare(user, now);
                sparks(user, user.getY() + .08);
                message(user, "cow");
            }
            case "detour" -> {
                state.startDetour(user, now + 200);
                Detour.tick(user);
                message(user, "detour");
            }
            default -> { return; }
        }
        StandAbilityStamina.consume(this, StandPower.get(user), cost, false);
    }

    static void whisper(ServerPlayer player) {
        Set<String> spoken = player.getData(HeyYaMod.SPOKEN);
        if (!lowHealth(player)) spoken.remove("courage");
        if (!(player.getVehicle() instanceof LivingEntity)) spoken.remove("gallop");
        var state = HeyYaState.view(player);
        long now = player.level().getGameTime();
        long lastCue = Math.max(Math.max(state.pingAt(), state.cheerAt()), state.luckAt());
        if (now - lastCue < 40) return;
        String key = momentKey(player, spoken);
        if (!key.isEmpty()) spoken.add(key);
        else if (Foresight.tellOfTreasure(player)) key = "treasure";
        else return;
        AdviceState.whispered(player, key);
    }

    static String whisperKey(ServerPlayer player) {
        String key = momentKey(player, Set.of());
        return key.isEmpty() && Foresight.nearTreasure(player) ? "treasure" : key;
    }

    private static String momentKey(ServerPlayer player, Set<String> spoken) {
        if (lowHealth(player) && !spoken.contains("courage")) return "courage";
        if (player.getVehicle() instanceof LivingEntity mount && mount.getKnownMovement().horizontalDistanceSqr() > .04
                && !spoken.contains("gallop")) return "gallop";
        return "";
    }

    private static boolean lowHealth(ServerPlayer player) {
        return player.getHealth() <= player.getMaxHealth() * .35F;
    }

    static void message(LivingEntity user, String key) {
        if (user instanceof ServerPlayer player) player.displayClientMessage(Component.translatable("rotp_heyya.message." + key), true);
    }

    static void sparks(LivingEntity user, double y) {
        var level = (ServerLevel) user.level();
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI * .5;
            level.sendParticles(i % 2 == 0 ? GOLD : LIME, user.getX() + .35 * Math.cos(a), y,
                    user.getZ() + .35 * Math.sin(a), 5, .085, .1, .085, 0);
        }
    }
}
