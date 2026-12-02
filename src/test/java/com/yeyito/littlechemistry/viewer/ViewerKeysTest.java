package com.yeyito.littlechemistry.viewer;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.FireworkExplosion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

final class ViewerKeysTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : List.of(Items.LEATHER_HELMET, Items.POTION, Items.LINGERING_POTION, Items.FIREWORK_STAR,
				Items.STICK)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, 1).build());
			}
		}
	}

	@Test
	void plainItemsUseTheirItemId() {
		assertEquals("minecraft:stick", ViewerKeys.key(new ItemStack(Items.STICK)));
		assertEquals("minecraft:stick", ViewerKeys.baseKey(new ItemStack(Items.STICK)));
		assertEquals("", ViewerKeys.key(ItemStack.EMPTY));
	}

	@Test
	void dyeColourIsAVariantOfTheSameBaseItem() {
		ItemStack plain = new ItemStack(Items.LEATHER_HELMET);
		ItemStack red = plain.copy();
		red.set(DataComponents.DYED_COLOR, new DyedItemColor(0xB02E26));
		ItemStack blue = plain.copy();
		blue.set(DataComponents.DYED_COLOR, new DyedItemColor(0x3C44AA));
		assertEquals(ViewerKeys.baseKey(plain), ViewerKeys.baseKey(red));
		assertNotEquals(ViewerKeys.key(plain), ViewerKeys.key(red));
		assertNotEquals(ViewerKeys.key(red), ViewerKeys.key(blue));
		ItemStack sameRed = plain.copy();
		sameRed.set(DataComponents.DYED_COLOR, new DyedItemColor(0xB02E26));
		assertEquals(ViewerKeys.key(red), ViewerKeys.key(sameRed));
	}

	@Test
	void potionsAndFireworkStarsKeepTheirSubtypes() {
		ItemStack healing = PotionContents.createItemStack(Items.LINGERING_POTION, Potions.HEALING);
		ItemStack swiftness = PotionContents.createItemStack(Items.LINGERING_POTION, Potions.SWIFTNESS);
		assertNotEquals(ViewerKeys.key(healing), ViewerKeys.key(swiftness));
		assertEquals("minecraft:lingering_potion", ViewerKeys.baseKey(healing));

		ItemStack star = new ItemStack(Items.FIREWORK_STAR);
		star.set(DataComponents.FIREWORK_EXPLOSION, new FireworkExplosion(FireworkExplosion.Shape.STAR,
				IntList.of(0xFF0000), IntList.of(), true, false));
		ItemStack other = new ItemStack(Items.FIREWORK_STAR);
		other.set(DataComponents.FIREWORK_EXPLOSION, new FireworkExplosion(FireworkExplosion.Shape.STAR,
				IntList.of(0xFF0000), IntList.of(), false, false));
		assertNotEquals(ViewerKeys.key(star), ViewerKeys.key(other));
		assertNotEquals(ViewerKeys.key(star), ViewerKeys.key(new ItemStack(Items.FIREWORK_STAR)));
	}

	@Test
	void damageIsNotAVariant() {
		ItemStack damaged = new ItemStack(Items.LEATHER_HELMET);
		damaged.set(DataComponents.MAX_DAMAGE, 55);
		damaged.set(DataComponents.DAMAGE, 20);
		assertEquals(ViewerKeys.key(new ItemStack(Items.LEATHER_HELMET)), ViewerKeys.key(damaged));
	}
}
