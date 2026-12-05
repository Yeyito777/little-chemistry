package com.yeyito.littlechemistry.transport;

/** Direction of flow through a port, seen from the block: IN accepts, OUT offers, BOTH stores (batteries, tanks). */
public enum DynamicPortMode {
	IN,
	OUT,
	BOTH;

	public boolean accepts() {
		return this != OUT;
	}

	public boolean offers() {
		return this != IN;
	}
}
