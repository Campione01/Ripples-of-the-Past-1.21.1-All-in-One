package rotp.addons.scarymonsters;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.BladeBond;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.scarymonsters.state.ScaryInfectionData;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.util.functions.DamageUtil;

final class AnubisBond implements BladeBond {
    static void register() {
        BladeBonds.register(new AnubisBond());
    }

    @Override
    public boolean canWield(LivingEntity holder) {
        return !(holder instanceof Player) || !holder.hasData(ScaryMonstersAddon.STATE)
                || !ScaryMonstersAddon.state(holder).dinosaurForm();
    }

    private static boolean dragon(LivingEntity holder) {
        return holder instanceof Player && holder.hasData(ScaryMonstersAddon.STATE)
                && ScaryMonstersAddon.state(holder).dragonForm();
    }

    @Override
    public float willShare(LivingEntity holder, ItemStack sword) {
        if (DinosaurTools.isDinosaurized(sword)) return 0;
        return dragon(holder) ? 0.5F : 1;
    }

    /** The virus first: the scales of the sword itself come over it. */
    @Override
    public List<BladeCoat> coats(Wielder wielder) {
        List<BladeCoat> coats = new ArrayList<>(2);
        if (!wielder.lent() && dragon(wielder.holder())) coats.add(new BladeCoat(BladeCoat.Kind.VIRUS));
        if (DinosaurTools.isDinosaurized(wielder.sword())) coats.add(new BladeCoat(BladeCoat.Kind.SCALES));
        return coats;
    }

    @Override
    public void onBlow(Wielder wielder, LivingEntity struck) {
        if (!(wielder.body() instanceof ServerPlayer player) || !dragon(player) || !struck.isAlive()
                || struck.isSpectator() || player.isAlliedTo(struck) || CreatureBonds.isBondedTo(struck, player.getUUID())
                || struck instanceof TamableAnimal pet && pet.isOwnedBy(player)
                || struck instanceof Player other && (other.isCreative() || !player.canHarmPlayer(other))
                || !DamageUtil.isNotFriendlyFire(player, struck)
                || ScaryInfectionData.get(player.serverLevel()).get(struck.getUUID()) != null
                || PowerEffectImmunity.isImmune(struck, player, PowerEffectImmunity.Kind.TRANSFORM)) return;
        ScaryInfections.infect(player.serverLevel(), player, struck);
    }
}
