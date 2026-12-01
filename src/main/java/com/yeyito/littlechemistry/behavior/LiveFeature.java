package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.live.Live;

/**
 * Capability for generated content that changes the game itself rather than only its own item, block, or entity.
 *
 * <p>{@link #enable(Live)} runs once per game process when the content exists in the loaded world: on the server or
 * single-player host when the world loads or the content is invented, and on each remote multiplayer client when it
 * receives the content. Register everything through the supplied {@link Live}; it is all removed automatically when
 * the content is deleted or the world closes. Do not change the world inside {@code enable} itself.</p>
 */
public interface LiveFeature extends DynamicBehavior {
	void enable(Live live) throws Exception;
}
