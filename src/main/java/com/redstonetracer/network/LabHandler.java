package com.redstonetracer.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.redstonetracer.block.entity.LabBoardBlockEntity;
import com.redstonetracer.lab.LabChecker;
import com.redstonetracer.lab.LabGoal;
import com.redstonetracer.service.UndoHistory;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

public final class LabHandler {
	private LabHandler() {}

	public static boolean canEdit(ServerPlayer player, LabBoardBlockEntity board) {
		return player.isCreative() || player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) || board.ownership().isOwner(player);
	}

	public static void open(ServerPlayer player, LabBoardBlockEntity board) {
		if (board.isAutoCheck() && board.getResults().size() != board.getGoals().size()) board.check(false);
		JsonObject reply = state(player, board);
		reply.addProperty("ok", true);
		reply.addProperty("message", "");
		ServerPlayNetworking.send(player, new AppPayloads.Response(board.getBlockPos(), "lab.open", reply.toString()));
	}

	private static String str(JsonObject o, String key, int max) {
		JsonElement e = o.get(key);
		String s = e == null || e.isJsonNull() ? "" : e.getAsString().strip();
		return s.length() > max ? s.substring(0, max) : s;
	}

	private static LabGoal goal(JsonObject o) {
		return new LabGoal(LabGoal.Type.parse(str(o, "type", 16)), str(o, "device", 32), str(o, "target", 128), str(o, "expect", 128),
			str(o, "label", 120), integer(o, "points", 1));
	}

	private static int integer(JsonObject o, String key, int fallback) {
		try {
			JsonElement e = o.get(key);
			return e == null || e.isJsonNull() ? fallback : Integer.parseInt(e.getAsString().strip());
		} catch (RuntimeException e) {
			return fallback;
		}
	}

	private static String goalText(LabBoardBlockEntity board, int index) {
		return index >= 0 && index < board.getGoals().size() ? board.getGoals().get(index).describe() : String.valueOf(index + 1);
	}

	private static int intOf(JsonObject o, String key) {
		return integer(o, key, -1);
	}

	private static boolean flag(JsonObject o, String key, boolean fallback) {
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() ? fallback : e.getAsBoolean();
	}

	public static String handle(ServerPlayer player, LabBoardBlockEntity board, String action, String body) {
		JsonObject a;
		try {
			JsonElement parsed = JsonParser.parseString(body.isEmpty() ? "{}" : body);
			a = parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
		} catch (RuntimeException e) {
			a = new JsonObject();
		}
		boolean ok = true;
		String message = "";
		boolean editing = !action.equals("lab.state") && !action.equals("lab.check");
		if (editing && !canEdit(player, board)) {
			ok = false;
			message = "Only " + (board.ownership().hasOwner() ? board.ownership().ownerName() + ", " : "") + "operators and creative players can edit this lab.";
		} else {
			try {
				String label = switch (action) {
					case "lab.meta" -> "edit title and instructions";
					case "lab.add" -> "add goal: " + goal(a).describe();
					case "lab.remove" -> "remove goal: " + goalText(board, intOf(a, "index"));
					case "lab.move" -> "move goal " + (intOf(a, "index") + 1);
					case "lab.import" -> "paste lab";
					case "lab.options" -> "change settings";
					default -> "";
				};
				net.minecraft.nbt.CompoundTag before = label.isEmpty() ? null : UndoHistory.snapshot(board);
				switch (action) {
					case "lab.undo", "lab.redo" -> {
						String done = action.equals("lab.undo") ? board.history().undo(board) : board.history().redo(board);
						if (done == null) {
							ok = false;
							message = action.equals("lab.undo") ? "Nothing to undo." : "Nothing to redo.";
						} else {
							board.restored();
							message = (action.equals("lab.undo") ? "Undid: " : "Redid: ") + done;
						}
					}
					case "lab.check" -> {
						board.check(true);
						message = board.passed() + " of " + board.getGoals().size() + " done.";
					}
					case "lab.meta" -> board.setMeta(str(a, "title", 48), str(a, "notes", 400));
					case "lab.options" -> board.setOptions(flag(a, "autoCheck", board.isAutoCheck()), flag(a, "showHints", board.showsHints()));
					case "lab.add" -> {
						LabGoal g = goal(a);
						String problem = g.validate();
						if (problem != null) {
							ok = false;
							message = problem;
						} else if (board.getGoals().size() >= LabBoardBlockEntity.MAX_GOALS) {
							ok = false;
							message = "A lab can have up to " + LabBoardBlockEntity.MAX_GOALS + " goals.";
						} else {
							board.addGoal(g);
						}
					}
					case "lab.remove" -> board.removeGoal(a.has("index") ? a.get("index").getAsInt() : -1);
					case "lab.move" -> board.moveGoal(a.has("index") ? a.get("index").getAsInt() : -1, a.has("dir") ? a.get("dir").getAsInt() : 0);
					case "lab.import" -> {
						JsonObject lab = JsonParser.parseString(str(a, "json", 60000)).getAsJsonObject();
						List<LabGoal> list = new ArrayList<>();
						if (lab.has("goals")) {
							for (JsonElement e : lab.getAsJsonArray("goals")) {
								LabGoal g = goal(e.getAsJsonObject());
								if (g.validate() == null) list.add(g);
							}
						}
						board.setMeta(str(lab, "title", 48), str(lab, "notes", 400));
						board.setOptions(flag(lab, "autoCheck", true), flag(lab, "showHints", true));
						board.setGoals(list);
						message = "Imported " + Math.min(list.size(), LabBoardBlockEntity.MAX_GOALS) + " goals.";
					}
					default -> {}
				}
				net.minecraft.nbt.CompoundTag after = before == null ? null : UndoHistory.snapshot(board);
				if (before != null && after != null && !before.equals(after)) board.history().push(new UndoHistory.Entry(label, before, after));
			} catch (RuntimeException e) {
				ok = false;
				message = "That isn't a lab. Copy one with the Copy button first.";
			}
		}
		JsonObject reply = state(player, board);
		reply.addProperty("ok", ok);
		reply.addProperty("message", message);
		return reply.toString();
	}

	private static JsonObject state(ServerPlayer player, LabBoardBlockEntity board) {
		JsonObject o = new JsonObject();
		o.addProperty("title", board.getTitle());
		o.addProperty("notes", board.getNotes());
		o.addProperty("canEdit", canEdit(player, board));
		o.addProperty("passed", board.passed());
		o.addProperty("total", board.getGoals().size());
		o.addProperty("score", board.score());
		o.addProperty("maxScore", board.maxScore());
		o.addProperty("autoCheck", board.isAutoCheck());
		o.addProperty("showHints", board.showsHints());
		o.addProperty("undo", board.history().undoLabel() == null ? "" : board.history().undoLabel());
		o.addProperty("redo", board.history().redoLabel() == null ? "" : board.history().redoLabel());
		boolean hints = board.showsHints() || canEdit(player, board);
		JsonArray goals = new JsonArray();
		List<LabGoal> list = board.getGoals();
		List<LabChecker.Result> results = board.getResults();
		for (int i = 0; i < list.size(); i++) {
			LabGoal g = list.get(i);
			JsonObject j = new JsonObject();
			j.addProperty("type", g.type().name());
			j.addProperty("device", g.device());
			j.addProperty("target", g.target());
			j.addProperty("expect", g.expect());
			j.addProperty("label", g.label());
			j.addProperty("points", g.points());
			j.addProperty("text", g.describe());
			if (i < results.size()) {
				j.addProperty("pass", results.get(i).pass());
				j.addProperty("detail", hints ? results.get(i).detail() : results.get(i).pass() ? "Done" : "Not done yet");
			}
			goals.add(j);
		}
		o.add("goals", goals);
		return o;
	}
}
