package rotp.addons.maidinheaven.compat.mwp;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.*;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.stand_bearing_creatures.util.OwnedStand;
import rotp.core.init.ModItems;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandVirusEffect;

@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihStandNameGameTests {
    @GameTest(template = "empty", batch = "maid_owner_name")
    public static void ownerSeesMaidStand(GameTestHelper h) {
        var owner = recorder(h, "mih-reader", OWNER_AT);
        var target = maid(h, owner, MAID_AT, true);
        try {
            give(target, STAR_PLATINUM);
            h.assertTrue(MihMaids.standOf(target).orElseThrow().getStandName(false)
                    .equals(OwnedStand.nameFor(owner.getUUID(), target)), "Owner could not see the maid's Stand");
            h.succeed();
        } finally {
            target.discard();
            disconnect(owner);
        }
    }

    @GameTest(template = "empty", batch = "maid_egg_name")
    public static void eggNamesWhitesnake(GameTestHelper h) {
        named(h, true);
    }

    @GameTest(template = "empty", batch = "maid_roll_name")
    public static void virusNamesRolledStand(GameTestHelper h) {
        named(h, false);
    }

    private static void named(GameTestHelper h, boolean egg) {
        var owner = recorder(h, "mih-named", OWNER_AT);
        var target = maid(h, owner, MAID_AT, true);
        try {
            clearStand(target);
            if (egg) give(owner, THE_WORLD);
            target.setHealth(2);
            StandArrowItem.onPiercedByArrow(target, new ItemStack(ModItems.STAND_ARROW.get()), target.level(), Optional.of(owner));
            if (egg) {
                h.assertTrue(WHITESNAKE.equals(MihMaids.standIdOf(target)), "Egg did not trigger");
            } else {
                var virus = StandVirusEffect.getActualVirusEffect(target, false);
                target.getRandom().setSeed(7900L);
                for (int i = 0; i < 10; i++) virus.onTick();
            }
            var name = MihMaids.standOf(target).orElseThrow().getStandName(false);
            h.assertTrue(owner.awakening != null && owner.awakening.getContents() instanceof TranslatableContents line
                    && line.getArgs().length == 1 && name.equals(line.getArgs()[0]), "Awakening omitted " + name);
            h.succeed();
        } finally {
            target.discard();
            clearStand(owner);
            disconnect(owner);
        }
    }
}
