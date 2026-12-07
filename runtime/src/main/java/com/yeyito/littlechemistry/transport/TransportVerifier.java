package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;

/** {@code verify} checks for connections and transport, reported alongside the other problems. */
public final class TransportVerifier {
	private TransportVerifier() {
	}

	public static void validate(GeneratedContentSpec generated, String behaviorSource) {
		if (generated.block() == null) {
			if (generated.connections() != null || generated.transport() != null) {
				ValidationProblems.report("Only a generated block may declare connections or transport");
			}
			if (com.yeyito.littlechemistry.behavior.DynamicBehaviorSource.supports(behaviorSource,
					com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability.TRANSPORT_TICK)) {
				ValidationProblems.report("TransportTickBehavior applies only to blocks with a DynamicTransportSpec");
			}
			return;
		}
		try {
			TransportValidation.validateDefinition(DynamicContentType.BLOCK, generated.block(), generated.blockModel(),
					generated.storage(), generated.workstation(), generated.connections(), generated.transport(),
					behaviorSource);
		} catch (IllegalArgumentException problem) {
			ValidationProblems.report(problem.getMessage());
		}
		if (generated.connections() != null) {
			for (String rule : generated.connections().connectTo()) {
				String unknown = ConnectionRules.unknownReference(rule);
				if (unknown != null) ValidationProblems.report(unknown);
			}
			for (String problem : com.yeyito.littlechemistry.trait.TraitVerification.connectionRuleProblems(generated)) {
				ValidationProblems.report(problem);
			}
			if (generated.connections().arm().isEmpty() && generated.connections().straight() == null
					&& generated.connections().cap().isEmpty() && !generated.connections().mergeFaces()) {
				ValidationProblems.report("Connections without an arm, straight, cap, or mergeFaces change nothing visible");
			}
		}
		DynamicTransportSpec transport = generated.transport();
		if (transport != null && transport.conduit() != null
				&& transport.conduit().kind() == DynamicConduitKind.BELT && generated.blockModel() != null) {
			float top = 0;
			for (var element : generated.blockModel().elements()) if (element.collision()) top = Math.max(top, element.toY());
			if (top <= 0 || top > 12) {
				ValidationProblems.report("A belt needs a collision surface between 1 and 12 pixels high for things to ride on");
			}
		}
	}
}
