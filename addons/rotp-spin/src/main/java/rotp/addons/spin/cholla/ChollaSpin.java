package rotp.addons.spin.cholla;

import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.windcharge.AbstractWindCharge;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.ChollaConfig;
import rotp.addons.spin.config.ChollaNeedleConfig;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.entity.SpunBlockEntity;
import rotp.addons.spin.entity.SpunItemEntity;
import rotp.addons.spin.entity.SteelBallEntity;
import rotp.addons.spin.item.SteelBallItem;
import rotp.addons.spin.power.SpinData;
import rotp.addons.spin.power.SpinLessons;
import rotp.addons.spin.power.SpinResonance;
import rotp.core.api.hamon.HamonBlockContactEvent;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandUtil;

@EventBusSubscriber(modid = SpinAddon.MOD_ID)
public final class ChollaSpin {
    static final String GOLDEN = "rotp_golden_spin";
    private static final String NAIL = "rotp_spin_nail";
    private static final boolean TUSK = ModList.get().isLoaded("rotp_t");

    private ChollaSpin() {}

    // Load the optional host classes only when Tusk is present. ACT1 shots carry no scoreboard tag.
    private static final class TuskShots {
        static boolean carries(Entity source) {
            return source instanceof rotp.addons.tusk.entity.NailEntity
                    || source instanceof rotp.addons.tusk.entity.NailAirBladeEntity
                    || source instanceof rotp.addons.tusk.entity.NailHoleEntity;
        }

        static boolean golden(Entity source) {
            return source instanceof rotp.addons.tusk.entity.NailEntity nail
                    && (nail.isGolden() || nail.carrierGolden() || nail.getSpinCharge() > 0)
                    || source instanceof rotp.addons.tusk.entity.NailHoleEntity hole && hole.carrierGolden();
        }

        static LivingEntity holeOwner(Entity source) {
            return source instanceof rotp.addons.tusk.entity.NailHoleEntity hole ? hole.getUser() : null;
        }
    }

    static boolean tagged(Entity source) {
        return source.getTags().contains(NAIL) || source.getTags().contains(GOLDEN);
    }

    // Both switches name Spin guidance. With either off, a spinning ball is an ordinary projectile.
    static boolean guidance() {
        return ChollaConfig.SPIN.get() && ChollaConfig.SPIN_ENABLED.get();
    }

    private static boolean spinning(SteelBallEntity ball) {
        return ball.isSpinning() && !ball.isSatellite() && !ball.isStoneSphere() && !ball.isReturning();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void impact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (shot instanceof ChollaNeedleEntity || !(shot.level() instanceof ServerLevel level)
                || !ChollaField.active(level)) return;
        var hit = event.getRayTraceResult();
        if (shot instanceof SteelBallEntity ball && spinning(ball) && guidance()) {
            if (hit instanceof BlockHitResult block) {
                // Preserve the original pulse before a ricochet, Scan or return.
                wake(level, ball, ball.position(), hit.getLocation(), true);
                if (level.getBlockState(block.getBlockPos()).is(ChollaContent.CACTUS.get())) event.setCanceled(true);
            } else {
                wake(level, ball, ball.position(), hit.getLocation(), false);
            }
            return;
        }
        if (carrier(shot)) wake(level, shot, shot.position(), hit.getLocation(), false);
        BlockPos block = hit instanceof BlockHitResult result ? result.getBlockPos() : null;
        if (block != null && level.getBlockEntity(block) instanceof ChollaBlockEntity plant && !charged(shot)) {
            touch(level, plant, shot);
        }
        sweep(level, shot, shot.position(), hit.getLocation(), block);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void motion(EntityTickEvent.Post event) {
        Entity source = event.getEntity();
        if (!(source instanceof Projectile || source instanceof ItemEntity || tagged(source) || TUSK && TuskShots.carries(source))
                || source instanceof ChollaNeedleEntity && !tagged(source) || !(source.level() instanceof ServerLevel level)
                || !source.isAlive() || !ChollaField.active(level)) return;
        Vec3 from = source.getPosition(0);
        Vec3 to = source.position();
        if (source instanceof AbstractWindCharge) {
            double radius = ChollaConfig.WIND.get();
            if (radius <= 0) return;
            var gust = ChollaVolley.wind(level, to, source.getDeltaMovement(), true);
            ChollaField.get(level).visit(level, new AABB(from, to).inflate(radius), plant -> {
                if (crosses(plant, from, to)) plant.offer(gust);
            });
            return;
        }
        if (!from.equals(to) && !(source instanceof ChollaNeedleEntity)) sweep(level, source, from, to, null);
        if (!guidance()) return;
        if (source instanceof SteelBallEntity ball) {
            if (!spinning(ball)) return;
            boolean grounded = ball.isInGround() || ball.onGround() || !ball.canBeSteered();
            int pulse = ChollaConfig.PULSE.get();
            if (grounded && (pulse == 0 || ball.tickCount % pulse != 0)) return;
            wake(level, ball, from, to, grounded);
        } else if ((tagged(source) && ChollaConfig.NAILS.get() || carrier(source))
                && (!from.equals(to) || source.getDeltaMovement().lengthSqr() > 0)) {
            wake(level, source, from, to, false);
        }
    }

    private static boolean carrier(Entity source) {
        return guidance()
                && (source instanceof SpunItemEntity || source instanceof SpunBlockEntity
                || ChollaConfig.NAILS.get() && (tagged(source) || TUSK && TuskShots.carries(source)));
    }

    static boolean charged(Projectile shot) {
        return ChollaConfig.HAMON.get() && shot.hasData(ModDataAttachmentTypes.PROJECTILE_HAMON_CHARGE)
                && shot.getData(ModDataAttachmentTypes.PROJECTILE_HAMON_CHARGE).hasHamonCharge();
    }

    // The plant has no collision shape. Include fast shots that cross it between two ticks, up to the first impact.
    private static void sweep(ServerLevel level, Entity source, Vec3 from, Vec3 to, @Nullable BlockPos impact) {
        if (source instanceof ItemEntity item) {
            if (!ChollaConfig.HAMON.get() || !item.hasData(ModDataAttachmentTypes.HAMON_CHARGE)) return;
            var charge = item.getData(ModDataAttachmentTypes.HAMON_CHARGE).getHamonCharge();
            if (charge == null || !(charge.getUser(level) instanceof LivingEntity user)) return;
            ChollaField.get(level).visit(level, new AABB(from, to), plant -> {
                if (crosses(plant, from, to)) HamonBlockContactEvent.post(level, plant.getBlockPos(),
                        plant.getBlockState(), user, HamonBlockContactEvent.Kind.PROJECTILE);
            });
        } else if (source instanceof Projectile shot && !(shot instanceof SteelBallEntity ball && spinning(ball) && guidance())) {
            ChollaField.get(level).visit(level, new AABB(from, to), plant -> {
                if (!plant.getBlockPos().equals(impact) && crosses(plant, from, to)) touch(level, plant, shot);
            });
        }
    }

    static void touch(ServerLevel level, ChollaBlockEntity plant, Projectile shot) {
        if (shot instanceof ChollaNeedleEntity || !plant.listening(level)) return;
        LivingEntity user = owner(shot);
        if (shot instanceof SteelBallEntity ball && spinning(ball) && guidance()) {
            wake(level, ball, ball.position(), plant.center, true);
        } else if (user != null && carrier(shot)) {
            guide(level, plant, user, shot.getUUID(), shot.getDeltaMovement().normalize(), false,
                    shot.getTags().contains(GOLDEN) || TUSK && TuskShots.golden(shot));
        } else if (user != null && charged(shot)) {
            HamonBlockContactEvent.postProjectile(level, plant.getBlockPos(), plant.getBlockState(), user, shot);
        } else if (ChollaConfig.PROJECTILE_HIT.get() && !(shot instanceof AbstractWindCharge)) {
            int range = ChollaConfig.WILD_RANGE.get();
            LivingEntity victim = user != null && ChollaVolley.valid(user) && user.distanceToSqr(plant.center) <= range * range
                    ? user : ChollaAirflow.startledTarget(level, plant.center);
            plant.offer(ChollaVolley.at(3, victim));
        }
    }

    @SubscribeEvent
    public static void hamon(HamonBlockContactEvent event) {
        ServerLevel level = event.getLevel();
        if (ChollaConfig.HAMON.get() && !(event.getProjectile() instanceof ChollaNeedleEntity)
                && event.getState().is(ChollaContent.CACTUS.get())
                && level.getBlockEntity(event.getPos()) instanceof ChollaBlockEntity plant && plant.listening(level)) {
            plant.strike(ChollaVolley.hamon(level, plant.center, StandUtil.getStandUser(event.getUser())));
        }
    }

    /** Returns whether the plant took the volley; a resting, empty or busier plant ignores the strike. */
    public static boolean strike(ServerLevel level, ChollaBlockEntity plant, LivingEntity user, boolean chipped) {
        return guidance() && plant.listening(level)
                && guide(level, plant, user, UUID.randomUUID(), user.getLookAngle(), chipped, false);
    }

    private static boolean guide(ServerLevel level, ChollaBlockEntity plant, LivingEntity user, UUID id, Vec3 axis,
            boolean chipped, boolean goldenShot) {
        int lesson = SpinData.effectiveLessonOf(user);
        boolean surge = !chipped && ChollaNeedleConfig.SUPER_ENABLED.get() && ChollaConfig.SUPER_RADIUS.get() > 0
                && lesson >= SpinLessons.MAX
                && SpinData.of(user).map(data -> data.hasSuperSpin(level.getGameTime())).orElse(false);
        boolean golden = !chipped && ChollaNeedleConfig.GOLDEN_ENABLED.get()
                && (goldenShot || SpinData.goldenMultiplier(level, user, false) > 1);
        int count = surge && ChollaConfig.SUPER_DUMP.get() ? ChollaConfig.MAX_NEEDLES.get()
                : golden ? ChollaConfig.GOLD_COUNT.get() : ChollaConfig.VOLLEY.get();
        Vec3 direction = surge ? Vec3.ZERO : axis;
        return plant.strike(new ChollaVolley(surge ? 7 : 6, count, user, id, lesson, golden, surge, false, direction,
                ChollaVolley.aim(level, plant.center, direction, ChollaConfig.TARGET.get(), user)));
    }

    @Nullable
    private static LivingEntity owner(Entity source) {
        LivingEntity user = source instanceof TraceableEntity trace && trace.getOwner() instanceof LivingEntity living
                ? living : source instanceof OwnableEntity owned ? owned.getOwner() : TUSK ? TuskShots.holeOwner(source) : null;
        return user == null ? null : StandUtil.getStandUser(user);
    }

    public static int resonance(ServerLevel level, SteelBallEntity ball, LivingEntity owner) {
        double radius = SpinConfig.RESONANCE_RADIUS.get();
        if (radius <= 0 || !SpinConfig.RESONANCE_ENABLED.get() || ChollaConfig.RESONANCE.get() == 0) return 0;
        int sources = level.getEntities(ball, owner.getBoundingBox().inflate(radius), other -> other.isAlive()
                && (other instanceof SteelBallEntity steel && steel.isSpinning() && !steel.isSatellite()
                    || other instanceof SpunBlockEntity
                    || other instanceof SpunItemEntity && other.getDeltaMovement().lengthSqr() > 1.0E-4)).size();
        int count = SpinResonance.effectiveSources(sources, SpinConfig.RESONANCE_MAX_SOURCES.get());
        return Math.min(count * ChollaConfig.RESONANCE.get(), ChollaConfig.MAX_BONUS.get());
    }

    private static boolean crosses(ChollaBlockEntity plant, Vec3 from, Vec3 to) {
        AABB crown = new AABB(plant.getBlockPos()).deflate(0.125, 0, 0.125);
        return crown.contains(from) || crown.contains(to) || crown.clip(from, to).isPresent();
    }

    static void wake(ServerLevel level, Entity source, Vec3 from, Vec3 to, boolean ground) {
        if (!level.hasNearbyAlivePlayer(to.x, to.y, to.z, ChollaConfig.ACTIVE_RADIUS.get()
                + Math.max(ChollaConfig.SUPER_RADIUS.get(), Math.max(ChollaConfig.GROUND.get() + ChollaConfig.MAX_BONUS.get(),
                        Math.max(ChollaConfig.NAIL_RANGE.get(), ChollaConfig.FLYBY.get()))) + from.distanceTo(to))) return;
        LivingEntity owner = owner(source);
        SteelBallEntity ball = source instanceof SteelBallEntity steel ? steel : null;
        boolean intact = ball == null || !SteelBallItem.isChipped(ball.getPickupItemStackOrigin());
        int lesson = owner != null ? SpinData.effectiveLessonOf(owner) : 0;
        boolean guided = ball != null || carrier(source);
        boolean surge = guided && owner != null && intact && lesson >= SpinLessons.MAX
                && ChollaNeedleConfig.SUPER_ENABLED.get() && ChollaConfig.SUPER_RADIUS.get() > 0
                && SpinData.of(owner).map(data -> data.hasSuperSpin(level.getGameTime())).orElse(false);
        boolean golden = intact && ChollaNeedleConfig.GOLDEN_ENABLED.get() && (source.getTags().contains(GOLDEN)
                || guided && (TUSK && TuskShots.golden(source)
                || owner != null && SpinData.goldenMultiplier(level, owner, false) > 1));
        int range = surge ? ChollaConfig.SUPER_RADIUS.get() : ball == null ? ChollaConfig.NAIL_RANGE.get()
                : ground ? ChollaConfig.GROUND.get() : ChollaConfig.FLYBY.get();
        if (ground && !surge && range > 0 && owner != null && ball != null) range += resonance(level, ball, owner);
        boolean full = surge && ChollaConfig.SUPER_DUMP.get();
        int count = full ? ChollaConfig.MAX_NEEDLES.get() : golden ? ChollaConfig.GOLD_COUNT.get() : ChollaConfig.VOLLEY.get();
        int targetRange = ball == null ? ChollaConfig.NAIL_TARGET.get() : ChollaConfig.TARGET.get();
        Vec3 path = to.subtract(from);
        Vec3 axis = ground || surge ? Vec3.ZERO : (path.lengthSqr() == 0 ? source.getDeltaMovement() : path).normalize();
        var aim = ChollaVolley.aim(level, to, axis, targetRange, owner);
        var signal = new ChollaVolley(surge ? 7 : ground ? 6 : 5, count, owner, source.getUUID(), lesson, golden, surge, false, axis, aim);
        var direct = new ChollaVolley(8, ChollaConfig.MAX_NEEDLES.get(), owner, source.getUUID(), lesson, golden, surge, false, axis, aim);
        double reach = range;
        ChollaField.get(level).visit(level, new AABB(from, to).inflate(Math.max(1, reach)), plant -> {
            if (ball != null && ChollaConfig.DUMP.get() && crosses(plant, from, to)) {
                plant.offer(direct);
            } else if (reach > 0) {
                double t = ground || path.lengthSqr() == 0 ? 1
                        : Mth.clamp(plant.center.subtract(from).dot(path) / path.lengthSqr(), 0, 1);
                if (plant.center.distanceToSqr(from.add(path.scale(t))) <= reach * reach) plant.offer(signal);
            }
        });
    }
}
