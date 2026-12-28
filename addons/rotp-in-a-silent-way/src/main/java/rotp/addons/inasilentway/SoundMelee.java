package rotp.addons.inasilentway;

import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

final class SoundMelee {
    private SoundMelee() {}

    static final class Punch extends StandEntityPunchAbility {
        Punch(AbilityType<?> type, AbilityId id) {
            super(type, id, Strike::new);
        }

        static final class Strike extends StandEntityPunch {
            Strike(EntityActionType type) {
                super(type);
            }

            @Override
            protected void hitEntity(ActionTarget target, Level level, StandEntity stand) {
                if (!level.isClientSide()) {
                    SoundCapture.weapon(stand.getUser(), stand.getMainHandItem());
                    if (target.getMainEntity() instanceof LivingEntity living) {
                        SoundTraps.onBody(stand.getUser(), living);
                    }
                }
                super.hitEntity(target, level, stand);
            }

            @Override
            protected void hitBlock(ActionTarget target, Level level, StandEntity stand) {
                if (!level.isClientSide() && SoundTraps.onBlock(stand.getUser(), target.getBlockPos(), target.getFace())) return;
                super.hitBlock(target, level, stand);
            }
        }
    }

    static final class Barrage extends StandEntityBarrageAbility {
        Barrage(AbilityType<?> type, AbilityId id) {
            super(type, id, Flurry::new);
        }

        static final class Flurry extends StandEntityBarrage {
            Flurry(EntityActionType type) {
                super(type);
            }

            @Override
            protected void hitEntity(ActionTarget target, Level level, StandEntity stand) {
                ItemStack weapon = stand.getMainHandItem();
                if (!level.isClientSide() && !weapon.is(ItemTags.SWORDS) && !weapon.is(ItemTags.MACE_ENCHANTABLE)
                        && target.getMainEntity() instanceof LivingEntity living
                        && SoundTraps.onBody(stand.getUser(), living)) return;
                super.hitEntity(target, level, stand);
                if (!level.isClientSide()) SoundCapture.weapon(stand.getUser(), weapon);
            }

            @Override
            protected void hitBlock(ActionTarget target, Level level, StandEntity stand) {
                if (!level.isClientSide() && SoundTraps.onBlock(stand.getUser(), target.getBlockPos(), target.getFace())) return;
                super.hitBlock(target, level, stand);
            }
        }
    }
}
