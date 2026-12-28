package rotp.addons.metallica.ability;

import java.util.List;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.anubis.api.BladeBond;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.BladeCoat;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.breaking.Mending;
import rotp.addons.metallica.MetallicaAddon;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.powersystem.PowerClass;
import rotp.core.util.functions.DamageUtil;

public final class AnubisBond implements BladeBond {
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> BladeBonds.register(new AnubisBond()));
    }

    @Override
    public void onBlow(Wielder wielder, LivingEntity struck) {
        if (wielder.body() instanceof ServerPlayer user && MetallicaAddon.controller(user) != null
                && !struck.isSpectator() && !struck.isInvulnerable() && !user.isAlliedTo(struck)
                && DamageUtil.isNotFriendlyFire(user, struck) && !CreatureBonds.isBondedTo(struck, user.getUUID())
                && !(struck instanceof TamableAnimal pet && pet.isOwnedBy(user))
                && (!(struck instanceof Player player) || !player.isCreative() && user.canHarmPlayer(player))) {
            PowerAbilityScope.run(user, PowerClass.STAND, MetallicaAddon.METALLICA.getId(),
                    () -> MetallicaVictimBladesAbility.markWithSword(user, struck));
        }
    }

    @Override
    public List<BladeCoat> coats(Wielder wielder) {
        return wielder.body() instanceof ServerPlayer user && MetallicaAddon.controller(user) != null
                ? List.of(new BladeCoat(BladeCoat.Kind.FILINGS)) : List.of();
    }

    @Override
    public boolean isUnseen(LivingEntity holder) {
        return holder.hasData(MetallicaAddon.INVISIBILITY_STATE) && MetallicaAddon.invisibility(holder).active();
    }

    static void mend(LivingEntity user) {
        if (user instanceof ServerPlayer player && !Mending.mendHeld(player, player.getMainHandItem())) {
            Mending.mendHeld(player, player.getOffhandItem());
        }
    }
}
