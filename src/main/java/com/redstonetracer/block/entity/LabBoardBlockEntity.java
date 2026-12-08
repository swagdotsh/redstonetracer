package com.redstonetracer.block.entity;

import com.redstonetracer.block.LabBoardBlock;
import com.redstonetracer.lab.LabChecker;
import com.redstonetracer.lab.LabGoal;
import com.redstonetracer.net.NetworkSimulator;
import com.redstonetracer.registry.ModBlockEntities;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class LabBoardBlockEntity extends BlockEntity {
	public static final int MAX_GOALS = 40;
	private static final int CHECK_EVERY = 100;

	private final com.redstonetracer.service.Ownership ownership = new com.redstonetracer.service.Ownership();
	private String title = "New lab";
	private String notes = "";
	private final List<LabGoal> goals = new ArrayList<>();
	private final List<LabChecker.Result> results = new ArrayList<>();
	private int timer = 20;
	private boolean wasComplete;

	public com.redstonetracer.service.Ownership ownership() { return ownership; }

	public LabBoardBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.LAB_BOARD, pos, state);
		wasComplete = state.hasProperty(LabBoardBlock.COMPLETE) && state.getValue(LabBoardBlock.COMPLETE);
	}

	public String getTitle() { return title; }

	public String getNotes() { return notes; }

	public List<LabGoal> getGoals() { return goals; }

	public List<LabChecker.Result> getResults() { return results; }

	public int passed() {
		int n = 0;
		for (LabChecker.Result r : results) if (r.pass()) n++;
		return n;
	}

	public boolean complete() {
		return !goals.isEmpty() && results.size() == goals.size() && passed() == goals.size();
	}

	public int signal() {
		if (goals.isEmpty() || results.size() != goals.size()) return 0;
		return Math.round(15f * passed() / goals.size());
	}

	public void setMeta(String title, String notes) {
		this.title = title;
		this.notes = notes;
		setChanged();
	}

	public void setGoals(List<LabGoal> list) {
		goals.clear();
		goals.addAll(list.subList(0, Math.min(list.size(), MAX_GOALS)));
		changed();
	}

	public void addGoal(LabGoal goal) {
		if (goals.size() < MAX_GOALS) goals.add(goal);
		changed();
	}

	public void removeGoal(int index) {
		if (index >= 0 && index < goals.size()) goals.remove(index);
		changed();
	}

	public void moveGoal(int index, int dir) {
		int to = index + dir;
		if (index < 0 || index >= goals.size() || to < 0 || to >= goals.size()) return;
		goals.add(to, goals.remove(index));
		changed();
	}

	private void changed() {
		setChanged();
		check(false);
	}

	public void check(boolean announce) {
		if (level == null || level.isClientSide()) return;
		int before = signal();
		results.clear();
		NetworkSimulator.probe(() -> {
			for (LabGoal g : goals) {
				LabChecker.Result r;
				try {
					r = LabChecker.check(level, worldPosition, g);
				} catch (RuntimeException e) {
					r = new LabChecker.Result(false, "Couldn't check: " + e.getMessage());
				}
				results.add(r);
			}
			return null;
		});
		boolean done = complete();
		BlockState state = getBlockState();
		if (state.hasProperty(LabBoardBlock.COMPLETE) && state.getValue(LabBoardBlock.COMPLETE) != done) {
			level.setBlock(worldPosition, state.setValue(LabBoardBlock.COMPLETE, done), 3);
		}
		if (signal() != before) level.updateNeighbourForOutputSignal(worldPosition, state.getBlock());
		if (done && !wasComplete && announce && level instanceof ServerLevel server) {
			server.playSound(null, worldPosition, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 1f, 1f);
			for (ServerPlayer p : server.players()) {
				if (p.blockPosition().distSqr(worldPosition) <= 32 * 32) {
					p.sendOverlayMessage(Component.literal("Lab complete: " + title).withStyle(ChatFormatting.GREEN));
				}
			}
		}
		wasComplete = done;
	}

	public void serverTick() {
		if (goals.isEmpty()) return;
		if (--timer > 0) return;
		timer = CHECK_EVERY;
		check(true);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		title = input.getStringOr("Title", "New lab");
		ownership.load(input);
		notes = input.getStringOr("Notes", "");
		goals.clear();
		input.read("Goals", LabGoal.CODEC.listOf()).ifPresent(goals::addAll);
		results.clear();
		timer = 20;
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("Title", title);
		ownership.save(output);
		output.putString("Notes", notes);
		output.store("Goals", LabGoal.CODEC.listOf(), List.copyOf(goals));
	}
}
