package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.content.DynamicAlchemyTest;
import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.ModifierPolarity;
import com.yeyito.littlechemistry.modifier.ModifierRule;
import com.yeyito.littlechemistry.modifier.ModifierStat;
import com.yeyito.littlechemistry.modifier.ModifierTarget;
import com.yeyito.littlechemistry.modifier.ModifierTrigger;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ModifierPreviewTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void writesSheetAndReading(@TempDir Path directory) throws Exception {
		DynamicModifierSpec vampiric = DynamicModifierSpec.of("vampiric", "Vampiric", ModifierPolarity.BUFF, 0xA01020,
						ModifierTarget.MOB, ModifierTarget.MELEE)
				.withRule(ModifierRule.on(ModifierTrigger.HIT).then("heal", "amount", "0.25", "of", "damage"));
		DynamicModifierSpec brittle = DynamicModifierSpec.of("brittle", "Brittle", ModifierPolarity.CURSE, 0x8899AA,
						ModifierTarget.ARMOR)
				.withStat(ModifierStat.damageTaken(1.25)).withLifetime(60);
		DynamicAlchemy alchemy = new DynamicAlchemy(List.of(DynamicAlchemyTest.quicksilver()
				.withRule(ModifierRule.every(40).then("particles", "particle", "ash"))), List.of())
				.withModifier(vampiric).withModifier(brittle);
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		ModifierPreview.write(alchemy, directory, sheets);
		assertEquals(List.of("modifiers.png", "modifiers.md"), sheets.stream().map(ContentPreview.Sheet::file).toList());
		assertTrue(Files.size(directory.resolve("modifiers.png")) > 1000);
		String reading = Files.readString(directory.resolve("modifiers.md"));
		assertTrue(reading.contains("## vampiric - Vampiric (buff)"), reading);
		assertTrue(reading.contains("## effect quicksilver_poisoning"), reading);
		assertTrue(reading.contains("lasts 60 s"), reading);
		String keep = System.getenv("LC_MODIFIER_PREVIEW_OUT");
		if (keep != null) {
			Files.createDirectories(Path.of(keep));
			Files.copy(directory.resolve("modifiers.png"), Path.of(keep, "modifiers.png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			Files.copy(directory.resolve("modifiers.md"), Path.of(keep, "modifiers.md"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
	}
}
