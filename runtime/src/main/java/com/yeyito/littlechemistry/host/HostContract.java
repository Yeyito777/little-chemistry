package com.yeyito.littlechemistry.host;

/**
 * A host's own authoring contract, written to {@code reference/contracts/<file>} of its jobs and listed in their
 * {@code reference/API.md} with {@code summary} ("read when ..."). Use it for host rules the engine cannot know: what a
 * level must contain, which exits it needs, the host's own API classes generated code may call.
 */
public record HostContract(String file, String summary, String content) {
	public HostContract {
		if (file == null || !file.matches("[a-z0-9][a-z0-9_-]{0,48}\\.md")) {
			throw new IllegalArgumentException("Host contract file must look like name.md: " + file);
		}
		if (summary == null || summary.isBlank()) throw new IllegalArgumentException("Host contract needs a summary");
		if (content == null || content.isBlank()) throw new IllegalArgumentException("Host contract needs content");
		summary = summary.strip();
	}

	public String path() {
		return "reference/contracts/" + file;
	}
}
