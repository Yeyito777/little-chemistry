package com.yeyito.littlechemistry.client;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.Direction;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicPlacedShape;

public final class DynamicBlockRenderState extends BlockEntityRenderState {
	String textureHash;
	DynamicBlockModel model;
	java.util.List<DynamicBlockModelElement> assemblyElements;
	String visualState;
	boolean visuallyEmissive;
	DynamicBlockShape shape = DynamicBlockShape.FULL_CUBE;
	DynamicPlacedShape placedShape;
	Direction facing = Direction.NORTH;
	/** The model's full rotation (facing and attach tilt), shared with the block's shapes. */
	com.mojang.math.OctahedralGroup orientation = com.mojang.math.OctahedralGroup.IDENTITY;
	boolean fenceNorth;
	boolean fenceEast;
	boolean fenceSouth;
	boolean fenceWest;
	DynamicBlockMeshes.Mesh mesh;
	/** Model-space sides hidden behind solid neighbours, a bit per face ordinal. */
	int hiddenSides;
	final int[] faceLightCoords = new int[Direction.values().length];
}
