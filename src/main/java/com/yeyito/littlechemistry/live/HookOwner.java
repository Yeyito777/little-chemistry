package com.yeyito.littlechemistry.live;

/** The feature a handler belongs to, so failures are attributed and disabled features stop running. */
interface HookOwner {
	boolean enabled();

	void reportFailure(HookTarget target, Throwable failure);
}
