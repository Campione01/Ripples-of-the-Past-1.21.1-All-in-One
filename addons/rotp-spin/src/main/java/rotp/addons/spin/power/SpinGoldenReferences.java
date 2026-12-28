package rotp.addons.spin.power;

import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.cholla.ChollaContent;
import rotp.addons.spin.config.ChollaLessonConfig;

public final class SpinGoldenReferences {
    public static final float COST = 10.0F;
    public static final int DURATION_TICKS = 300;
    public static final int COOLDOWN_TICKS = 40;
    public static final int RANGE = 16;

    public record Calibration(float cost, int durationTicks, int cooldownTicks) {}

    private static final Calibration STANDARD = new Calibration(COST, DURATION_TICKS, COOLDOWN_TICKS);
    private static final TagKey<Block> BLOCKS = TagKey.create(Registries.BLOCK, SpinAddon.id("golden_ratio_reference"));
    private static final TagKey<EntityType<?>> ENTITIES = TagKey.create(Registries.ENTITY_TYPE, SpinAddon.id("golden_ratio_reference"));
    private static final TagKey<Item> ITEMS = TagKey.create(Registries.ITEM, SpinAddon.id("golden_ratio_reference"));

    private SpinGoldenReferences() {}

    public static boolean observe(LivingEntity user) {
        return reference(user) != null;
    }

    private static boolean ordinaryItem(ItemStack stack) {
        return stack.is(ITEMS) && !stack.is(ChollaContent.CACTUS.get().asItem());
    }

    private static boolean chollaItem(ItemStack stack) {
        return stack.is(ChollaContent.CACTUS.get().asItem()) && stack.is(ITEMS);
    }

    private static Calibration cholla() {
        return new Calibration(ChollaLessonConfig.GOLDEN_REFERENCE_ENERGY.get().floatValue(),
                ChollaLessonConfig.GOLDEN_REFERENCE_DURATION.get(), ChollaLessonConfig.GOLDEN_REFERENCE_COOLDOWN.get());
    }

    @Nullable
    public static Calibration reference(LivingEntity user) {
        if (ordinaryItem(user.getMainHandItem()) || ordinaryItem(user.getOffhandItem())) return STANDARD;
        boolean enabled = ChollaLessonConfig.GOLDEN_REFERENCE_ENABLED.get();
        if (enabled && (user instanceof Player player ? player.getInventory().contains(SpinGoldenReferences::chollaItem)
                : chollaItem(user.getMainHandItem()) || chollaItem(user.getOffhandItem()))) {
            return cholla();
        }
        var level = user.level();
        Vec3 eye = user.getEyePosition();
        int chollaRange = enabled ? ChollaLessonConfig.GOLDEN_REFERENCE_RANGE.get() : 0;
        Vec3 look = user.getLookAngle();
        Vec3 end = eye.add(look.scale(Math.max(RANGE, chollaRange)));
        var block = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, user));
        Vec3 limit = block.getLocation();
        var entity = ProjectileUtil.getEntityHitResult(level, user, eye, limit, new AABB(eye, limit).inflate(1),
                candidate -> candidate.isPickable() && !candidate.isSpectator(), 0.0F);
        if (entity != null) {
            // The projectile helper reports the target's feet, not the point where the ray enters its bounds.
            if (!entity.getEntity().getType().is(ENTITIES)) return null;
            return chollaRange <= RANGE || entity.getEntity().getBoundingBox().clip(eye, eye.add(look.scale(RANGE))).isPresent()
                    ? STANDARD : null;
        }
        if (block.getType() != HitResult.Type.BLOCK) return null;
        var state = level.getBlockState(block.getBlockPos());
        if (!state.is(BLOCKS)) return null;
        if (state.is(ChollaContent.CACTUS.get())) {
            return chollaRange > 0 && eye.distanceToSqr(limit) <= chollaRange * chollaRange ? cholla() : null;
        }
        return eye.distanceToSqr(limit) <= RANGE * RANGE ? STANDARD : null;
    }

    public static boolean tryCalibrate(LivingEntity user) {
        return calibrate(user) != null;
    }

    @Nullable
    public static Calibration calibrate(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive() || user.isSpectator()) {
            return null;
        }
        SpinData data = SpinData.of(user).orElse(null);
        if (data == null || !data.hasSkill(user, SpinSkill.GOLDEN_RECTANGLE)) return null;
        Calibration calibration = reference(user);
        if (calibration == null || !SpinData.consumeEnergy(user, calibration.cost())) return null;
        long now = level.getGameTime();
        if (!data.hasHandFrame(now + calibration.durationTicks())) {
            data.frameGoldenRectangle(now, calibration.durationTicks());
        }
        return calibration;
    }
}
