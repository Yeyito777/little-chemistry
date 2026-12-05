package com.yeyito.littlechemistry.client;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.Direction;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicPlacedShape;

public final class DynamicBlockRenderState extends BlockEntityRenderState {
	/** World displays (text, pictures) prepared this frame, or null. */
	public java.util.List<com.yeyito.littlechemistry.client.screen.DisplayRendering.Prepared> displays;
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
	com.yeyito.littlechemistry.client.TransportTankRenderer.Contents tank;
	final int[] faceLightCoords = new int[Direction.values().length];
	/** Set when this cell draws its block's (or assembly's) moving parts this frame. */
	DynamicBlockRigs.Model rig;
	float[] rigPose;
	/** This cell's north-authored offset from the assembly root that anchors the rig. */
	int rigOffsetX;
	int rigOffsetY;
	int rigOffsetZ;
	/** Glow intensity by texture hash this frame (render effects), or null. */
	java.util.Map<String, Float> glows;
	com.yeyito.littlechemistry.content.DynamicContentDefinition definition;
	/** Whether the static geometry is chunk-meshed; only dynamic layers (and glow-covered textures) draw here. */
	BakedBlocks.Plan plan = BakedBlocks.plan(null);
}
