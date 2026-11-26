package rotp.core.impl.stands.goldexperience;

import rotp.core.api.creature.CreatureSquads;
import rotp.core.client.creature.ClientCreatureSquad;
import rotp.core.client.ui.screen.follower.FollowerRosterScreen;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.subsystems.creature.CreatureMark;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/*
 * 指令 (Order), the Shift press of Choose Lifeform: where its user aims, up to CreatureSquads.REACH blocks. Aimed at a
 * creature of his, it joins his squad or leaves it; aimed at another being, the squad attacks it (guards it when it is
 * his or a friend); aimed at a block, the squad goes there. Aimed at nothing, or with no squad at anything but a
 * creature of his, his client opens the follower panel. The client only says what it aims at; the server checks it and
 * gives the orders (CreatureSquads).
 */
public class GoldExperienceCommandLifeformAbility extends GoldExperienceUtilityAbility {
    private static final int AIM_NONE = 0;
    private static final int AIM_ENTITY = 1;
    private static final int AIM_BLOCK = 2;
    // what the client says it aims at may lie this much past the reach (its size, its last move)
    private static final double REACH_SLACK = 4.0;

    public GoldExperienceCommandLifeformAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId);
        usageGroup = AbilityUsageGroup.UTILITY;
    }

    @Override
    public void writeExtraInput(FriendlyByteBuf serverboundBuf, LivingEntity user, boolean isClientPlayer) {
        writeAim(serverboundBuf, aim(user));
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        if (level.isClientSide()) {
            if (GoldExperienceLifeforms.pressedOnThisClient(user) && opensPanel(readAim(extraClientInput, user), user)) {
                FollowerRosterScreen.openOnOrder();
            }
            return;
        }
        if (user instanceof ServerPlayer player) {
            CreatureSquads.aim(player, readAim(extraClientInput, user));
        }
    }

    /** Where the user aims, up to the reach: the first being on the line before any block, else the block, else a miss. */
    public static HitResult aim(LivingEntity user) {
        Vec3 eye = user.getEyePosition(1.0F);
        Vec3 look = user.getLookAngle();
        Vec3 end = eye.add(look.scale(CreatureSquads.REACH));
        BlockHitResult block = user.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, user));
        Vec3 until = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(user, eye, until,
                user.getBoundingBox().expandTowards(look.scale(CreatureSquads.REACH)).inflate(1.0),
                other -> other != user && !other.isSpectator() && other.isPickable(), eye.distanceToSqr(until));
        return entity != null ? entity : block;
    }

    public static void writeAim(FriendlyByteBuf buf, HitResult hit) {
        if (hit instanceof EntityHitResult entity) {
            buf.writeByte(AIM_ENTITY);
            buf.writeVarInt(entity.getEntity().getId());
        }
        else if (hit instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK) {
            buf.writeByte(AIM_BLOCK);
            buf.writeBlockPos(block.getBlockPos());
            buf.writeEnum(block.getDirection());
        }
        else {
            buf.writeByte(AIM_NONE);
        }
    }

    /** The aim as the user's client sent it, kept to a being or a loaded block of his level within the reach. */
    public static HitResult readAim(FriendlyByteBuf buf, LivingEntity user) {
        Vec3 eye = user.getEyePosition(1.0F);
        double reach = CreatureSquads.REACH + REACH_SLACK;
        try {
            int kind = buf != null && buf.readableBytes() > 0 ? buf.readByte() : AIM_NONE;
            if (kind == AIM_ENTITY) {
                Entity entity = user.level().getEntity(buf.readVarInt());
                if (entity != null && entity != user && !entity.isRemoved()
                        && entity.getBoundingBox().distanceToSqr(eye) <= reach * reach) {
                    return new EntityHitResult(entity);
                }
            }
            else if (kind == AIM_BLOCK) {
                BlockPos pos = buf.readBlockPos();
                Direction face = buf.readEnum(Direction.class);
                if (user.level().isLoaded(pos) && Vec3.atCenterOf(pos).distanceToSqr(eye) <= reach * reach) {
                    return new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false);
                }
            }
        }
        catch (RuntimeException malformed) {
            JojoMod.getLogger().warn("Ignoring malformed Gold Experience order input from {}.", user.getName().getString());
        }
        return BlockHitResult.miss(eye, Direction.UP, user.blockPosition());
    }

    // his client: a miss, or no squad to order and no creature of his aimed at
    private static boolean opensPanel(HitResult hit, LivingEntity user) {
        if (hit.getType() == HitResult.Type.MISS) {
            return true;
        }
        if (!ClientCreatureSquad.isEmpty()) {
            return false;
        }
        CreatureMark mark = hit instanceof EntityHitResult entity
                ? entity.getEntity().getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_MARK) : null;
        return mark == null || !user.getUUID().equals(mark.owner());
    }
}
