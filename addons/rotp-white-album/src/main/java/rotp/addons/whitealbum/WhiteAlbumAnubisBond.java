package rotp.addons.whitealbum;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.anubis.api.BladeBond;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.api.BladeInfusion;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.strike.MoveView;
import rotp.addons.whitealbum.entity.WhiteAlbumControllerEntity;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

final class WhiteAlbumAnubisBond implements BladeBond, BladeInfusion {
    private static final float MAX_COLD_DAMAGE = 4.0F;
    private static final float CHILL_STAMINA = WhiteAlbumSpec.FREEZE_STAMINA_PER_TICK * 20;
    private static final int CHILL_TICKS = 60;

    static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            var chill = new WhiteAlbumAnubisBond();
            BladeBonds.register(chill);
            BladeInfusions.register(chill);
        });
    }

    @Override public String name() { return "chill"; }

    @Override
    public boolean isThere(LivingEntity holder) {
        if (!(holder instanceof Player) || WhiteAlbumAddon.controller(holder) == null) return false;
        if (holder.level().isClientSide()) {
            var view = GripView.of(holder);
            return view != null && view.lentTo().isEmpty();
        }
        var grip = Grips.of(holder);
        return grip != null && grip.loan() == null;
    }

    @Override
    public boolean canPay(LivingEntity holder) {
        return StandAbilityStamina.canPay(StandPower.get(holder), CHILL_STAMINA);
    }

    @Override
    public boolean pay(Wielder wielder) {
        if (!canPay(wielder.holder())) return false;
        StandPower power = StandPower.get(wielder.holder());
        return power.consumeStamina(StandAbilityStamina.effectiveCost(power, CHILL_STAMINA));
    }

    @Override public BladeCoat coat(Wielder wielder) { return new BladeCoat(BladeCoat.Kind.FROST); }

    @Override
    public void onStroke(Wielder wielder, LivingEntity struck) {
        if (wielder.body() instanceof ServerPlayer user && canChill(user, struck) && !DamageUtil.isImmuneToCold(struck)) {
            frost(user, struck, CHILL_TICKS, 1);
        }
    }

    private static boolean canChill(ServerPlayer user, LivingEntity struck) {
        WhiteAlbumControllerEntity controller = WhiteAlbumAddon.controller(user);
        return controller != null && !struck.isOnFire() && controller.canAttackEntity(struck)
                && !user.isAlliedTo(struck) && !CreatureBonds.isBondedTo(struck, user.getUUID())
                && (!(struck instanceof Player player) || !player.isCreative() && user.canHarmPlayer(player))
                && !PowerEffectImmunity.isImmune(struck, user, PowerEffectImmunity.Kind.VITALS);
    }

    @Override
    public void onBlow(Wielder wielder, LivingEntity struck) {
        if (!(wielder.body() instanceof ServerPlayer user) || !canChill(user, struck)) {
            return;
        }
        WhiteAlbumControllerEntity controller = WhiteAlbumAddon.controller(user);

        float damage = Math.min(MAX_COLD_DAMAGE, (float) controller.getAttackDamage() / 2.0F);
        if (!coldThroughCooldown(user, struck, damage)) return;
        // The infused stroke already laid its frost before this ordinary contact.
        MoveView move = wielder.grip().infusion() == this && BladeInfusions.runs(user) ? MoveView.of(user, 0) : null;
        if (move == null || move.act() != HolderAct.PHASING && move.act() != HolderAct.DRAW_SLASH) {
            frost(user, struck, WhiteAlbumSpec.AURA_EFFECT_TICKS, 0);
        }
    }

    private static void frost(ServerPlayer user, LivingEntity struck, int ticks, int amplifier) {
        if (!PowerEffectImmunity.isImmune(struck, user, PowerEffectImmunity.Kind.STATE)) {
            WhiteAlbumEffects.freeze(user, struck, ticks, amplifier);
        }
        user.serverLevel().sendParticles(WhiteAlbumAddon.ICE_SHARD.get(),
                struck.getX(), struck.getY(0.5D), struck.getZ(), 1, 0, 0, 0, 0);
    }

    // As in hurtThroughInvulTicks, but leave cold immunity and weakness to dealColdDamage.
    private static boolean coldThroughCooldown(ServerPlayer user, LivingEntity struck, float damage) {
        int cooldown = struck.invulnerableTime;
        float lastHurt = struck.lastHurt;
        struck.invulnerableTime = 0;
        try {
            return DamageUtil.dealColdDamage(struck, damage, user, null);
        }
        finally {
            struck.invulnerableTime = cooldown;
            struck.lastHurt = lastHurt;
        }
    }
}
