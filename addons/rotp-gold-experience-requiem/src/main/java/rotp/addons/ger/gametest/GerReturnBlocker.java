package rotp.addons.ger.gametest;

import java.util.UUID;

import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Makes a zero fail half done: as this player is put back, another mod fails, once. The core logs that failure as an error;
 * the test task lets the one with this message through and no other.
 */
final class GerReturnBlocker {
    /** Known to build.gradle too. */
    private static final String FAILURE = "Injected respawn failure";

    private boolean armed;
    private boolean failed;

    GerReturnBlocker(GerMeleeGameTestScene scene, UUID player) {
        scene.listen(PlayerEvent.PlayerRespawnEvent.class, event -> {
            if (armed && event.getEntity().getUUID().equals(player)) {
                armed = false;
                failed = true;
                throw new IllegalStateException(FAILURE);
            }
        });
    }

    /** From now on the player's next return fails. */
    void arm() {
        armed = true;
    }

    boolean hasFailedAReturn() {
        return failed;
    }
}
