package com.redstonetracer.item;

import com.redstonetracer.block.entity.NetworkDeviceBlockEntity;
import com.redstonetracer.net.Cables;
import com.redstonetracer.net.Cables.CableType;
import com.redstonetracer.network.CablePayloads;
import com.redstonetracer.network.CablePayloads.PortInfo;
import com.redstonetracer.registry.ModComponents;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

public class CableItem extends Item {
	private final @Nullable CableType type;

	public CableItem(Item.Properties properties, @Nullable CableType type) {
		super(properties);
		this.type = type;
	}

	public @Nullable CableType cableType() { return type; }

	public String displayName() {
		return type == null ? "Automatic" : type.displayName;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		String text = type == null ? "Picks the right cable for the two ports"
			: switch (type) {
				case STRAIGHT -> "PC/server/router/AP -> switch";
				case CROSSOVER -> "switch -> switch, PC -> PC, PC/router -> router";
				case FIBER -> "Gigabit fiber ports, up to " + type.maxLength + " blocks";
				case CONSOLE -> "PC RS-232 -> router/switch console";
				case SERIAL_DCE -> "Router serial -> router serial. The first end you click is the DCE (it sets the clock rate)";
				case SERIAL_DTE -> "Router serial -> router serial. The first end you click is the DTE; the other end is the DCE";
			};
		out.accept(Component.literal(text).withStyle(ChatFormatting.GRAY));
		if (type != null && type != CableType.FIBER) out.accept(Component.literal("Up to " + type.maxLength + " blocks").withStyle(ChatFormatting.DARK_GRAY));
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		Player player = context.getPlayer();
		if (player == null || !(level.getBlockEntity(pos) instanceof NetworkDeviceBlockEntity device)) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		ItemStack stack = context.getItemInHand();
		if (!device.ownership().canUse(player)) {
			tell(player, device.ownership().lockedMessage(device.getHostname()));
			return InteractionResult.SUCCESS;
		}

		if (context.isSecondaryUseActive()) {
			List<ItemStack> cables = device.unplugAll();
			if (!player.hasInfiniteMaterials()) cables.forEach(c -> Block.popResource(level, pos, c));
			clearStart(stack);
			tell(player, cables.isEmpty()
				? Component.literal(device.getHostname() + " has no cables plugged in.")
				: Component.literal("Unplugged " + cables.size() + " cable" + (cables.size() == 1 ? "" : "s") + " from " + device.getHostname() + "."));
			return InteractionResult.SUCCESS;
		}

		BlockPos start = stack.get(ModComponents.CABLE_START);
		if (start != null && start.equals(pos)) {
			clearStart(stack);
			tell(player, Component.literal("Connection cancelled."));
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer sp) openPicker(sp, stack, device);
		return InteractionResult.SUCCESS;
	}

	@Override
	public void inventoryTick(ItemStack stack, net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.Entity owner,
		net.minecraft.world.entity.@Nullable EquipmentSlot slot) {
		if (owner instanceof Player player && player.isShiftKeyDown() && stack.has(ModComponents.CABLE_START)) {
			clearStart(stack);
			tell(player, Component.literal("Connection cancelled."));
		}
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (player.isSecondaryUseActive() && stack.has(ModComponents.CABLE_START)) {
			if (!level.isClientSide()) {
				clearStart(stack);
				tell(player, Component.literal("Connection cancelled."));
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	private record Start(NetworkDeviceBlockEntity device, int port) {}

	private static @Nullable Start start(Level level, ItemStack stack) {
		BlockPos pos = stack.get(ModComponents.CABLE_START);
		Integer port = stack.get(ModComponents.CABLE_START_PORT);
		if (pos == null || port == null || !(level.getBlockEntity(pos) instanceof NetworkDeviceBlockEntity d) || port >= d.portCount()) return null;
		return new Start(d, port);
	}

	private void openPicker(ServerPlayer player, ItemStack stack, NetworkDeviceBlockEntity device) {
		Start start = start(player.level(), stack);
		if (stack.has(ModComponents.CABLE_START) && start == null) {
			clearStart(stack);
			tell(player, Component.literal("The first device is gone. Start again.").withStyle(ChatFormatting.RED));
			return;
		}
		List<PortInfo> ports = new ArrayList<>();
		for (int port = 0; port < device.portCount(); port++) {
			if (Cables.takesCable(device, port)) ports.add(info(device, port, start));
		}
		String title = displayName() + " cable -> " + device.getHostname();
		String subtitle = start == null ? "Pick the port for the first end"
			: "Other end: " + start.device().getHostname() + " " + start.device().portName(start.port());
		ServerPlayNetworking.send(player, new CablePayloads.OpenPicker(device.getBlockPos(), title, subtitle, ports));
	}

	private PortInfo info(NetworkDeviceBlockEntity device, int port, @Nullable Start start) {
		String name = device.portName(port);
		String detail = device.portDescription(port);
		NetworkDeviceBlockEntity.Link link = device.link(port);
		if (link != null) {
			NetworkDeviceBlockEntity peer = device.peerDevice(port);
			String to = peer == null ? "a device that's gone" : peer.getHostname() + " " + peer.portName(link.peerPort());
			return new PortInfo(port, name, detail, false, "in use: " + to);
		}
		if (start == null) {
			String problem = type == null ? null : Cables.fitProblem(device, port, type);
			return new PortInfo(port, name, detail, problem == null, problem == null ? "" : problem);
		}
		double distance = Math.sqrt(start.device().getBlockPos().distSqr(device.getBlockPos()));
		CableType cable = type != null ? type : Cables.best(start.device(), start.port(), device, port, distance);
		if (cable == null) return new PortInfo(port, name, detail, false, "no cable joins " + start.device().portName(start.port()) + " to " + name);
		String problem = Cables.connectProblem(start.device(), start.port(), device, port, cable);
		if (problem != null) return new PortInfo(port, name, detail, false, problem);
		if (distance > cable.maxLength) {
			return new PortInfo(port, name, detail, false, "too far: " + cable.displayName + " reaches " + cable.maxLength + " blocks");
		}
		String warning = Cables.linkProblem(start.device(), device, cable);
		if (warning != null) return new PortInfo(port, name, detail, true, "link will stay down: " + warning);
		if (cable.isSerial()) {
			String role = cable == CableType.SERIAL_DCE ? "DTE" : "DCE";
			return new PortInfo(port, name, detail, true, (type == null ? "uses Serial DCE; " : "") + "this end will be the " + role);
		}
		return new PortInfo(port, name, detail, true, type == null ? "uses " + cable.displayName : "");
	}

	public void choose(ServerPlayer player, ItemStack stack, NetworkDeviceBlockEntity device, int port) {
		Start start = start(player.level(), stack);
		for (NetworkDeviceBlockEntity d : start == null ? List.of(device) : List.of(device, start.device())) {
			if (!d.ownership().canUse(player)) {
				clearStart(stack);
				tell(player, d.ownership().lockedMessage(d.getHostname()));
				return;
			}
		}
		if (port == CablePayloads.AUTO_PORT) port = autoPort(device, start);
		if (port < 0 || port >= device.portCount()) {
			tell(player, Component.literal("No free port on " + device.getHostname() + " fits this cable.").withStyle(ChatFormatting.RED));
			return;
		}
		if (start != null && start.device() == device) return;
		PortInfo info = info(device, port, start);
		if (!info.usable()) {
			tell(player, Component.literal(device.getHostname() + " " + info.name() + ": " + info.note()).withStyle(ChatFormatting.RED));
			return;
		}

		if (start == null) {
			stack.set(ModComponents.CABLE_START, device.getBlockPos().immutable());
			stack.set(ModComponents.CABLE_START_PORT, port);
			stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			tell(player, Component.literal("Plugged into " + device.getHostname() + " " + device.portName(port) + ". Now click the other device, or crouch to cancel."));
			return;
		}

		if (start.device().link(start.port()) != null) {
			clearStart(stack);
			tell(player, Component.literal(start.device().getHostname() + " " + start.device().portName(start.port())
				+ " was taken meanwhile. Start again.").withStyle(ChatFormatting.RED));
			return;
		}
		double distance = Math.sqrt(start.device().getBlockPos().distSqr(device.getBlockPos()));
		CableType cable = type != null ? type : Cables.best(start.device(), start.port(), device, port, distance);
		if (cable == null) return;
		start.device().connect(start.port(), device.getBlockPos().immutable(), port, cable);
		device.connect(port, start.device().getBlockPos().immutable(), start.port(), cable.otherEnd());
		clearStart(stack);
		stack.consume(1, player);

		String a = start.device().getHostname() + " " + start.device().portName(start.port());
		String b = device.getHostname() + " " + device.portName(port);
		String warning = Cables.linkProblem(start.device(), device, cable);
		if (warning != null) {
			tell(player, Component.literal("Connected " + a + " <-> " + b + " with " + cable.displayName + ", but the " + warning + ".")
				.withStyle(ChatFormatting.GOLD));
		} else if (cable.isSerial()) {
			NetworkDeviceBlockEntity dce = cable == CableType.SERIAL_DCE ? start.device() : device;
			int dcePort = cable == CableType.SERIAL_DCE ? start.port() : port;
			tell(player, Component.literal("Serial link " + a + " <-> " + b + ". DCE end: " + dce.getHostname() + " " + dce.portName(dcePort)
				+ " (set its clock rate, e.g. clock rate 64000)").withStyle(ChatFormatting.GREEN));
		} else if (cable == CableType.CONSOLE) {
			tell(player, Component.literal("Console cable " + a + " <-> " + b + ". On the PC: screen /dev/ttyS0").withStyle(ChatFormatting.GREEN));
		} else {
			int speed = Math.min(start.device().portSpeed(start.port()), device.portSpeed(port));
			tell(player, Component.literal("Connected " + a + " <-> " + b + " (" + cable.displayName + ", "
				+ NetworkDeviceBlockEntity.speedText(speed) + ")").withStyle(ChatFormatting.GREEN));
		}
	}

	private int autoPort(NetworkDeviceBlockEntity device, @Nullable Start start) {
		int preferred;
		if (start == null) {
			preferred = type != null ? device.freePort(type) : device.freePort();
		} else {
			CableType guess = type;
			if (guess == null) {
				Cables.PortKind kind = start.device().portKind(start.port());
				guess = kind == Cables.PortKind.ETHERNET ? Cables.copperFor(start.device(), device)
					: kind == Cables.PortKind.SERIAL ? CableType.SERIAL_DCE : CableType.CONSOLE;
			}
			preferred = device.freePortFor(start.device(), guess);
		}
		if (preferred >= 0 && info(device, preferred, start).usable()) return preferred;
		for (int port = 0; port < device.portCount(); port++) {
			if (Cables.takesCable(device, port) && info(device, port, start).usable()) return port;
		}
		return -1;
	}

	private static void clearStart(ItemStack stack) {
		stack.remove(ModComponents.CABLE_START);
		stack.remove(ModComponents.CABLE_START_PORT);
		stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
	}

	private static void tell(Player player, Component message) {
		player.sendOverlayMessage(message);
	}
}
