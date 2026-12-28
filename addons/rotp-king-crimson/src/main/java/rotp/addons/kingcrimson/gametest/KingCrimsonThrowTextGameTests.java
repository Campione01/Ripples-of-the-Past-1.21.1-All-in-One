package rotp.addons.kingcrimson.gametest;

import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.init.ModItems;

/**
 * 1.16 names both throws and gives every refusal of KingCrimsonProjectileThrow its own text; a Stand Arrow is refused
 * with the 'nope' condition, whose text is a single space.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonThrowTextGameTests {
    private KingCrimsonThrowTextGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100, batch = "kc_throw_text")
    public static void throwUsesTheDonorTexts(GameTestHelper helper) {
        KingCrimsonThrowGameTestFixture.identity(helper, KingCrimsonThrowTextGameTests.class);
        var checks = new KingCrimsonThrowGameTestFixture.Checks();
        Language language = Language.getInstance();
        for (String name : List.of("rotp_kingcrimson.ability.kingcrimson_projectile_throw",
                "rotp_kingcrimson.ability.kingcrimson_projectile_throw_tripple")) {
            checks.check(language.has(name), "text/name " + name + " is missing");
        }
        record Case(String id, ItemStack main, ItemStack off, String key) {}
        for (Case value : new Case[] {
                new Case("stand-arrow", new ItemStack(ModItems.STAND_ARROW.get()), ItemStack.EMPTY, "stand_arrow_not_throwable"),
                new Case("beetle-arrow", new ItemStack(ModItems.STAND_ARROW_BEETLE.get()), ItemStack.EMPTY, "stand_arrow_not_throwable"),
                new Case("empty-hand", ItemStack.EMPTY, ItemStack.EMPTY, "no_throwable_item_in_mainhand"),
                new Case("dirt", new ItemStack(Items.DIRT), ItemStack.EMPTY, "not_throwable"),
                new Case("molotov", new ItemStack(ModItems.MOLOTOV.get()), ItemStack.EMPTY, "molotov_flint_and_steel")}) {
            for (String ability : new String[] {KingCrimsonThrowGameTestFixture.SINGLE, KingCrimsonThrowGameTestFixture.TRIPLE}) {
                String id = "text/" + ability + "/" + value.id();
                try (var scene = new KingCrimsonThrowGameTestFixture(helper, id, KingCrimsonThrowGameTestFixture.Mode.FINITE, 600, 73)) {
                    scene.hand(value.main().copy()); scene.offhand(value.off().copy());
                    var selected = scene.power.updateAvailableMoves().getContextVariationContainer(scene.power.getAbility(ability));
                    scene.premise(selected != null, "Registered throw container");
                    Component warning = selected.conditionCheck.getWarning();
                    String key = "rotp_kingcrimson.message." + value.key();
                    checks.check(!selected.conditionCheck.isPositive() && warning != null
                                    && warning.getContents() instanceof TranslatableContents translatable
                                    && translatable.getKey().equals(key) && language.has(key),
                            id + " refusal " + key + " reads '" + (warning != null ? warning.getString() : null) + "'");
                }
            }
        }
        checks.finish(helper, "KC-THROW-TEXT", 12);
    }
}
