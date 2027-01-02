package rotp.addons.tubularbells;

import static rotp.addons.tubularbells.TubularBellsAddon.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;

@EventBusSubscriber(modid = MOD_ID)
public final class BellActions {
    private BellActions() {}

    private static boolean ready(LivingEntity user, ResourceLocation move) {
        StandPower power = StandPower.get(user);
        if (!(user.level() instanceof ServerLevel) || !user.isAlive() || power == null
                || power.getPowerType() != STAND.get() || !power.isSummoned()) return false;
        Ability ability = power.getAbility(move.getPath());
        return power.canUsePower(ability) && ability.checkConditions(power).isPositive();
    }

    private static void spend(LivingEntity user, ResourceLocation move) {
        StandPower power = StandPower.get(user);
        Ability ability = power.getAbility(move.getPath());
        StandAbilityStamina.consume(ability, power, ability.getStaminaCost(power), false);
        ability.setCooldownOnUse(power);
    }

    static boolean tag(LivingEntity user, Entity target) {
        if (!ready(user, SCENT)) return false;
        if (!Scent.tag(user, target)) return refuse(user, "no_scent");
        spend(user, SCENT);
        Vec3 origin = target == null ? mouth(user) : target.getBoundingBox().getCenter();
        for (int i = 0; i < 12; i++) {
            double angle = i * Math.PI / 6;
            ((ServerLevel) user.level()).sendParticles(ParticleTypes.END_ROD,
                    origin.x + Math.cos(angle) * 0.45, origin.y, origin.z + Math.sin(angle) * 0.45,
                    1, 0, 0, 0, 0);
        }
        return true;
    }

    static boolean revert(LivingEntity user) {
        if (!ready(user, REVERT)) return false;
        List<BalloonEntity> active = BellState.active(user);
        if (active.isEmpty()) return refuse(user, "no_balloons");
        spend(user, REVERT);
        active.forEach(balloon -> balloon.snap(user));
        return true;
    }

    static boolean inflating(LivingEntity user) {
        return BellState.present(user) && BellState.get(user).breath != null;
    }

    static boolean guarding(LivingEntity user) {
        return BellState.present(user) && BellState.get(user).guarding;
    }

    private static double trapReach(LivingEntity user) {
        return 8 * StandUserSize.stand(user).reachScale();
    }

    /** A held trap keeps the original material but picks the destination on release. */
    record Inflation(Metal.Stock metal, ResourceLocation move, Vec3 aim) implements HeldInput {
        @Override
        public void onKeyRelease(LivingEntity user) {
            BellState state = BellState.get(user);
            if (state.breath != this) return;
            Entity target = Scent.aim(user);
            double reach = trapReach(user);
            Vec3 point = target != null && user.distanceToSqr(target) <= reach * reach
                    ? target.position() : user.pick(reach, 1, false).getLocation();
            Vec3 offset = point.subtract(user.position());
            if (offset.lengthSqr() > reach * reach) point = user.position().add(offset.normalize().scale(reach - 0.001));
            state.breath = new Inflation(metal, move, point);
            state.holding = false;
            BellState.sync(user);
        }

        // Core pin 10 HeldInput: a release a time stop holds back ends the unpaid breath instead of leaving it held.
        public void onKeyReleaseBlocked(LivingEntity user) {
            if (BellState.present(user) && BellState.get(user).breath == this) cancelBreath(user);
        }
    }

    static HeldInput beginTrap(LivingEntity user) {
        return inflate(user, BalloonForm.PLATE, null) ? BellState.get(user).breath : null;
    }

    static boolean inflate(LivingEntity user, BalloonForm form, Vec3 aim) {
        ResourceLocation move = switch (form) {
            case DOG -> DOG;
            case SWAN -> SWANS;
            case CUSHION -> GUARD;
            case PLATE, SPIKE -> TRAP;
        };
        if (!ready(user, move) || form == BalloonForm.CUSHION && guarding(user)) return false;
        if (Airway.blocked(user)) {
            cancelBreath(user);
            Airway.recoil(user);
            return false;
        }
        BellState state = BellState.get(user);
        if (state.breath != null && state.breath.move().equals(move)) return false;
        Metal.Stock metal = Metal.select(user, form);
        if (metal == null) return refuse(user, "need_metal");
        if (capacity(user, metal) == 0) return refuse(user, "limit");
        if (form.trap() && aim != null && user.position().distanceToSqr(aim) > Mth.square(trapReach(user))) {
            return refuse(user, "out_of_reach");
        }
        // Changing shape before the exhale replaces only the unfinished, unpaid breath.
        state.breath = new Inflation(metal, move, aim);
        state.breathTicks = switch (form) {
            case DOG, PLATE, SPIKE -> 10;
            case SWAN -> 8;
            case CUSHION -> 5;
        };
        state.releaseAt = user.level().getGameTime() + state.breathTicks;
        state.holding = form.trap() && aim == null;
        user.level().playSound(null, user.blockPosition(), SoundEvents.BOTTLE_FILL_DRAGONBREATH,
                user.getSoundSource(), 0.6F, 1.45F);
        BellState.sync(user);
        return true;
    }

    static boolean hasRoomAndMetal(LivingEntity user, BalloonForm form) {
        Metal.Stock stock = Metal.select(user, form);
        return stock != null && capacity(user, stock) > 0;
    }

    private static int capacity(LivingEntity user, Metal.Stock metal) {
        BalloonForm form = metal.form();
        if (form == BalloonForm.CUSHION) return 1;
        var active = BellState.reserved(user);
        int room = 6 - active.size();
        if (form == BalloonForm.DOG) {
            long dogs = active.stream().filter(b -> b.form() == BalloonForm.DOG).count();
            return Math.max(0, Math.min(metal.count(), Math.min(room, 4 - (int) dogs)));
        }
        if (form.trap() && active.stream().filter(b -> b.form().trap()).count() >= 2) return 0;
        return room >= metal.count() ? metal.count() : 0;
    }

    private static void exhale(LivingEntity user, BellState state) {
        Inflation breath = state.breath;
        Metal.Stock metal = breath.metal();
        BalloonForm form = metal.form();
        int count = capacity(user, metal);
        ItemStack material = metal.material();
        clearBreath(state);
        var staged = new ArrayList<BalloonEntity>(count);
        Vec3 origin = switch (form) {
            case CUSHION -> BalloonEntity.cushionOrigin(user);
            case PLATE, SPIKE -> mouth(user).add(0, -0.3, 0);
            default -> mouth(user).add(0, -0.32, 0);
        };
        Vec3 anchor = form.trap() ? breath.aim().add(0, 3 * StandUserSize.moveSizeScale(user), 0) : null;
        Vec3 side = Vec3.directionFromRotation(0, user.getYHeadRot() + 90);
        for (int i = 0; i < count; i++) {
            BalloonEntity balloon = new BalloonEntity(BALLOON.get(), user.level());
            balloon.launch(user, form, origin.add(side.scale((i - (count - 1) / 2.0) * 0.48)));
            balloon.shape(ItemStack.EMPTY, anchor, false);
            if (form != BalloonForm.CUSHION && !balloon.canLaunch(metal)) {
                if (form.trap() || count == 1) continue;
                balloon.setPos(origin);
                if (!balloon.canLaunch(metal)) continue;
            }
            if (user.level().addFreshEntity(balloon)) staged.add(balloon);
        }
        // A canceled join pays nothing. A break veto must not leave a free animal or a guard behind.
        if (staged.isEmpty() || !metal.consume(user)) {
            staged.forEach(BalloonEntity::discard);
            refuse(user, staged.isEmpty() ? "limit" : "need_metal");
            BellState.sync(user);
            return;
        }
        spend(user, breath.move());
        // History follows the one payment through the first balloon until a sibling claims it.
        UUID batch = staged.size() > 1 && !material.isEmpty() ? staged.getFirst().getUUID() : null;
        for (BalloonEntity balloon : staged) {
            balloon.shape(material, anchor, batch != null);
            BellState.track(user, balloon, batch);
        }
        if (form == BalloonForm.CUSHION) {
            state.guarding = true;
            var speed = user.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) speed.addTransientModifier(new AttributeModifier(GUARD, -0.5,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        BellState.sync(user);
    }

    private static Vec3 mouth(LivingEntity user) {
        return user.getEyePosition().add(0, -0.14, 0).add(user.getLookAngle().scale(0.38));
    }

    static void stopGuard(LivingEntity user) {
        if (inflating(user) && BellState.get(user).breath.move().equals(GUARD)) cancelBreath(user);
        if (!guarding(user)) return;
        BellState.get(user).guarding = false;
        endGuardSpeed(user);
        BellState.sync(user);
    }

    private static boolean endGuardSpeed(LivingEntity user) {
        var speed = user.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed != null && speed.removeModifier(GUARD);
    }

    private static void clearBreath(BellState state) {
        state.breath = null;
        state.holding = false;
        state.breathTicks = 0;
        state.releaseAt = 0;
    }

    private static void cancelBreath(LivingEntity user) {
        if (!inflating(user)) return;
        clearBreath(BellState.get(user));
        BellState.sync(user);
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity user) || !(user.level() instanceof ServerLevel level)) return;
        StandPower power = StandPower.get(user);
        boolean owns = power != null && power.getPowerType() == STAND.get();
        boolean active = owns && power.isSummoned();
        if (active && user.tickCount % 10 == 0 && (Metal.shines(user.getMainHandItem())
                || Metal.shines(user.getOffhandItem()))) {
            Vec3 hand = user.getEyePosition().add(user.getLookAngle().scale(0.48)).add(0, -0.35, 0);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, hand.x, hand.y, hand.z, 1, 0.12, 0.05, 0.12, 0);
        }
        if (!BellState.present(user)) return;
        BellState state = BellState.get(user);
        // a body put back to another moment has the state of then, which is never on guard
        if (!state.guarding && endGuardSpeed(user)) BellState.sync(user);
        if (!owns || !user.isAlive() || ModStatusEffects.isStunned(user)) {
            cancelBreath(user);
            stopGuard(user);
            return;
        }
        if (!active) {
            stopGuard(user);
            if (user instanceof Player) cancelBreath(user);
        }
        if (state.breath == null) return;
        if (Airway.blocked(user)) {
            cancelBreath(user);
            Airway.recoil(user);
            return;
        }
        Vec3 puff = mouth(user);
        level.sendParticles(ParticleTypes.CLOUD, puff.x, puff.y, puff.z, 1, 0.02, 0.02, 0.02, 0.01);
        if (!state.holding && level.getGameTime() >= state.releaseAt) exhale(user, state);
    }

    @SubscribeEvent
    public static void knockback(LivingKnockBackEvent event) {
        if (!event.getEntity().level().isClientSide()) cancelBreath(event.getEntity());
    }

    @SubscribeEvent
    public static void incoming(LivingIncomingDamageEvent event) {
        LivingEntity user = event.getEntity();
        if (user.level().isClientSide() || !BellState.present(user)) return;
        var source = event.getSource();
        if (source.is(DamageTypes.IN_WALL)) {
            cancelBreath(user);
        }
        if (!guarding(user) || source.is(DamageTypeTags.BYPASSES_SHIELD)) return;
        Vec3 origin = source.getSourcePosition();
        if (origin != null && origin.subtract(user.getEyePosition()).dot(Vec3.directionFromRotation(0, user.getYHeadRot())) > 0) {
            event.setAmount(event.getAmount() * 0.5F);
        }
    }

    private static boolean refuse(LivingEntity user, String reason) {
        if (user instanceof Player player) {
            player.displayClientMessage(Component.translatable(MOD_ID + ".message." + reason), true);
        }
        return false;
    }
}
