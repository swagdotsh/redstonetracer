package com.redstonetracer.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.redstonetracer.block.DeviceBlock;
import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.net.Cables;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

public class CableRenderer<T extends NetworkDeviceBlockEntity> implements BlockEntityRenderer<T, CableRenderer.State> {
	private static final int SEGMENTS = 24;
	private static final float THICKNESS = 0.04F;
	private static final int LEGACY_COLOR = 0x2E6BD9;

	public static class State extends BlockEntityRenderState {
		final List<Cable> cables = new ArrayList<>();
	}

	record Cable(Vec3 start, Vec3 end, int startBlockLight, int endBlockLight, int startSkyLight, int endSkyLight, int color, boolean striped) {}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(T device, State state, float partialTicks, Vec3 cameraPosition,
								   ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderState.extractBase(device, state, breakProgress);
		state.cables.clear();
		Level level = device.getLevel();
		if (level == null) return;

		BlockPos pos = device.getBlockPos();
		for (int port = 0; port < device.portCount(); port++) {
			NetworkDeviceBlockEntity.Link link = device.link(port);
			if (link == null || link.peer().asLong() < pos.asLong()) continue;
			if (device.peerDevice(port) == null) continue;

			Vec3 a = anchor(device.getBlockState(), port);
			Vec3 b = anchor(level.getBlockState(link.peer()), link.peerPort());
			if (a == null || b == null) continue;
			Vec3 start = a;
			Vec3 end = b.add(Vec3.atLowerCornerOf(link.peer().subtract(pos)));

			BlockPos startLightPos = BlockPos.containing(Vec3.atLowerCornerOf(pos).add(start));
			BlockPos endLightPos = BlockPos.containing(Vec3.atLowerCornerOf(link.peer()).add(b));
			Cables.CableType type = link.cable();
			state.cables.add(new Cable(start, end,
				level.getBrightness(LightLayer.BLOCK, startLightPos), level.getBrightness(LightLayer.BLOCK, endLightPos),
				level.getBrightness(LightLayer.SKY, startLightPos), level.getBrightness(LightLayer.SKY, endLightPos),
				type == null ? LEGACY_COLOR : type.color, type == Cables.CableType.CROSSOVER));
		}
	}

	private static @Nullable Vec3 anchor(BlockState state, int port) {
		return state.getBlock() instanceof DeviceBlock block ? block.cableAnchor(state, port) : null;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		for (Cable cable : state.cables) {
			poseStack.pushPose();
			poseStack.translate(cable.start().x, cable.start().y, cable.start().z);
			collector.submitCustomGeometry(poseStack, RenderTypes.leash(), (pose, buffer) -> drawRope(pose.pose(), buffer, cable));
			poseStack.popPose();
		}
	}

	private static void drawRope(Matrix4f pose, VertexConsumer buffer, Cable cable) {
		float dx = (float) (cable.end().x - cable.start().x);
		float dy = (float) (cable.end().y - cable.start().y);
		float dz = (float) (cable.end().z - cable.start().z);
		float horizontal = dx * dx + dz * dz;
		float offsetFactor = horizontal > 1.0E-4F ? Mth.invSqrt(horizontal) * THICKNESS / 2.0F : 0;
		float dxOff = horizontal > 1.0E-4F ? dz * offsetFactor : THICKNESS / 2.0F;
		float dzOff = horizontal > 1.0E-4F ? dx * offsetFactor : 0;

		for (int k = 0; k <= SEGMENTS; k++) {
			addVertexPair(buffer, pose, dx, dy, dz, THICKNESS, dxOff, dzOff, k, false, cable);
		}
		for (int k = SEGMENTS; k >= 0; k--) {
			addVertexPair(buffer, pose, dx, dy, dz, 0.0F, dxOff, dzOff, k, true, cable);
		}
	}

	private static void addVertexPair(VertexConsumer buffer, Matrix4f pose, float dx, float dy, float dz, float fudge,
									  float dxOff, float dzOff, int k, boolean backwards, Cable cable) {
		float progress = k / (float) SEGMENTS;
		int block = (int) Mth.lerp(progress, cable.startBlockLight(), cable.endBlockLight());
		int sky = (int) Mth.lerp(progress, cable.startSkyLight(), cable.endSkyLight());
		int light = LightCoordsUtil.pack(block, sky);
		float shade = k % 2 == (backwards ? 1 : 0) ? 0.8F : 1.0F;
		if (cable.striped() && (k / 3) % 2 == 1) shade *= 0.45F;
		float r = (cable.color() >> 16 & 0xFF) / 255.0F, gr = (cable.color() >> 8 & 0xFF) / 255.0F, b = (cable.color() & 0xFF) / 255.0F;

		float x = dx * progress;
		float z = dz * progress;
		float sag = 0.25F * Math.min(1.0F, Mth.sqrt(dx * dx + dy * dy + dz * dz) / 8.0F);
		float y = dy * progress - sag * 4.0F * progress * (1.0F - progress);

		buffer.addVertex(pose, x - dxOff, y + fudge, z + dzOff).setColor(r * shade, gr * shade, b * shade, 1.0F).setLight(light);
		buffer.addVertex(pose, x + dxOff, y + THICKNESS - fudge, z - dzOff).setColor(r * shade, gr * shade, b * shade, 1.0F).setLight(light);
	}

	@Override
	public boolean shouldRenderOffScreen() {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 96;
	}
}
