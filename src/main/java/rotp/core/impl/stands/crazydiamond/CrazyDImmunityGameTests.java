package rotp.core.impl.stands.crazydiamond;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CrazyDImmunityGameTests {
    @GameTest(template = "empty")
    public static void crazyDMisshapingAndEmbeddedItemAskBeforeStateChanges(GameTestHelper helper) throws ReflectiveOperationException {
        var target = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
        var source = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
        var bystander = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 1));
        var power = PowerClass.STAND.attachGet(source);
        var type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("crazy_diamond"));
        helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).applied(),
                "Crazy Diamond fixture must have a Stand");
        var effect = ModStandAbilities.EFFECT_CD_PUNCH_MISSHAPING.get().create(helper.getLevel());
        effect.withStand(power);
        var misshape = CrazyDMisshapingPunchEffect.class.getDeclaredMethod("applyMisshaping",
                LivingEntity.class, CrazyDTargetHitPart.class);
        misshape.setAccessible(true);
        var embed = CrazyDLeaveObjectPunchEffect.class.getDeclaredMethod("applyItemEffect",
                LivingEntity.class, ItemStack.class, LivingEntity.class);
        embed.setAccessible(true);
        ModConfigSpec.ConfigValue<Boolean> setting = JojoModConfig.COMMON_SPEC.getValues().get(List.of("powerAbilityGuards"));
        boolean previous = setting.get();
        var provider = new PowerEffectImmunity.Provider() {
            @Override public Mode mode() { return Mode.VOID; }
            @Override public boolean protects(Entity candidate) { return candidate == target; }
            @Override public Verdict test(Query query) {
                return query.kind() == Kind.STATE ? Verdict.VOID : Verdict.PASS;
            }
            @Override public Verdict commit(Query query) { return test(query); }
        };
        try (var registration = PowerEffectImmunity.register(JojoMod.resLoc("test_crazyd_immunity"), 1, provider)) {
            setting.set(false);
            PowerEffectImmunity.protect(target);
            misshape.invoke(effect, target, CrazyDTargetHitPart.HEAD);
            misshape.invoke(effect, bystander, CrazyDTargetHitPart.HEAD);
            helper.assertTrue(!target.hasEffect(MobEffects.CONFUSION) && !target.hasEffect(ModStatusEffects.MISSHAPEN_FACE),
                    "Misshaping added an effect to the protected target");
            helper.assertTrue(bystander.hasEffect(MobEffects.CONFUSION) && bystander.hasEffect(ModStatusEffects.MISSHAPEN_FACE),
                    "Misshaping did not affect the bystander");
            helper.assertTrue(!(boolean) embed.invoke(null, target, new ItemStack(Items.GLOWSTONE_DUST), source)
                    && !target.hasEffect(MobEffects.GLOWING), "An embedded item affected the protected target");
            helper.assertTrue((boolean) embed.invoke(null, bystander, new ItemStack(Items.GLOWSTONE_DUST), source)
                    && bystander.hasEffect(MobEffects.GLOWING), "An embedded item did not affect the bystander");
        } finally {
            PowerEffectImmunity.unprotect(target);
            setting.set(previous);
        }
        helper.succeed();
    }
}
