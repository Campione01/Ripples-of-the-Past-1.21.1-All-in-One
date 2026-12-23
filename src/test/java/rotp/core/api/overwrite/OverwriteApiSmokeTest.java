package rotp.core.api.overwrite;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import rotp.core.api.RotpAddonApi;

public final class OverwriteApiSmokeTest {
	private static final ResourceLocation ID = ResourceLocation.parse("quartz:field");

	private OverwriteApiSmokeTest() {}

	public static void main(String[] args) {
		check(RotpAddonApi.supportsFeature("overwrite_providers_v1"), "missing API catalogue feature");
		OverwriteRegistrySmokeTest.run();
		checkSchemaAndRequest();
		checkTierAndPrice();
		checkPlanAndReceipt();
		System.out.println("Overwrite schema, request, tier, price, subject, plan and receipt invariants passed.");
	}

	private static void checkSchemaAndRequest() {
		var choices = new HashSet<>(Set.of("east"));
		var fields = new HashMap<String, OperationSchema.Field>();
		fields.put("side", new OperationSchema.Field(OperationSchema.InputKind.CHOICE, true, Optional.empty(), choices));
		var targets = new HashSet<>(Set.of(SubjectRef.Kind.MOB));
		var range = new OperationSchema.Magnitude(-2, 2, 0.5, "distance");
		var mode = new OperationSchema.Mode(targets, OperationSchema.Intent.NEUTRAL,
				OperationSchema.SelfAccess.DIRECT, Optional.of(range), Set.of(), fields);
		var modes = new HashMap<>(Map.of("move", mode));
		var schema = new OperationSchema(ID, 1, OperationSchema.Kind.STATE, modes);
		var inputs = new HashMap<String, WriteRequest.Input>();
		inputs.put("side", new WriteRequest.Selection("east"));
		var parameters = new WriteRequest.Parameters(-1.5, "move", "", true, inputs);
		choices.clear();
		fields.clear();
		targets.clear();
		modes.clear();
		inputs.clear();
		check(schema.accepts(SubjectRef.Kind.MOB, parameters), "caller changed the input snapshot");
		check(!schema.accepts(SubjectRef.Kind.PLAYER, parameters), "wrong target kind");
		check(!mode.accepts(new WriteRequest.Parameters(0, "move", "", false, Map.of())), "missing required field");
		check(!mode.accepts(new WriteRequest.Parameters(0, "move", "", false,
				Map.of("side", new WriteRequest.Selection("west")))), "illegal choice");
		check(!range.accepts(0.25) && !range.accepts(3), "invalid step or upper bound");
		checkEvidence();
		expectInvalid(() -> new WriteRequest.Parameters(Double.NaN, "", "", false, Map.of()));
		expectImmutable(() -> parameters.inputs().clear());
		expectImmutable(() -> schema.modes().clear());
		expectImmutable(() -> mode.inputs().get("side").choices().clear());
		var args = new ArrayList<>(List.of("007"));
		var label = new OperationSchema.Label("example.number", args);
		args.clear();
		check(label.arguments().equals(List.of("007")), "label changed after construction");
	}

	/** Nobody has to agree to a write: the evidence is mark, contact and domain, and built callers still find their constructor. */
	private static void checkEvidence() {
		var parts = Arrays.stream(WriteRequest.Evidence.class.getRecordComponents())
				.map(RecordComponent::getName).toList();
		check(parts.equals(List.of("mark", "contact", "realmSession")), "the write evidence asks for " + parts);
		check(List.of(OperationSchema.SelfAccess.values()).equals(List.of(OperationSchema.SelfAccess.DIRECT)),
				"a self operation still names somebody else's consent");
		var mark = Optional.of(UUID.randomUUID());
		try {
			var built = WriteRequest.Evidence.class
					.getConstructor(Optional.class, Optional.class, Optional.class, Optional.class)
					.newInstance(mark, Optional.empty(), Optional.empty(), Optional.empty());
			check(built.equals(new WriteRequest.Evidence(mark, Optional.empty(), Optional.empty())),
					"the constructor built callers use loses its mark");
		}
		catch (ReflectiveOperationException e) {
			throw new AssertionError("a built caller of the four-part evidence no longer links", e);
		}
	}

	private static void checkTierAndPrice() {
		var actual = new HashSet<>(Set.of(ID));
		var values = new HashMap<>(Map.of("radius", 4.0));
		var gates = new HashMap<>(Map.of("move", false));
		var costs = new HashMap<>(Map.of(ID, 3.0));
		var tier = new TierView(actual, values, gates, false);
		var free = new TierView(Set.of(), values, gates, true);
		var price = new PriceTerms("move", 1, 0, costs, OperationSchema.Intent.NEUTRAL);
		actual.clear();
		values.clear();
		gates.clear();
		costs.clear();
		check(tier.heldParts().contains(ID) && tier.number("radius", 0) == 4 && !tier.allows("move"),
				"tier changed after construction");
		check(free.allows("move") && free.heldParts().isEmpty(), "unrestricted gates invented holdings");
		check(price.factor() == 0 && price.resourceCosts().get(ID) == 3, "native cost or zero factor changed");
		expectImmutable(() -> tier.values().clear());
		expectImmutable(() -> price.resourceCosts().clear());
		expectInvalid(() -> new TierView(Set.of(), Map.of("amount", Double.POSITIVE_INFINITY), Map.of(), false));
		expectInvalid(() -> new PriceTerms("", 1, -1, Map.of(), OperationSchema.Intent.HOSTILE));
	}

	private static void checkPlanAndReceipt() {
		var pos = new BlockPos.MutableBlockPos(1, 2, 3);
		var area = new SubjectRef.Area(ID, pos, Optional.empty());
		pos.set(4, 5, 6);
		check(area.origin().equals(new BlockPos(1, 2, 3)), "world origin followed a mutable cursor");
		var participants = new ArrayList<>(List.of(
				new WritePlan.Participant(area, ID, "generation", OptionalLong.of(20))));
		var data = new CompoundTag();
		var nested = new CompoundTag();
		nested.putInt("value", 7);
		data.put("nested", nested);
		var plan = new WritePlan.Ready(new WriteRequest.Parameters(0, "", "", false, Map.of()), 20,
				new PriceTerms("", 1, 1, Map.of(), OperationSchema.Intent.NEUTRAL), participants,
				Optional.empty(), Optional.empty(), data);
		var receipt = new Receipt(2, data);
		participants.clear();
		nested.putInt("value", 8);
		check(plan.participants().size() == 1, "plan lost its subject");
		expectImmutable(() -> plan.participants().clear());
		check(plan.nativePlan().getCompound("nested").getInt("value") == 7, "plan retained input tag");
		check(receipt.data().getCompound("nested").getInt("value") == 7, "receipt retained input tag");
		plan.nativePlan().getCompound("nested").putInt("value", 9);
		receipt.data().getCompound("nested").putInt("value", 10);
		check(plan.nativePlan().getCompound("nested").getInt("value") == 7, "plan exposed its tag");
		check(receipt.data().getCompound("nested").getInt("value") == 7, "receipt exposed its tag");
		expectInvalid(() -> new Receipt(0, data));
	}

	private static void expectImmutable(Runnable edit) {
		try {
			edit.run();
		}
		catch (UnsupportedOperationException expected) {
			return;
		}
		throw new AssertionError("mutable API collection");
	}

	private static void expectInvalid(Runnable construct) {
		try {
			construct.run();
		}
		catch (IllegalArgumentException expected) {
			return;
		}
		throw new AssertionError("accepted invalid value");
	}

	private static void check(boolean result, String message) {
		if (!result) throw new AssertionError(message);
	}
}
