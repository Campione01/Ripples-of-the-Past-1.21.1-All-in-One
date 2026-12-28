package rotp.addons.heyya;

import static rotp.core.init.power.ModStands.SWITCH_SPECIAL;
import static rotp.core.init.power.ModStands.USE_SPECIAL;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

public final class HeyYaStand extends StandType {
    HeyYaStand(ResourceLocation id) {
        // SBR ch. 9: attached to the rider. Core stores at least one block even for a zero-offset perch.
        this(new StandStats.Builder().power(1).speed(1).range(1, 1).durability(13).precision(1).build(), moves(), id);
    }

    public HeyYaStand(StandStats stats, MovesetBuilder moveset, ResourceLocation id) {
        super(stats, moveset, id);
        nonEntityStandControlPolicy(StandControlType.PHENOMENON, false, false);
        discStoryPartPriority = 9;
        summonSound(() -> HeyYaMod.SUMMON);
        unsummonSound(() -> HeyYaMod.RECALL);
    }

    private static MovesetBuilder moves() {
        MovesetBuilder moves = new MovesetBuilder();
        for (var holder : java.util.List.of(HeyYaMod.LUCK, HeyYaMod.CHEER, HeyYaMod.FORESIGHT,
                HeyYaMod.BREAK, HeyYaMod.DETOUR)) {
            String name = holder.getId().getPath();
            moves.addAbility(name, holder).addSkill(StandUnlockableSkill.startingAbility(name));
        }
        for (String scheme : java.util.List.of("hotbar", "keybinds")) {
            moves.makeControlScheme(scheme)
                    .bind("cheer_on", InputMethod.CLICK, InputKey.LMB)
                    .bind("foresight", InputMethod.CLICK, InputKey.RMB)
                    .bind("lucky_break", InputMethod.CLICK, InputKey.RMB.withModifier(InputKey.Modifier.SHIFT))
                    .makeHotbar(0, USE_SPECIAL, SWITCH_SPECIAL)
                    .addToHotbar("lucky_break", 0, InputMethod.CLICK)
                    .addToHotbar("detour", 0, InputMethod.CLICK)
                    .finalizeControlScheme();
        }
        return moves;
    }

    @Override
    public boolean summon(LivingEntity user, StandPower power) {
        boolean summoned = super.summon(user, power);
        if (summoned && !user.level().isClientSide()) HeyYaState.summon(user);
        return summoned;
    }

    @Override
    public void forceUnsummon(LivingEntity user, StandPower power) {
        super.forceUnsummon(user, power);
        if (user != null && !user.level().isClientSide()) HeyYaState.recall(user);
    }

    @Override
    public StandTypePersistentData newDataInstance() {
        return new StandTypePersistentData(this) {
            @Override
            public void onPowerGiven(Power<?> power, PowerType oldType, PowerData oldData) {
                super.onPowerGiven(power, oldType, oldData);
                LivingEntity user = power.getUser();
                if (user != null && !user.level().isClientSide()) HeyYaState.luck(user, 1);
            }

            @Override
            public void tick(Power<?> power) {
                super.tick(power);
                if (power instanceof StandPower stand && !stand.getUser().level().isClientSide()) {
                    HeyYaState.tick(stand.getUser(), stand.isSummoned());
                }
            }

            @Override
            public void onPowerCleared(Power<?> power, PowerType newType) {
                super.onPowerCleared(power, newType);
                LivingEntity user = power.getUser();
                if (user != null && !user.level().isClientSide()) {
                    HeyYaState.recall(user);
                    HeyYaState.luck(user, 0);
                }
            }
        };
    }
}
