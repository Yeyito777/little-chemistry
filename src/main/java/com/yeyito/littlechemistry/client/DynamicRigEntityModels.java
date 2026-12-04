package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import com.yeyito.littlechemistry.content.DynamicRigMesh;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.rendertype.RenderTypes;

import java.util.HashMap;
import java.util.Map;

/** Per-definition cache of baked rig models; keyed by name and rebuilt when the definition object changes. */
public final class DynamicRigEntityModels {
	private static final Map<String, Entry> CACHE = new HashMap<>();

	private DynamicRigEntityModels() {
	}

	static synchronized Entry find(String name, DynamicEntityModel model) {
		Entry entry = CACHE.get(name);
		if (entry == null || entry.definition != model) {
			entry = new Entry(model);
			CACHE.put(name, entry);
		}
		return entry;
	}

	public static synchronized void clear() {
		CACHE.clear();
	}

	static final class Entry {
		final DynamicEntityModel definition;
		final DynamicRigParts parts;
		final RigModel model;
		/** Rest-pose extent in blocks for culling: horizontal radius, then lowest and highest point above the feet. */
		final float radius;
		final float bottom;
		final float top;

		private Entry(DynamicEntityModel definition) {
			this.definition = definition;
			int width = definition.vanillaTexture().texture().width();
			int height = definition.vanillaTexture().texture().height();
			parts = DynamicRigParts.build(definition.rig(), DynamicRigSource.ENTITY, width, height,
					DynamicPlateExtrusion.Texels.of(definition.vanillaTexture().texture()));
			model = new RigModel(parts, definition.vanillaTexture().hash());
			float[] bounds = DynamicRigMesh.bounds(DynamicRigMesh.bake(parts.pose, width, height));
			float horizontal = 0;
			for (float value : new float[] {bounds[0], bounds[2], bounds[3], bounds[5]}) {
				horizontal = Math.max(horizontal, Math.abs(value));
			}
			radius = horizontal * 1.4143F / 16.0F;
			// Model y=24 is the ground and +Y points down.
			bottom = (24.0F - bounds[4]) / 16.0F;
			top = (24.0F - bounds[1]) / 16.0F;
		}
	}

	/** Vanilla entity model over the rig's ModelParts; the renderer supplies sources through the render state. */
	static final class RigModel extends EntityModel<DynamicEntityRenderState> {
		private final DynamicRigParts parts;

		private RigModel(DynamicRigParts parts, String skinHash) {
			super(parts.root(), texture -> DynamicTranslucency.isTranslucent(skinHash)
					? RenderTypes.entityTranslucent(texture) : RenderTypes.entityCutout(texture));
			this.parts = parts;
		}

		@Override
		public void setupAnim(DynamicEntityRenderState state) {
			parts.apply(state.rigSources);
		}
	}
}
