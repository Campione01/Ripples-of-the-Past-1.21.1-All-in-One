package rotp.addons.scarymonsters.kind;

import java.util.UUID;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.Relation;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Who a dinosaur's instincts never turn on: its owner, his Stand, his other dinosaurs, his tamed animals, players on
 * his team and players he cannot harm (PvP off). These are rules 3-6 of the shared layer's friend/foe (CREATURE-AI
 * design 3.2). A bonded dinosaur asks the core's CreatureBonds (the one friend/foe layer); the rules remain for a
 * dinosaur the core does not hold.
 */
public final class DinosaurRelations {
    private DinosaurRelations() {}

    public static boolean isFriend(ScaryDinosaurEntity dinosaur, LivingEntity other) {
        if (CreatureBonds.isBonded(dinosaur)) {
            Relation relation = CreatureBonds.relation(dinosaur, other);
            if (relation == Relation.SELF || relation.isFriendly()) return true;
            // With its owner away, a dinosaur leaves every player alone: nobody can say whom he could harm.
            return other instanceof Player && dinosaur.level().getPlayerByUUID(dinosaur.getOwnerUuid()) == null;
        }
        // no bond (no owner, or the full form's body): the rules below, which need an owner, give no friend
        UUID owner = dinosaur.getOwnerUuid();
        if (owner == null) return false;
        if (owner.equals(other.getUUID())) return true;
        if (other instanceof ScaryDinosaurEntity sibling && owner.equals(sibling.getOwnerUuid())) return true;
        if (other instanceof StandEntity stand && stand.getUser() != null && owner.equals(stand.getUser().getUUID())) {
            return true;
        }
        if (other instanceof OwnableEntity pet && owner.equals(pet.getOwnerUUID())) return true;
        Player ownerPlayer = dinosaur.level().getPlayerByUUID(owner);
        if (other instanceof Player player) {
            // With its owner away, a dinosaur leaves every player alone: nobody can say whom he could harm.
            return ownerPlayer == null || ownerPlayer.isAlliedTo(player) || !ownerPlayer.canHarmPlayer(player);
        }
        return ownerPlayer != null && ownerPlayer.isAlliedTo(other);
    }
}
