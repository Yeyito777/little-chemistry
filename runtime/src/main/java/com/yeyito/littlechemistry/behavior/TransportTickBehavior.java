package com.yeyito.littlechemistry.behavior;

/**
 * Optional server tick for a placed block with a transport buffer (energy and/or tank): generate, store, or use
 * charge and fluid. Networks move what the buffers offer through ports; this callback decides what the block does.
 */
public interface TransportTickBehavior extends DynamicBehavior {
	void transportTick(DynamicTransportContext context);
}
