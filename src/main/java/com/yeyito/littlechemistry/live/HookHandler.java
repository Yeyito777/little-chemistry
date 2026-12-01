package com.yeyito.littlechemistry.live;

/** Code a live feature runs inside a hooked method. Exceptions are caught and reported, never thrown into the game. */
@FunctionalInterface
public interface HookHandler {
	void handle(HookCall call) throws Exception;
}
