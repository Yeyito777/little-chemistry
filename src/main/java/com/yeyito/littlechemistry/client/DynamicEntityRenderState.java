package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicEntityVisualProfile;
import com.yeyito.littlechemistry.content.DynamicRig;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;

/** Render-thread snapshot for a logical generated carrier entity. */
public final class DynamicEntityRenderState extends HumanoidRenderState {
	/** World displays (text, pictures) prepared this frame, or null. */
	public java.util.List<com.yeyito.littlechemistry.client.screen.DisplayRendering.Prepared> displays;
	public String contentName = "";
	public String modelTextureHash = "";
	public DynamicEntityVisualProfile profile = DynamicEntityVisualProfile.CUSTOM;
	public boolean flying;
	public float logicalWidth = 1.0F;
	public float logicalHeight = 1.0F;
	/** Native vehicles tilt the whole model: pitch nose-down positive, roll right-wing-down positive. */
	public float vehiclePitch;
	public float vehicleRoll;
	/** Animation inputs for rig models, indexed by {@link DynamicRigSource} slot then declared state. */
	/** Glow intensity by texture hash this frame (render effects), or null. */
	public java.util.Map<String, Float> glows;
	public final double[] rigSources = new double[DynamicRigSource.COUNT + DynamicRig.MAX_STATES];
}
