package rotp.addons.twoh.client.overwrite.looks;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.google.common.collect.MapMaker;
import com.mojang.logging.LogUtils;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.WalkAnimationState;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.client.overwrite.looks.mixin.LookAge;
import rotp.addons.twoh.client.overwrite.looks.mixin.LookSeat;
import rotp.addons.twoh.client.overwrite.looks.mixin.LookUse;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import virtuoel.pehkui.api.ScaleData;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;

/**
 * The creature or the lying item that is drawn for a being that only looks like it. It is in no level, so nobody can touch it:
 * it stands where the being stands, moves as that moves, and has a life of its own only in its wings and its breath.
 */
final class LookBody {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** For each being itself, not for its number, which its phantoms share. What is in no level is forgotten once nobody draws it any more. */
    private static final Map<LivingEntity, LookBody> BODIES = new MapMaker().weakKeys().makeMap();
    /** Every picture there is, each for itself: by its number the game takes it for its being. */
    private static final Set<Entity> PICTURES = Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());
    /** Looks that cannot be drawn: who has one is seen as what he is. */
    private static final Set<ConversionResult> UNABLE = new HashSet<>();
    /** Creatures whose own tick fails away from a level: they are drawn without one. */
    private static final Set<EntityType<?>> STIFF = new HashSet<>();

    private final ConversionResult look;
    private final Entity body;

    private LookBody(ConversionResult look, Entity body) {
        this.look = look;
        this.body = body;
    }

    /** Null for a look that cannot be drawn. A block is none of these. */
    @Nullable
    static LookBody of(LivingEntity being, ConversionResult look) {
        LookBody known = BODIES.get(being);
        if (known != null && known.look.equals(look)) return known;
        Entity body = look.kind() == ConversionResult.Kind.BLOCK || UNABLE.contains(look) ? null : make(being, look);
        if (body == null) {
            forget(being);
            return null;
        }
        PICTURES.add(body);
        // What the game and other effects note about the being by its number holds for its picture.
        body.setId(being.getId());
        body.setUUID(being.getUUID());
        body.setSilent(true);
        LookBody made = new LookBody(look, body);
        BODIES.put(being, made);
        return made;
    }

    /** Whether this is a picture, whoever has it and whenever he asks. */
    static boolean isPicture(Entity entity) {
        return PICTURES.contains(entity);
    }

    @Nullable
    private static Entity make(LivingEntity being, ConversionResult look) {
        RuntimeException reason = null;
        try {
            Entity body = look.kind() == ConversionResult.Kind.ITEM
                    ? look.itemStack().map(stack -> new ItemEntity(being.level(), being.getX(), being.getY(), being.getZ(),
                            ItemPictures.of(stack.getItem()))).orElse(null)
                    : look.entityType().map(type -> type.create(being.level())).orElse(null);
            if (body != null) return body;
        }
        catch (RuntimeException failure) {
            reason = failure;
        }
        giveUp(look, reason);
        return null;
    }

    private static void giveUp(ConversionResult look, @Nullable RuntimeException reason) {
        if (UNABLE.add(look)) LOGGER.error("Nothing can be drawn as {}: who looks like it is seen as what he is", look.word(), reason);
    }

    /** Its renderer has failed. From now on whoever has this look is seen as what he is. */
    void giveUp(LivingEntity being, RuntimeException reason) {
        giveUp(look, reason);
        forget(being);
    }

    static void forget(LivingEntity being) {
        BODIES.remove(being);
    }

    static void forgetAll() {
        BODIES.clear();
    }

    /** The dragon of the game is modelled the other way round. */
    float turn() {
        return body instanceof EnderDragon ? 180 : 0;
    }

    /** Puts it where the being is now and as the being stands there. */
    Entity follow(LivingEntity being) {
        if (body instanceof LivingEntity living) stand(living, being);
        else ((LookAge) body).twoh$age(being.tickCount);
        body.getEntityData().set(LookSeat.twoh$flags(), being.getEntityData().get(LookSeat.twoh$flags()));
        for (ScaleType type : ScaleRegistries.SCALE_TYPES.values()) {
            ScaleData size = type.getScaleData(being);
            if (!type.getScaleData(body).equals(size)) type.getScaleData(body).fromScale(size);
        }
        body.tickCount = being.tickCount;
        // Or it would push whoever stands near it.
        body.noPhysics = true;
        body.setDeltaMovement(being.getDeltaMovement());
        if (body.onGround() != being.onGround()) body.setOnGround(being.onGround());
        body.setYRot(being.getYRot() + turn());
        body.yRotO = being.yRotO + turn();
        body.setXRot(being.getXRot());
        body.xRotO = being.xRotO;
        body.setPosRaw(being.getX(), being.getY(), being.getZ());
        body.xo = being.xo;
        body.yo = being.yo;
        body.zo = being.zo;
        body.xOld = being.xOld;
        body.yOld = being.yOld;
        body.zOld = being.zOld;
        body.setBoundingBox(body.getDimensions(body.getPose()).makeBoundingBox(body.position()));
        return body;
    }

    private void stand(LivingEntity living, LivingEntity being) {
        living.setPose(being.getPose());
        being.getSleepingPos().ifPresentOrElse(living::setSleepingPos, living::clearSleepingPos);
        living.yBodyRot = being.yBodyRot + turn();
        living.yBodyRotO = being.yBodyRotO + turn();
        living.yHeadRot = being.yHeadRot + turn();
        living.yHeadRotO = being.yHeadRotO + turn();
        walk(living.walkAnimation, being.walkAnimation);
        living.swinging = being.swinging;
        living.swingingArm = being.swingingArm;
        living.swingTime = being.swingTime;
        living.attackAnim = being.attackAnim;
        living.oAttackAnim = being.oAttackAnim;
        living.hurtTime = being.hurtTime;
        living.hurtDuration = being.hurtDuration;
        living.deathTime = being.deathTime;
        living.setHealth(being.getHealth() / being.getMaxHealth() * living.getMaxHealth());
        living.setTicksFrozen(being.getTicksFrozen());
        // Some creatures look different under some names.
        living.setCustomName(being.getCustomName());
        AttributeInstance scale = living.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(being.getScale());
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack worn = being.getItemBySlot(slot);
            if (living.getItemBySlot(slot) != worn) living.setItemSlot(slot, worn);
        }
        if (living instanceof Mob mob) {
            if (mob.isBaby() != being.isBaby()) mob.setBaby(being.isBaby());
            mob.setAggressive(being instanceof Mob self ? self.isAggressive() : being.isUsingItem());
            mob.setLeftHanded(being.getMainArm() == HumanoidArm.LEFT);
            mob.setLeashData(being instanceof Leashable held ? held.getLeashData() : null);
        }
    }

    /** The game lets nobody set how far a stride has come, only walk on from there. */
    private static void walk(WalkAnimationState legs, WalkAnimationState being) {
        float rest = being.position() - being.speed() - legs.position();
        legs.setSpeed(rest);
        legs.update(rest, 1);
        legs.setSpeed(being.speed(0));
        legs.update(being.speed(), 1);
    }

    /** What the being sits on and uses is its own. The picture has it only while it is drawn, and never does anything with it. */
    void hold(LivingEntity being) {
        ((LookSeat) body).twoh$sitOn(being.getVehicle());
        if (body instanceof LivingEntity living) {
            living.getEntityData().set(LookUse.twoh$flags(), being.getEntityData().get(LookUse.twoh$flags()));
            ((LookUse) living).twoh$useFor(being.getUseItemRemainingTicks());
        }
    }

    void letGo() {
        ((LookSeat) body).twoh$sitOn(null);
        if (body instanceof LivingEntity living) living.getEntityData().set(LookUse.twoh$flags(), (byte) 0);
    }

    /** One tick of its wings, its tentacles, its smoke. A blow of the being is a blow of its picture. */
    void tick(LivingEntity being) {
        if (!(body instanceof LivingEntity living) || STIFF.contains(body.getType())) return;
        follow(being);
        try {
            if (being.swinging && being.swingTime == 0) living.handleEntityEvent(EntityEvent.START_ATTACKING);
            living.tick();
        }
        catch (RuntimeException failure) {
            if (STIFF.add(body.getType())) LOGGER.error("{} does not move by itself while it is only a look", look.word(), failure);
        }
    }
}
