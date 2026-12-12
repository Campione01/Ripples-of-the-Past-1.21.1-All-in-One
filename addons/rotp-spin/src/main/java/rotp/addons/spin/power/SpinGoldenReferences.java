package rotp.addons.spin.power;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.spin.SpinAddon;

public final class SpinGoldenReferences {
    public static final float COST = 10.0F;
    public static final int DURATION_TICKS = 300;
    public static final int COOLDOWN_TICKS = 40;
    public static final int RANGE = 16;

    private static final TagKey<Block> BLOCKS = TagKey.create(Registries.BLOCK, SpinAddon.id("golden_ratio_reference"));
    private static final TagKey<EntityType<?>> ENTITIES = TagKey.create(Registries.ENTITY_TYPE, SpinAddon.id("golden_ratio_reference"));
    private static final TagKey<Item> ITEMS = TagKey.create(Registries.ITEM, SpinAddon.id("golden_ratio_reference"));

    private SpinGoldenReferences() {}

    public static boolean observe(LivingEntity user) {
        if (user.getMainHandItem().is(ITEMS) || user.getOffhandItem().is(ITEMS)) {
            return true;
        }
        var level = user.level();
        Vec3 eye = user.getEyePosition();
        Vec3 end = eye.add(user.getLookAngle().scale(RANGE));
        var block = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, user));
        Vec3 limit = block.getLocation();
        var entity = ProjectileUtil.getEntityHitResult(level, user, eye, limit, new AABB(eye, limit).inflate(1),
                candidate -> candidate.isPickable() && !candidate.isSpectator(), 0.0F);
        if (entity != null) {
            return entity.getEntity().getType().is(ENTITIES);
        }
        return block.getType() == HitResult.Type.BLOCK && level.getBlockState(block.getBlockPos()).is(BLOCKS);
    }

    public static boolean tryCalibrate(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive() || user.isSpectator()) {
            return false;
        }
        SpinData data = SpinData.of(user).orElse(null);
        if (data == null || data.effectiveLesson(user) < 4 || !observe(user) || !SpinData.consumeEnergy(user, COST)) {
            return false;
        }
        long now = level.getGameTime();
        if (!data.hasHandFrame(now + DURATION_TICKS)) {
            data.frameGoldenRectangle(now, DURATION_TICKS);
        }
        return true;
    }
}
