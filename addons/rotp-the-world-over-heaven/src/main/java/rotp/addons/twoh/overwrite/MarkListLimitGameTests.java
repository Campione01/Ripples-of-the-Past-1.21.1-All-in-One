package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohCorpsePower;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MarkListLimitGameTests {
    private MarkListLimitGameTests() {}

    /**
     * US2-D07 (TW-LST-2): with maxEntityMarks 5 and no corpse part, the sixth touch keeps five and tells the author: once,
     * until a mark has found room again or the limit is another.
     */
    @GameTest(template = "empty")
    public static void usD07FullMarkListDropsTheOldestAndSaysSo(GameTestHelper helper) {
        var level = helper.getLevel();
        int previous = TwohConfig.maxEntityMarks();
        var notices = new ArrayList<Component>();
        var author = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "TwohMarkLimit")) {
            @Override
            public void displayClientMessage(Component message, boolean overlay) {
                if (overlay) {
                    notices.add(message);
                }
            }
        };
        List<LivingEntity> cows = new ArrayList<>();
        try {
            TwohConfig.MAX_ENTITY_MARKS.set(5);
            author.setPos(helper.absolutePos(new BlockPos(1, 1, 1)).getCenter());
            helper.assertTrue(level.addFreshEntity(author), "US2-D07 fixture: author not added");
            PowerClass.STAND.attachGet(author).setStandInstance(
                    Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            helper.assertTrue(TwohCorpsePower.of(author).parts() == 0 && OverwriteMarks.capacity(author) == 5,
                    "US2-D07 fixture: expected no corpse part and capacity 5, got " + OverwriteMarks.capacity(author));
            for (int i = 0; i < 6; i++) {
                touchNewCow(helper, author, cows);
                if (i < 5) {
                    helper.assertTrue(notices.isEmpty(), "US2-D07: a full-list notice before the list was full");
                }
            }
            var marked = OverwriteMarks.marks(author).stream().map(OverwriteMarks.Mark::targetId).toList();
            helper.assertTrue(marked.size() == 5 && !marked.contains(cows.getFirst().getUUID())
                            && marked.getLast().equals(cows.getLast().getUUID()),
                    "US2-D07: the sixth touch must keep five marks and drop the oldest, got " + marked.size());
            helper.assertTrue(notices.size() == 1
                            && notices.getFirst().equals(Component.translatable("message.rotp_twoh.marks_full", 5)),
                    "US2-D07: the sixth touch dropped the oldest mark without telling the author, notices=" + notices);
            helper.assertTrue(OverwriteMarks.contact(author, cows.getLast()) && notices.size() == 1,
                    "US2-D07: touching a cow already on the full list repeated the notice");
            touchNewCow(helper, author, cows);
            helper.assertTrue(OverwriteMarks.marks(author).size() == 5 && notices.size() == 1,
                    "US2-D07: the author knows the list is full and was told again, notices=" + notices);
            cows.getLast().kill();
            touchNewCow(helper, author, cows);
            helper.assertTrue(OverwriteMarks.marks(author).size() == 5 && notices.size() == 1,
                    "US2-D07: a mark that found room said the list is full, notices=" + notices);
            touchNewCow(helper, author, cows);
            helper.assertTrue(notices.size() == 2, "US2-D07: the list was full again without a word, notices=" + notices);
            TwohConfig.MAX_ENTITY_MARKS.set(4);
            touchNewCow(helper, author, cows);
            helper.assertTrue(OverwriteMarks.marks(author).size() == 4 && notices.size() == 3
                            && notices.getLast().equals(Component.translatable("message.rotp_twoh.marks_full", 4)),
                    "US2-D07: a lower limit took marks without a word, notices=" + notices);
        } finally {
            TwohConfig.MAX_ENTITY_MARKS.set(previous);
            OverwriteMarks.onLogout(new PlayerEvent.PlayerLoggedOutEvent(author));
            cows.forEach(Entity::discard);
            author.discard();
        }
        helper.succeed();
    }

    private static void touchNewCow(GameTestHelper helper, ServerPlayer author, List<LivingEntity> cows) {
        LivingEntity cow = EntityType.COW.create(helper.getLevel());
        cow.setPos(helper.absolutePos(new BlockPos(2 + cows.size() % 6, 1, 3)).getCenter());
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "US2-D07 fixture: cow not added");
        cows.add(cow);
        helper.assertTrue(OverwriteMarks.contact(author, cow), "US2-D07 fixture: touch " + cows.size() + " refused");
    }
}
