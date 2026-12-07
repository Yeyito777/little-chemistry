package com.yeyito.littlechemistry.agent;

import com.sun.tools.attach.VirtualMachine;

/** Runs in a short-lived child JVM and loads {@link LiveAgent} into the game process. */
public final class Attacher {
	private Attacher() {
	}

	public static void main(String[] arguments) throws Exception {
		if (arguments.length != 2) throw new IllegalArgumentException("Usage: Attacher <pid> <agent-jar>");
		VirtualMachine machine = VirtualMachine.attach(arguments[0]);
		try {
			machine.loadAgent(arguments[1]);
		} finally {
			machine.detach();
		}
	}
}
