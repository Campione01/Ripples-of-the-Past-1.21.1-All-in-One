package rotp.core.subsystems.history.items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.api.history.ItemForm;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

/** What is another with one holder than at the last look. */
final class Difference {
	/** One thing that does not stack and is another form in the same place: worn, enchanted, renamed, loaded. */
	record Became(ItemForm from, ItemForm to) {
		boolean isWear() {
			return withoutWear(from).equals(withoutWear(to));
		}

		private static DataComponentPatch withoutWear(ItemForm form) {
			return form.components().forget(component -> component == DataComponents.DAMAGE);
		}
	}

	/** @param form of the box itself */
	record Box(ItemForm form, ItemStack stack) {}

	/** What there is more of, and below zero what there is less of. */
	final Map<ItemForm, Long> change = new HashMap<>();
	final List<Became> became = new ArrayList<>();
	/** Those with something in them that are gone. */
	final List<Box> boxes = new ArrayList<>();

	/**
	 * @param last place by place; holds what is there now afterwards
	 * @return null if nothing is another
	 */
	@Nullable
	static Difference since(List<ItemStack> last, List<ItemStack> now, HolderLookup.Provider registries) {
		Difference difference = null;
		for (int place = 0; last != now && place < Math.max(last.size(), now.size()); place++) {
			if (place == last.size()) {
				last.add(ItemStack.EMPTY);
			}
			ItemStack then = last.get(place);
			ItemStack here = place < now.size() ? now.get(place) : ItemStack.EMPTY;
			if (!ItemStack.matches(then, here)) {
				difference = difference != null ? difference : new Difference();
				difference.exchange(then, here, registries);
				last.set(place, here.copy());
			}
		}
		if (difference != null) {
			Map<ItemForm, Long> change = difference.change;
			difference.boxes.removeIf(box -> change.getOrDefault(box.form(), 0L) >= 0L);
		}
		return difference;
	}

	private void exchange(ItemStack then, ItemStack now, HolderLookup.Provider registries) {
		List<ItemForm> was = count(then, -1L, registries);
		List<ItemForm> is = count(now, 1L, registries);
		if (was.size() > 1) {
			boxes.add(new Box(was.getFirst(), then));
		}
		if (!was.isEmpty() && !is.isEmpty() && !was.getFirst().equals(is.getFirst())
				&& was.getFirst().standsFor(is.getFirst())) {
			became.add(new Became(was.getFirst(), is.getFirst()));
		}
	}

	/** @return the forms in it, first that of the stack itself */
	private List<ItemForm> count(ItemStack stack, long sign, HolderLookup.Provider registries) {
		List<ItemForm> forms = new ArrayList<>();
		ItemForm.forEach(stack, registries, (form, count) -> {
			forms.add(form);
			HeldItems.add(change, form, sign * count);
		});
		return forms;
	}
}
