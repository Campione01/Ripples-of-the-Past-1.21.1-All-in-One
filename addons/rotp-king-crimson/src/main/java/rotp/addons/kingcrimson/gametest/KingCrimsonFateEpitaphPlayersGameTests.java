package rotp.addons.kingcrimson.gametest;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipChooser;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.ClipEvent;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.Kind;
import rotp.addons.kingcrimson.epitaph.human.PlayerHostility;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.addons.kingcrimson.epitaph.sandbox.FatedBeat;
import rotp.addons.kingcrimson.state.KingCrimsonFateEpitaph;

import static rotp.addons.kingcrimson.gametest.KingCrimsonFateEpitaphScene.BITES_THE_DUST;

/**
 * The Epitaph that comes ahead of a fate shows his node whoever stands by (UF4-CK-D02). A player hostile to him at the
 * press, by his Stand on him or by blows traded, was taken into the room of the manga form and given a mind set on him: in
 * the room his phantom was struck down before the node, so the node had no subject and the clip showed a blow that never
 * came, or nothing. The press of the key still foresees such a player, as the manga form has it.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonFateEpitaphPlayersGameTests {
    /** A death of Bites the Dust this many ticks after the ledger lands: the prediction begins at the lead, 121 ahead. */
    private static final int NODE = 150;

    private KingCrimsonFateEpitaphPlayersGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_fate_epitaph_players_stand")
    public static void aPlayerWhoseStandIsOnHimDoesNotKeepHisNodeOutOfThePrediction(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-players-stand");
        scene.decideAfter(3);
        scene.fixture.steadyHealth();
        allowPvp(scene);
        // he watches him with King Crimson out, as the other players of the pass did; one blow of a fist kills him
        ServerPlayer watcher = scene.joined("kc-fate-watcher", 6.5D, 2.5D);
        aim(watcher, scene.user);
        scene.user.setHealth(1.0F);
        long[] landing = {-1L};
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(PlayerHostility.hostile(watcher, scene.user), "Setup: the watcher is not hostile to him");
            landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger.death(scene.user.getUUID(), NODE, scene.cause()));
        }));
        helper.runAfterDelay(2 + NODE - KingCrimsonFateEpitaph.LEAD_TICKS + 12, () -> scene.fixture.guarded(() -> {
            aboutHisDeath(scene, landing[0]);
            scene.fixture.finish("A player whose Stand is on him does not keep his node out of the prediction");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_fate_epitaph_players_blows")
    public static void aPlayerWhoTradedBlowsWithHimDoesNotKeepHisNodeOutOfThePrediction(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-players-blows");
        scene.decideAfter(3);
        scene.fixture.steadyHealth();
        // at full health, against a sword that kills him in three blows
        ServerPlayer foe = scene.fixture.other("kc-fate-foe", 6.5D, 2.5D);
        foe.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
        aim(foe, scene.user);
        scene.fixture.foe(foe);
        long[] landing = {-1L};
        helper.runAfterDelay(2, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(PlayerHostility.hostile(foe, scene.user), "Setup: the foe is not hostile to him");
            landing[0] = scene.fate(BITES_THE_DUST, ledger -> ledger.death(scene.user.getUUID(), NODE, scene.cause()));
        }));
        helper.runAfterDelay(2 + NODE - KingCrimsonFateEpitaph.LEAD_TICKS + 12, () -> scene.fixture.guarded(() -> {
            aboutHisDeath(scene, landing[0]);
            scene.fixture.finish("A player who traded blows with him does not keep his node out of the prediction");
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "kc_fate_epitaph_players_press")
    public static void thePressOfTheKeyStillForeseesThePlayersHostileToHimAndTheFateDoesNot(GameTestHelper helper) {
        var scene = new KingCrimsonFateEpitaphScene(helper, "kc-fate-players-press");
        allowPvp(scene);
        ServerPlayer watcher = scene.joined("kc-fate-press-watcher", 6.5D, 2.5D);
        aim(watcher, scene.user);
        ServerPlayer foe = scene.fixture.other("kc-fate-press-foe", 2.5D, 6.5D);
        scene.fixture.foe(foe);
        // no foe of his, but his arrow flies at him: the press takes it with its maker
        ServerPlayer archer = scene.fixture.other("kc-fate-press-archer", 10.5D, 6.5D);
        helper.runAfterDelay(3, () -> scene.fixture.guarded(() -> {
            helper.assertTrue(PlayerHostility.hostile(watcher, scene.user) && PlayerHostility.hostile(foe, scene.user)
                            && !PlayerHostility.hostile(archer, scene.user),
                    "Setup: the two players are not hostile to him, or the archer is");
            Arrow arrow = new Arrow(EntityType.ARROW, scene.level);
            Vec3 from = scene.fixture.spot(9.5D, 3.0D, 2.5D);
            arrow.setPos(from.x, from.y, from.z);
            arrow.setNoGravity(true);
            arrow.setOwner(archer);
            arrow.setDeltaMovement(scene.user.position().add(0.0D, 1.0D, 0.0D).subtract(from).normalize().scale(0.5D));
            scene.fixture.thing(arrow);
            EpitaphSession press = scene.fixture.pressAtFriend(null);
            boolean pressed = press.room().phantom(watcher.getId()) != null && press.room().phantom(foe.getId()) != null;
            boolean shot = press.room().phantom(archer.getId()) != null;
            press.end(EpitaphEnd.CANCELLED);
            scene.fixture.rule(pressed, "the press of the key no longer foresees the players hostile to him");
            scene.fixture.rule(shot, "Setup: the press did not take the arrow in flight at him with the player who shot it");
            EpitaphSession ahead = scene.begin(new FatedBeat(KingCrimsonFateEpitaph.LEAD_TICKS,
                    scene.death(KingCrimsonFateEpitaph.LEAD_TICKS)));
            boolean taken = ahead.room().phantom(watcher.getId()) != null || ahead.room().phantom(foe.getId()) != null;
            boolean shooter = ahead.room().phantom(archer.getId()) != null;
            ahead.end(EpitaphEnd.CANCELLED);
            scene.fixture.rule(!taken, "the prediction that comes ahead of his fate set a player hostile to him in its room");
            scene.fixture.rule(!shooter, "the prediction that comes ahead of his fate took a player along with his arrow");
            scene.fixture.finish("The press of the key still foresees the players hostile to him, and the fate does not");
        }));
    }

    // The one prediction that came ahead of the node: decided, about his death that fate brings, which his phantom lived to.
    private static void aboutHisDeath(KingCrimsonFateEpitaphScene scene, long landing) {
        var his = scene.shown.stream().filter(one -> one.player() == scene.user).toList();
        scene.fixture.rule(his.size() == 1, "Setup: not one prediction came ahead of his fate: " + scene.shown);
        if (his.isEmpty()) {
            return;
        }
        EpitaphSession session = his.getFirst().session();
        int ahead = NODE - (int) (his.getFirst().at() - landing);
        var decision = session.decision();
        ClipEvent chosen = decision == null ? null : EpitaphClipChooser.chosen(decision.events(), decision.clip());
        scene.fixture.rule(chosen != null && chosen.fated() && chosen.kind() == Kind.DEATH && chosen.hit() == ahead,
                "the clip is not about his death that fate brings " + ahead + " ticks ahead: " + session.clipSummary()
                        + ", phantoms " + session.room().all().size());
        EntityTrack track = session.record().track(scene.user.getId());
        scene.fixture.rule(track != null && track.end() == EntityTrack.End.DEATH && track.lastTick() == ahead,
                "his phantom did not live to the node and die there: "
                        + (track == null ? "no track" : track.end() + " at " + track.lastTick()));
    }

    private static void allowPvp(KingCrimsonFateEpitaphScene scene) {
        var server = scene.level.getServer();
        boolean allowed = server.isPvpAllowed();
        if (!allowed) {
            server.setPvpAllowed(true);
            scene.fixture.base.onClose(() -> server.setPvpAllowed(allowed));
        }
    }

    private static void aim(ServerPlayer from, ServerPlayer at) {
        from.lookAt(EntityAnchorArgument.Anchor.EYES, at.getEyePosition());
        from.setYHeadRot(from.getYRot());
    }
}
