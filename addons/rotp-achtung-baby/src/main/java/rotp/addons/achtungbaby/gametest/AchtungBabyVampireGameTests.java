package rotp.addons.achtungbaby.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.achtungbaby.AchtungBabyAddon;
import rotp.core.api.power.KeptUpEffects;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(AchtungBabyPerfectInvisibilityGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class AchtungBabyVampireGameTests {
    private static final String NAMESPACE = AchtungBabyPerfectInvisibilityGameTests.NAMESPACE;

    private AchtungBabyVampireGameTests() {}

    @GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 60)
    public static void theStandShadesAVampireWhoseHamonBarIsOpen(GameTestHelper helper) {
        FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ABVampire"));
        user.setPos(AchtungBabyPerfectInvisibilityGameTests.insideOriginChunk(helper, new Vec3(0.5D, 2.0D, 0.5D), 0.0D));
        helper.getLevel().addNewPlayer(user);
        try {
            PlayerPower powers = PowerClass.PLAYER_POWER.attachGet(user);
            powers.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            powers.setPowerType(ModPlayerPowers.HAMON.get());
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(AchtungBabyAddon.ACHTUNG_BABY.get());
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(AchtungBabyAddon.ACHTUNG_BABY.get().summon(user, power), "Setup: the Stand was not summoned");
            user.addEffect(new MobEffectInstance(ModStatusEffects.VAMPIRE_SUN_BURN, 100));
            power.getSummonedStandEntity().tick();
            helper.assertTrue(!user.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN) && user.hasEffect(ModStatusEffects.SUN_RESISTANCE),
                    "Achtung Baby left a vampire burning because another bar was open");
            helper.assertTrue(NativeGifts.level(user, NativeGift.SPEED) >= 2 && NativeGifts.level(user, NativeGift.JUMP) >= 2
                            && !user.hasEffect(MobEffects.MOVEMENT_SPEED) && !user.hasEffect(MobEffects.JUMP),
                    "Achtung Baby gives its user no speed II and jump II of their own, or gives effects: "
                            + user.getActiveEffects());
            // creatures and other mods ask for the invisibility; the inventory does not list what the Stand keeps up
            helper.assertTrue(user.hasEffect(MobEffects.INVISIBILITY)
                            && user.getActiveEffects().stream().noneMatch(effect -> KeptUpEffects.isListed(user, effect)),
                    "The inventory lists what the Stand gives its user, or the user is not invisible: " + user.getActiveEffects());
            user.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 3600));
            power.getSummonedStandEntity().tick();
            helper.assertTrue(KeptUpEffects.isListed(user, user.getEffect(MobEffects.INVISIBILITY)),
                    "The inventory does not list the user's own potion while the Stand is out");
            helper.succeed();
        }
        finally {
            user.discard();
        }
    }
}
