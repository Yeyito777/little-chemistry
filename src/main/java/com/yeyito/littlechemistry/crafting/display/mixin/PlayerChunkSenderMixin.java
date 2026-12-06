package com.yeyito.littlechemistry.crafting.display.mixin;

import com.yeyito.littlechemistry.crafting.display.TableDisplaySync;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player who is sent a chunk (joining, walking up, respawning) gets the items lying on its tables right after it. */
@Mixin(PlayerChunkSender.class)
abstract class PlayerChunkSenderMixin {
	@Inject(method = "sendChunk", at = @At("TAIL"))
	private static void littleChemistry$sendTableItems(ServerGamePacketListenerImpl connection, ServerLevel level,
			LevelChunk chunk, CallbackInfo callback) {
		TableDisplaySync.chunkSent(connection.player, level, chunk);
	}
}
