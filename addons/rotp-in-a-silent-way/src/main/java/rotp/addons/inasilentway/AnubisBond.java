package rotp.addons.inasilentway;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.anubis.api.BladeBond;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.strike.BladeDamage;

final class AnubisBond implements BladeBond {
    static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> BladeBonds.register(new AnubisBond()));
    }

    static boolean inhabited(ItemStack stack) {
        return Dwelling.of(stack) != null;
    }

    static boolean handlesBlow(LivingEntity attacker, DamageSource source) {
        return attacker instanceof Player && (source instanceof BladeDamage || Grips.holdsBare(attacker, attacker.getWeaponItem()));
    }

    @Override
    public void onBlow(Wielder wielder, LivingEntity struck) {
        if (wielder.body() instanceof Player) {
            SoundEvents.discharge((ServerLevel) struck.level(), wielder.sword(), struck);
        }
    }

    static boolean fromBlade(DamageSource source) {
        return BladeBonds.applying() && source.getDirectEntity() instanceof SoundMark mark && mark.tracker != null;
    }
}
