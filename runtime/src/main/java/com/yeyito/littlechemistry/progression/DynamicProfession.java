package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.ValidationProblems;

/**
 * An invented villager profession. An unemployed adult villager within 16 blocks of a placed {@code workstation}
 * ({@code self} for this block, or {@code content:<name>} for another generated block) takes the job: it shows
 * {@code name} above its trades and wears a robe in {@code robeColor} with {@code trimColor} trim (0xRRGGBB). Its
 * trades are this spec's trades whose profession is {@code self} (other inventions add theirs with
 * {@code content:<this name>}). Like vanilla, a novice without trades loses the job when the workstation is broken.
 */
public record DynamicProfession(String name, String workstation, int robeColor, int trimColor) {
	public DynamicProfession {
		name = ProgressionText.label(name, "Profession name", 32);
		workstation = workstation == null || workstation.isBlank() ? "self" : workstation.strip();
		if (!workstation.equals("self") && !workstation.startsWith("content:")) {
			ValidationProblems.report("Profession workstation must be \"self\" or \"content:<generated block>\"");
		}
		ProgressionText.reference(workstation, "Profession workstation", false);
		robeColor &= 0xFFFFFF;
		trimColor &= 0xFFFFFF;
	}

	public static DynamicProfession of(String name) {
		return new DynamicProfession(name, "self", 0x6B4A2B, 0xD9B44A);
	}

	public DynamicProfession withWorkstation(String block) {
		return new DynamicProfession(name, block, robeColor, trimColor);
	}

	public DynamicProfession withColors(int robe, int trim) {
		return new DynamicProfession(name, workstation, robe, trim);
	}
}
