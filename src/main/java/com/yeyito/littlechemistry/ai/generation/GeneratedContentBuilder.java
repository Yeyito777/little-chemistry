package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.content.DynamicArmorDisplayTextureSpec;
import com.yeyito.littlechemistry.content.DynamicArmorGeometry;
import com.yeyito.littlechemistry.content.DynamicArmorProperties;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicEntityProperties;
import com.yeyito.littlechemistry.content.DynamicHeldModel;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemVisuals;
import com.yeyito.littlechemistry.content.DynamicParticleDefinition;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicStorageSpec;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.util.List;

/** A composable convenience builder available to world-authored generated Java. */
public final class GeneratedContentBuilder {
	private DynamicTextureSpec texture;
	private DynamicBlockProperties block;
	private DynamicItemProperties item;
	private DynamicArmorProperties armor;
	private DynamicArmorDisplayTextureSpec armorDisplayTexture;
	private DynamicBlockModel blockModel;
	private DynamicRarity rarity;
	private String description = "";
	private List<DynamicParticleDefinition> particles = List.of();
	private DynamicWorkstationSpec workstation;
	private DynamicEntityProperties entity;
	private DynamicEntityModel entityModel;
	private DynamicItemVisuals itemVisuals = DynamicItemVisuals.NONE;
	private DynamicStorageSpec storage;
	private DynamicArmorGeometry armorGeometry;
	private DynamicHeldModel heldModel;
	private DynamicFluidSpec fluid;
	private com.yeyito.littlechemistry.transport.DynamicBlockConnections connections;
	private com.yeyito.littlechemistry.transport.DynamicTransportSpec transport;

	private GeneratedContentBuilder() {
	}

	public static GeneratedContentBuilder create() {
		return new GeneratedContentBuilder();
	}

	public GeneratedContentBuilder texture(DynamicTextureSpec value) { texture = value; return this; }
	public GeneratedContentBuilder block(DynamicBlockProperties value) { block = value; return this; }
	public GeneratedContentBuilder item(DynamicItemProperties value) { item = value; return this; }
	public GeneratedContentBuilder armor(DynamicArmorProperties value) { armor = value; return this; }
	public GeneratedContentBuilder armorDisplayTexture(DynamicArmorDisplayTextureSpec value) {
		armorDisplayTexture = value;
		return this;
	}
	public GeneratedContentBuilder blockModel(DynamicBlockModel value) { blockModel = value; return this; }
	public GeneratedContentBuilder rarity(DynamicRarity value) { rarity = value; return this; }
	/** Tooltip text, at most 200 characters (wrapped in game); say how to use the content, including controls. */
	public GeneratedContentBuilder description(String value) { description = value; return this; }
	public GeneratedContentBuilder particles(List<DynamicParticleDefinition> value) { particles = value; return this; }
	public GeneratedContentBuilder workstation(DynamicWorkstationSpec value) { workstation = value; return this; }
	public GeneratedContentBuilder entity(DynamicEntityProperties value) { entity = value; return this; }
	public GeneratedContentBuilder entityModel(DynamicEntityModel value) { entityModel = value; return this; }
	public GeneratedContentBuilder itemVisuals(DynamicItemVisuals value) { itemVisuals = value; return this; }
	public GeneratedContentBuilder storage(DynamicStorageSpec value) { storage = value; return this; }
	public GeneratedContentBuilder armorGeometry(DynamicArmorGeometry value) { armorGeometry = value; return this; }
	/** Optional 3D model shown in hands, on the ground and in frames; the inventory keeps the icon unless it opts in. */
	public GeneratedContentBuilder heldModel(DynamicHeldModel value) { heldModel = value; return this; }
	/** Makes this item a bucket of a real placeable fluid (see the fluid contract). */
	public GeneratedContentBuilder fluid(DynamicFluidSpec value) { fluid = value; return this; }
	/** Joins this block to its neighbours with per-face model parts (see the connections contract). */
	public GeneratedContentBuilder connections(com.yeyito.littlechemistry.transport.DynamicBlockConnections value) {
		connections = value;
		return this;
	}
	/** Energy, fluid, and item transport: conduits, buffers, and ports (see the transport contract). */
	public GeneratedContentBuilder transport(com.yeyito.littlechemistry.transport.DynamicTransportSpec value) {
		transport = value;
		return this;
	}

	public GeneratedContentSpec build(String behaviorSource) {
		DynamicItemVisuals visuals = heldModel == null ? itemVisuals : itemVisuals.withHeldModel(heldModel);
		return new GeneratedContentSpec(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel,
				rarity, description, particles, workstation, entity, entityModel, visuals, storage, armorGeometry, fluid,
				connections, transport);
	}
}
