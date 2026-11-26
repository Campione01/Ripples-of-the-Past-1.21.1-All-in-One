package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandContactNullificationGameTests {
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_contact_nullification");

	private StandContactNullificationGameTests() {}

	@GameTest(template = "empty", batch = "rotp_contact_nullification")
	public static void contactUsesOnlyTheBodyBoxesAndPostsPlayerPowersAfterOthers(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer holder = scene.player(0.5, 2.0, 1.5);
		ServerPlayer bystander = scene.player(2.5, 2.0, 1.5);
		StandPower power = PowerClass.STAND.attachGet(holder);
		var standType = ModStands.STAR_PLATINUM.get();
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(standType)).status()
				== StandPowerTransitions.Status.APPLIED && standType.summon(holder, power), "fixture: summon failed");
		StandEntity stand = power.getSummonedStandEntity();
		helper.assertTrue(stand != null, "fixture: no Stand body");
		Vec3 remoteBody = helper.absoluteVec(new Vec3(4.5, 2.0, 1.5));
		stand.setPos(remoteBody.x, remoteBody.y, remoteBody.z);
		scene.afterTest(() -> {
			rotp.core.subsystems.uniqueness.StandUniqueness.releaseAll(scene.server, holder.getUUID());
			rotp.core.subsystems.ServerDuplicateCounter.StandHolders.get(scene.server).setHeld(holder.getUUID(), null);
		});
		List<StandNullificationEvent> seen = new ArrayList<>();
		Consumer<StandNullificationEvent.Time> time = event -> remember(event, holder, seen);
		Consumer<StandNullificationEvent.Others> others = event -> remember(event, holder, seen);
		Consumer<StandNullificationEvent.PlayerPowers> playerPowers = event -> remember(event, holder, seen);
		listen(StandNullificationEvent.PlayerPowers.class, playerPowers);
		listen(StandNullificationEvent.Time.class, time);
		listen(StandNullificationEvent.Others.class, others);
		try {
			holder.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200));
			holder.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 200));
			stand.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 200));
			bystander.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 200));
			StandNullificationEvent.postContact(holder, List.of(holder, stand), SOURCE);
			helper.assertTrue(seen.size() == 2 && seen.get(0) instanceof StandNullificationEvent.Others
							&& seen.get(1) instanceof StandNullificationEvent.PlayerPowers, "Contact did not post exactly Others then PlayerPowers: " + seen);
			for (var event : seen) {
				helper.assertTrue(event.isContact() && event.getContactBodies().equals(List.of(holder, stand))
								&& event.getRegions().equals(List.of(holder.getBoundingBox(), stand.getBoundingBox())),
						"Contact did not report the holder and Stand's exact body boxes");
				helper.assertTrue(event.isInRange(holder) && event.isInRange(stand) && !event.isInRange(bystander)
								&& !event.isInRange(bystander.position()),
						"Contact included the gap in between the holder and his Stand");
			}
			helper.assertTrue(holder.hasEffect(MobEffects.MOVEMENT_SPEED)
							&& !holder.hasEffect(ModStatusEffects.SENSORY_OVERLOAD)
							&& !stand.hasEffect(ModStatusEffects.SENSORY_OVERLOAD)
							&& bystander.hasEffect(ModStatusEffects.SENSORY_OVERLOAD),
					"Contact did not clear only the Stand-inflicted effect from the two bodies");

			seen.clear();
			StandNullificationEvent.post(holder, holder.position(), 6.0, SOURCE);
			helper.assertTrue(seen.size() == 2 && seen.get(0) instanceof StandNullificationEvent.Time
							&& seen.get(1) instanceof StandNullificationEvent.Others
							&& !seen.get(1).isContact() && seen.get(1).getContactBodies().isEmpty(),
					"Ordinary nullification must still post Time then Others without PlayerPowers: " + seen);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(time);
			NeoForge.EVENT_BUS.unregister(others);
			NeoForge.EVENT_BUS.unregister(playerPowers);
		}
		helper.succeed();
	}

	private static void remember(StandNullificationEvent event, LivingEntity holder, List<StandNullificationEvent> seen) {
		if (event.getCaster() == holder && event.getSource().equals(SOURCE)) {
			seen.add(event);
		}
	}

	private static <T extends StandNullificationEvent> Consumer<T> listen(Class<T> phase, Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, phase, listener);
		return listener;
	}
}
