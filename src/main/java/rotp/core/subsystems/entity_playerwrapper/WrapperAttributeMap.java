package rotp.core.subsystems.entity_playerwrapper;

import java.util.Collection;
import java.util.Set;

import javax.annotation.Nullable;

import com.google.common.collect.Multimap;

import net.minecraft.core.Holder;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

/** The body owns its attributes. Only those it lacks live on the borrowed player. */
final class WrapperAttributeMap extends AttributeMap {
	private final AttributeMap body;

	WrapperAttributeMap(AttributeMap body) {
		super(DefaultAttributes.getSupplier(EntityType.PLAYER));
		this.body = body;
	}

	@Override
	public boolean hasAttribute(Holder<Attribute> attribute) {
		return body.hasAttribute(attribute) || super.hasAttribute(attribute);
	}

	@Override
	public boolean hasModifier(Holder<Attribute> attribute, ResourceLocation id) {
		return body.hasAttribute(attribute) ? body.hasModifier(attribute, id) : super.hasModifier(attribute, id);
	}

	@Override
	@Nullable
	public AttributeInstance getInstance(Holder<Attribute> attribute) {
		return body.hasAttribute(attribute) ? body.getInstance(attribute) : super.getInstance(attribute);
	}

	@Override
	public double getValue(Holder<Attribute> attribute) {
		return body.hasAttribute(attribute) ? body.getValue(attribute) : super.getValue(attribute);
	}

	@Override
	public double getBaseValue(Holder<Attribute> attribute) {
		return body.hasAttribute(attribute) ? body.getBaseValue(attribute) : super.getBaseValue(attribute);
	}

	@Override
	public double getModifierValue(Holder<Attribute> attribute, ResourceLocation id) {
		return body.hasAttribute(attribute) ? body.getModifierValue(attribute, id) : super.getModifierValue(attribute, id);
	}

	// Bulk addition already calls getInstance. Removal looks directly in each map's own instances.
	@Override
	public void removeAttributeModifiers(Multimap<Holder<Attribute>, AttributeModifier> modifiers) {
		body.removeAttributeModifiers(modifiers);
		super.removeAttributeModifiers(modifiers);
	}

	@Override
	public Set<AttributeInstance> getAttributesToSync() {
		return body.getAttributesToSync();
	}

	@Override
	public Set<AttributeInstance> getAttributesToUpdate() {
		return body.getAttributesToUpdate();
	}

	@Override
	public Collection<AttributeInstance> getSyncableAttributes() {
		return body.getSyncableAttributes();
	}

	@Override
	public void assignAllValues(AttributeMap map) {
		body.assignAllValues(map);
	}

	@Override
	public void assignBaseValues(AttributeMap map) {
		body.assignBaseValues(map);
	}

	@Override
	public ListTag save() {
		return body.save();
	}

	@Override
	public void load(ListTag nbt) {
		body.load(nbt);
	}
}
