package rotp.addons.d4c;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CRevivalBlockerGameTests {
    private static final Set<UUID> BLOCKED = new HashSet<>();
    private static final String READY_AT = "rotp_d4c.phase2b.spine_ready_at";

    static {
        LivingRevivalBlockers.register(D4CAddon.id("test/spine_rescue"), (target, kind) ->
                kind == LivingRevivalKind.LETHAL_DAMAGE_RESCUE && BLOCKED.contains(target.getUUID()));
    }

    private D4CRevivalBlockerGameTests() {}

    @GameTest(template = "empty", batch = "d4c_revival_blocker")
    public static void spineRescueRespectsRevivalBlocker(GameTestHelper helper) {
        var player = D4CCorpseTestPlayers.silent(helper, "D4CSpineVeto", new Vec3(1.5, 2, 1.5));
        try {
            var spine = D4CSaintCorpse.id(D4CAddon.SAINT_CORPSE_SPINE.get());
            D4CSaintCorpse.setAbsorbed(player, Set.of(spine), false);
            var source = player.damageSources().genericKill();
            float health = player.getHealth();
            BLOCKED.add(player.getUUID());
            // Stop at the incoming event so the same holder can spend the rescue on the very next hit.
            var hit = NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(player, new DamageContainer(source, 1000)));
            helper.assertTrue(!hit.isCanceled() && hit.getAmount() == 1000 && player.getHealth() == health
                            && !player.hasEffect(MobEffects.REGENERATION) && !player.getPersistentData().contains(READY_AT),
                    "A vetoed spine rescue changed the hit, restored health or spent its cooldown");

            BLOCKED.remove(player.getUUID());
            // More than the health alone, but the golden hearts take what is over.
            player.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(8);
            player.setAbsorptionAmount(8);
            player.hurt(source, health + 4);
            helper.assertTrue(player.getHealth() == 4 && !player.getPersistentData().contains(READY_AT),
                    "The spine was spent on a hit that golden hearts made survivable: health " + player.getHealth());
            player.setHealth(health);
            player.invulnerableTime = 0;
            player.hurt(source, 1000);
            helper.assertTrue(player.isAlive() && player.getHealth() == 1 && player.hasEffect(MobEffects.REGENERATION)
                            && player.getPersistentData().getLong(READY_AT)
                                    == helper.getLevel().getGameTime() + D4CPhase2BSpec.SPINE_COOLDOWN_TICKS,
                    "The absorbed spine was not ready immediately after the veto");
        } finally {
            BLOCKED.remove(player.getUUID());
            D4CSaintCorpse.setAbsorbed(player, Set.of(), false);
            player.discard();
        }
        helper.succeed();
    }
}
