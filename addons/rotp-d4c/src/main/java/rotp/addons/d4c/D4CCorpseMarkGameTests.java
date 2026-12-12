package rotp.addons.d4c;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The Saint's Corpse as one icon (owner's call, 2026-12-03, G6-D10): while a part is held the parts' effects carry no
 * HUD icon and one Saint Corpse effect does; the effects themselves are unchanged; the icon goes with the last part,
 * and a potion that waited under a part's effect keeps its own icon.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseMarkGameTests {
    private D4CCorpseMarkGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_mark")
    public static void theCorpseShowsOneIcon(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-corpse-mark", new Vec3(1.5D, 2.0D, 1.5D));
        player.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        player.doTick();
        List<MobEffectInstance> icons = player.getActiveEffects().stream().filter(MobEffectInstance::showIcon).toList();
        helper.assertTrue(icons.size() == 1 && icons.get(0).is(D4CAddon.SAINTS_CORPSE),
                "the complete corpse should show one Saint Corpse icon, shows " + icons);
        MobEffectInstance regeneration = player.getEffect(MobEffects.REGENERATION);
        MobEffectInstance strength = player.getEffect(MobEffects.DAMAGE_BOOST);
        helper.assertTrue(regeneration != null && regeneration.getAmplifier() == 2
                && D4CCorpseService.partEffect(regeneration) && strength != null && strength.getAmplifier() == 1,
                "the parts' effects changed with their icon: " + regeneration + ", " + strength);
        helper.assertTrue(player.getActiveEffects().size() >= 11 && !player.hasEffect(MobEffects.NIGHT_VISION),
                "the complete corpse's ten effects and its icon: " + player.getActiveEffects());
        player.getInventory().clearContent();
        helper.runAfterDelay(1, () -> {
            player.doTick();
            boolean marked = player.hasEffect(D4CAddon.SAINTS_CORPSE);
            boolean regenerating = player.hasEffect(MobEffects.REGENERATION);
            player.discard();
            helper.assertFalse(marked, "the Saint Corpse icon stayed after the last part went");
            helper.assertFalse(regenerating, "the heart's Regeneration stayed after the last part went");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_corpse_mark_potion")
    public static void aPotionUnderAPartKeepsItsIcon(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "d4c-corpse-mark-potion", new Vec3(1.5D, 2.0D, 1.5D));
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 2_000, 0));
        player.getInventory().add(new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
        player.doTick();
        player.getInventory().clearContent();
        helper.runAfterDelay(1, () -> {
            player.doTick();
            MobEffectInstance left = player.getEffect(MobEffects.REGENERATION);
            player.discard();
            helper.assertTrue(left != null && left.getAmplifier() == 0 && left.showIcon(),
                    "the potion's Regeneration came back without its icon: " + left);
            helper.succeed();
        });
    }
}
