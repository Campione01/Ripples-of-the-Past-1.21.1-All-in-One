package rotp.addons.anubis.strike;

import java.util.List;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import rotp.addons.anubis.api.BladeBond;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.api.BladeInfusion;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.grip.Grips;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.hamon.UndeadHamonBurn;
import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.api.hamon.UndeadHamonBurn.Weight;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.hamon.abilities.HamonMetalSilverOverdriveWeaponAbility;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.item.OilItem;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.JojoModUtil;

final class HamonBond implements BladeBond, BladeInfusion {
    private static final ResourceLocation HERMIT = ResourceLocation.fromNamespaceAndPath("rotp_zhp", "hermito_purple");
    private static final float ENERGY = 500;
    private static final float BLADE_DAMAGE = 1.5F;
    private static final float VINE_DAMAGE = 2.25F;
    // One Metal Silver Overdrive with a weapon.
    private static final float INFUSION_ENERGY = 750;

    /** So long everybody sees on the blade that a blow has carried Hamon. */
    private static final int SEEN_TICKS = 20;

    private static final class OilContact {
        int target;
        long tick;
    }

    private static final class HamonBlow {
        long tick = -SEEN_TICKS;
    }

    // The core deals the oil hit before taking the last use off the weapon.
    static void noteOil(DamageSource source, LivingEntity struck) {
        if (source.getDirectEntity() instanceof ServerPlayer player && source.getEntity() == player
                && OilItem.remainingOiledUses(player.getMainHandItem()).isPresent()) {
            Grip grip = Grips.of(player);
            if (grip != null) {
                OilContact oil = grip.state(OilContact.class, OilContact::new);
                oil.target = struck.getId();
                oil.tick = struck.level().getGameTime();
            }
        }
    }

    private static StandEntity vines(LivingEntity holder) {
        StandPower power = StandPower.get(holder);
        var vines = power != null && power.isSummoned() && HERMIT.equals(power.getPowerType().getId())
                ? power.getSummonedStandEntity() : null;
        return vines != null && vines.isAlive() ? vines : null;
    }

    @Override public String name() { return "hamon"; }

    @Override
    public boolean isThere(LivingEntity holder) {
        if (!(holder instanceof Player) || vines(holder) == null
                || PlayerPower.getPowerData(holder, ModPlayerPowers.HAMON).isEmpty()) return false;
        if (holder.level().isClientSide()) {
            GripView view = GripView.of(holder);
            return view != null && view.lentTo().isEmpty();
        }
        Grip grip = Grips.of(holder);
        return grip != null && grip.loan() == null;
    }

    @Override
    public boolean canPay(LivingEntity holder) {
        return PlayerPower.getPowerData(holder, ModPlayerPowers.HAMON)
                .filter(hamon -> hamon.getEnergy() >= INFUSION_ENERGY).isPresent();
    }

    @Override
    public boolean pay(Wielder wielder) {
        LivingEntity holder = wielder.holder();
        if (!canPay(holder)) return false;
        HamonData hamon = PlayerPower.getPowerData(holder, ModPlayerPowers.HAMON).orElseThrow();
        if (!hamon.consumeEnergy(INFUSION_ENERGY, holder)) return false;
        hamon.syncOnUpdate(holder);
        UndeadHamonBurn.move(holder, Weight.ofEnergy(INFUSION_ENERGY), Limb.MAIN_ARM);
        return true;
    }

    @Override public BladeCoat coat(Wielder wielder) { return new BladeCoat(BladeCoat.Kind.VINES); }

    @Override
    public void onStroke(Wielder wielder, LivingEntity struck) {
        conduct(wielder, struck, true);
    }

    @Override
    public void onBlow(Wielder wielder, LivingEntity struck) {
        conduct(wielder, struck, false);
    }

    private static void conduct(Wielder wielder, LivingEntity struck, boolean infused) {
        if (!(wielder.body() instanceof ServerPlayer player) || !struck.isAlive()) return;
        HamonData hamon = PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElse(null);
        if (hamon == null || !infused && hamon.getEnergy() < ENERGY) return;
        StandEntity vines = vines(player);
        boolean throughVines = vines != null;
        if (infused && !throughVines) return;
        LivingEntity victim = StandUtil.getStandUser(struck);
        if (player.isAlliedTo(victim) || CreatureBonds.isBondedTo(victim, player.getUUID())
                || victim instanceof Player other && (other.isCreative() || !player.canHarmPlayer(other))) return;
        boolean canHit = throughVines ? vines.canAttackEntity(struck)
                : DamageUtil.isNotFriendlyFire(player, victim) && JojoModUtil.canAttackAsIn116(player, struck)
                        && !(struck instanceof TamableAnimal pet && pet.isOwnedBy(player));
        if (!canHit) return;

        var action = LivingComponentAction.getCurEntityAction(player);
        if (action != null && action.ability instanceof HamonMetalSilverOverdriveWeaponAbility) return;
        OilContact oil = wielder.grip().state(OilContact.class, OilContact::new);
        if (oil.target == struck.getId() && oil.tick == struck.level().getGameTime()) return;

        if (PowerEffectImmunity.isImmune(struck, player, PowerEffectImmunity.Kind.VITALS)) return;
        if (infused) {
            HamonAbilityHelpers.hamonHurt(struck, VINE_DAMAGE, vines, player);
        } else if (HamonAbilityHelpers.hamonHurt(struck, player, throughVines ? VINE_DAMAGE : BLADE_DAMAGE)) {
            hamon.consumeEnergy(ENERGY, player);
            hamon.syncOnUpdate(player);
            UndeadHamonBurn.carriedBy(player, Limb.MAIN_ARM);
            if (!throughVines) wielder.grip().state(HamonBlow.class, HamonBlow::new).tick = struck.level().getGameTime();
        }
    }

    @Override
    public List<BladeCoat> coats(Wielder wielder) {
        long since = wielder.holder().level().getGameTime() - wielder.grip().state(HamonBlow.class, HamonBlow::new).tick;
        return !wielder.lent() && since >= 0 && since < SEEN_TICKS && vines(wielder.holder()) == null
                ? List.of(new BladeCoat(BladeCoat.Kind.HAMON)) : List.of();
    }
}
