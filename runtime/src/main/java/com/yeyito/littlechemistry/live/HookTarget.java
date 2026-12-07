package com.yeyito.littlechemistry.live;

/** One concrete method body: internal owner name, method name, and JVM descriptor. */
public record HookTarget(String owner, String name, String descriptor) {
	public String key() {
		return name + descriptor;
	}

	@Override
	public String toString() {
		return owner.replace('/', '.') + "." + name + descriptor;
	}
}
