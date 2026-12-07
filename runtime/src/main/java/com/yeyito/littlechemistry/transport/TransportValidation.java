package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicStorageSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationSpec;

/** Definition-level rules for connections and transport, run whenever a definition is built or decoded. */
public final class TransportValidation {
	private TransportValidation() {
	}

	public static void validateDefinition(DynamicContentType type, DynamicBlockProperties block,
			DynamicBlockModel blockModel, DynamicStorageSpec storage, DynamicWorkstationSpec workstation,
			DynamicBlockConnections connections, DynamicTransportSpec transport, String behaviorSource) {
		if ((connections != null || transport != null) && type != DynamicContentType.BLOCK) {
			throw new IllegalArgumentException("Only block content may declare connections or transport");
		}
		if ((connections != null || transport != null) && block != null && block.rotation().tilts()) {
			throw new IllegalArgumentException("Connecting and transport blocks turn only about the vertical: use placement "
					+ "rotation none or facing, not " + block.rotation().serializedName());
		}
		if (connections != null) {
			if (block.shape() != DynamicBlockShape.CUSTOM || blockModel == null) {
				throw new IllegalArgumentException("A connecting block needs shape CUSTOM: its model elements are the core "
						+ "and its connection parts join neighbours");
			}
			if (block.assembly() != null) {
				throw new IllegalArgumentException("A connecting block cannot also be a multiblock assembly");
			}
			for (DynamicBlockModelElement element : connections.partElements().toList()) {
				for (DynamicBlockModelFace face : element.faces().values()) {
					if (blockModel.findTexture(face.texture()) == null) {
						throw new IllegalArgumentException("Connection part face refers to unknown model texture: "
								+ face.texture());
					}
				}
			}
		}
		boolean transportTick = DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.TRANSPORT_TICK);
		if (transport == null) {
			if (transportTick) {
				throw new IllegalArgumentException("TransportTickBehavior needs a DynamicTransportSpec with a buffer");
			}
			return;
		}
		if (transport.conduit() != null) {
			if (workstation != null || storage != null) {
				throw new IllegalArgumentException("A conduit segment cannot also be a workstation or storage");
			}
			if (transport.conduit().networked() && connections == null) {
				throw new IllegalArgumentException("A cable or pipe needs connections (DynamicBlockConnections with an arm) "
						+ "so it visibly joins its neighbours");
			}
			if (transport.conduit().kind() == DynamicConduitKind.BELT && !block.directional()) {
				throw new IllegalArgumentException("A belt must be directional: it carries items toward its front");
			}
			if (transportTick) {
				throw new IllegalArgumentException("Conduit segments have no buffer for TransportTickBehavior");
			}
		}
		if (transport.hasItemPorts() && storage == null && workstation == null) {
			throw new IllegalArgumentException("Item ports reach the block's inventory: add storage or make it a workstation");
		}
		if (transportTick && transport.energy() == null && transport.tank() == null && !transport.hasItemPorts()) {
			throw new IllegalArgumentException("TransportTickBehavior needs an energy buffer, a tank, or item ports");
		}
	}
}
