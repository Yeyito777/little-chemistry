package com.yeyito.littlechemistry.livefixture;

public class HookFixtures {
	public int counter;

	public int add(int left, int right) {
		return left + right;
	}

	public static double scale(double value) {
		return value;
	}

	public long big(long value, char ignored) {
		return value;
	}

	public boolean flag() {
		return false;
	}

	public String greet(String name) {
		return "hi " + name;
	}

	public void bump() {
		counter++;
	}
}
