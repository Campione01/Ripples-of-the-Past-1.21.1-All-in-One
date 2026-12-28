package rotp.addons.rokakaka;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

final class StoneAttributes {
    private static final Penalty MAIN_ATTACK = new Penalty(Attributes.ATTACK_SPEED, "stone_main_arm_atk");
    private static final Penalty MAIN_BREAK = new Penalty(Attributes.BLOCK_BREAK_SPEED, "stone_main_arm_mine");
    private static final Penalty MOB_DAMAGE = new Penalty(Attributes.ATTACK_DAMAGE, "stone_mob_arm_dmg");
    private static final Penalty MOB_ATTACK = new Penalty(Attributes.ATTACK_SPEED, "stone_mob_arm_atk");
    private static final Penalty MOB_RANGE = new Penalty(Attributes.FOLLOW_RANGE, "stone_mob_head_range");
    private static final Penalty MOB_RESISTANCE = new Penalty(Attributes.KNOCKBACK_RESISTANCE, "stone_mob_torso_kb");
    private static final Penalty LEFT_LEG = new Penalty(Attributes.MOVEMENT_SPEED, "stone_left_leg");
    private static final Penalty RIGHT_LEG = new Penalty(Attributes.MOVEMENT_SPEED, "stone_right_leg");
    private static final Penalty TORSO = new Penalty(Attributes.MOVEMENT_SPEED, "stone_torso_speed");
    private static final Penalty DISEASE_SPEED = new Penalty(Attributes.MOVEMENT_SPEED, "rock_disease_speed");
    private static final Penalty DISEASE_ATTACK = new Penalty(Attributes.ATTACK_SPEED, "rock_disease_atk");

    private StoneAttributes() {}

    static int mainArm(Player player) {
        return player.getMainArm() == HumanoidArm.RIGHT ? 1 : 0;
    }

    // Handedness may change in client settings without a change to the attachment.
    static void applyHands(Player player, RokakakaState state) {
        double amount = -0.20 * state.effective(mainArm(player));
        MAIN_ATTACK.scale(player, amount);
        MAIN_BREAK.scale(player, amount);
    }

    static void apply(LivingEntity entity, RokakakaState state) {
        int torso = state.effective(5);
        if (entity instanceof Player player) {
            applyHands(player, state);
        } else {
            int arm = Math.max(state.effective(0), state.effective(1));
            MOB_DAMAGE.scale(entity, -0.15 * arm);
            MOB_ATTACK.scale(entity, -0.20 * arm);
            MOB_RANGE.scale(entity, -0.20 * state.effective(4));
            MOB_RESISTANCE.update(entity, -0.15 * torso, Operation.ADD_VALUE);
        }
        leg(entity, LEFT_LEG, state.effective(2));
        leg(entity, RIGHT_LEG, state.effective(3));
        TORSO.scale(entity, torso == 2 ? -0.15 : torso == 1 ? -0.08 : 0);
        DISEASE_SPEED.scale(entity, switch (state.rockDiseaseStage) {
            case 1 -> -0.05;
            case 2 -> -0.10;
            case 3, 4 -> -0.20;
            default -> 0;
        });
        DISEASE_ATTACK.scale(entity, state.rockDiseaseStage >= 3 ? -0.20 : 0);
    }

    private static void leg(LivingEntity entity, Penalty leg, int stage) {
        double amount = stage == 2 ? -0.18 : stage == 1 ? -0.10 : 0;
        leg.update(entity, amount, Operation.ADD_MULTIPLIED_TOTAL);
    }

    private record Penalty(Holder<Attribute> attribute, ResourceLocation id) {
        Penalty(Holder<Attribute> attribute, String path) {
            this(attribute, RokakakaAddon.id(path));
        }

        void scale(LivingEntity entity, double amount) {
            update(entity, amount, Operation.ADD_MULTIPLIED_TOTAL);
        }

        void update(LivingEntity entity, double amount, Operation operation) {
            var instance = entity.getAttribute(attribute);
            if (instance == null) return;
            var current = instance.getModifier(id);
            if (current != null) {
                if (current.amount() == amount && current.operation() == operation) return;
                instance.removeModifier(id);
            }
            if (amount != 0) instance.addTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }
}
