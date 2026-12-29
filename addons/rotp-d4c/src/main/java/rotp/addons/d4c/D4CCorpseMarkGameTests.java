package rotp.addons.d4c;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The corpse has one icon while its modifiers are active. An independent potion keeps its own icon throughout. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseMarkGameTests {
    private D4CCorpseMarkGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_mark")
    public static void theCorpseShowsOneIcon(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-corpse-mark", new Vec3(1.5D, 2.0D, 1.5D));
        double attackSpeed = player.getAttributeValue(Attributes.ATTACK_SPEED);
        double resistance = player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        player.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        player.doTick();
        List<MobEffectInstance> icons = player.getActiveEffects().stream().filter(MobEffectInstance::showIcon).toList();
        helper.assertTrue(icons.size() == 1 && icons.get(0).is(D4CAddon.SAINTS_CORPSE),
                "the complete corpse should show one Saint Corpse icon, shows " + icons);
        helper.assertTrue(player.getActiveEffects().size() == 1,
                "The complete corpse granted effects besides its marker: " + player.getActiveEffects());
        helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.ATTACK_SPEED) - attackSpeed * 1.10D) < 0.0001D
                        && player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == resistance + 0.25D,
                "The right arm and thorax must work while the marker is visible");
        player.getInventory().clearContent();
        helper.runAfterDelay(1, () -> {
            player.doTick();
            boolean marked = player.hasEffect(D4CAddon.SAINTS_CORPSE);
            boolean released = player.getAttributeValue(Attributes.ATTACK_SPEED) == attackSpeed
                    && player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == resistance;
            player.discard();
            helper.assertFalse(marked, "the Saint Corpse icon stayed after the last part went");
            helper.assertTrue(released, "The right arm or thorax stayed active after the last part went");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_mark_potion")
    public static void aPotionKeepsItsIconAlongsideTheHeart(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-corpse-mark-potion", new Vec3(1.5D, 2.0D, 1.5D));
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 2_000, 0));
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        player.doTick();
        MobEffectInstance potion = player.getEffect(MobEffects.REGENERATION);
        MobEffectInstance marker = player.getEffect(D4CAddon.SAINTS_CORPSE);
        helper.assertTrue(potion != null && potion.getAmplifier() == 0 && potion.showIcon()
                        && marker != null && marker.showIcon(), "The heart or the potion lost its icon");
        player.getInventory().clearContent();
        helper.runAfterDelay(1, () -> {
            player.doTick();
            MobEffectInstance left = player.getEffect(MobEffects.REGENERATION);
            boolean marked = player.hasEffect(D4CAddon.SAINTS_CORPSE);
            player.discard();
            helper.assertTrue(!marked && left != null && left.getAmplifier() == 0 && left.showIcon(),
                    "Only the potion's Regeneration icon should remain: " + left);
            helper.succeed();
        });
    }
}
