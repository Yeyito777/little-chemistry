package com.yeyito.littlechemistry.livefixture;

/** Members generated code may now use directly (see PrivateAccess). */
public class PrivateMembersFixture {
	private int secret = 7;
	private static String label = "fixture";
	int packageCount = 1;

	private int twice(int value) {
		return value * 2;
	}

	private static String shout(String text) {
		return text.toUpperCase(java.util.Locale.ROOT);
	}

	protected String guarded() {
		return "guarded";
	}

	protected String overridable() {
		return "base";
	}

	private PrivateMembersFixture(String ignored) {
	}

	public PrivateMembersFixture() {
	}

	public static class Child extends PrivateMembersFixture {
		private int childOnly = 3;
	}
}
