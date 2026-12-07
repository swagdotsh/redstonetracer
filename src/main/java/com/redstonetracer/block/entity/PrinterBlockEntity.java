package com.redstonetracer.block.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.redstonetracer.net.Ipv4;
import com.redstonetracer.net.Mac;
import com.redstonetracer.registry.ModBlockEntities;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class PrinterBlockEntity extends PcBlockEntity {
	public static final int MAX_JOBS = 40;
	public static final int PAGE_LINES = 14;
	public static final int PAGE_WIDTH = 19;
	public static final int MAX_PAGES = 100;

	public record PrintJob(int id, String from, String title, String body, long gameTime) {
		static final Codec<PrintJob> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("Id").forGetter(PrintJob::id),
			Codec.STRING.fieldOf("From").forGetter(PrintJob::from),
			Codec.STRING.fieldOf("Title").forGetter(PrintJob::title),
			Codec.STRING.fieldOf("Body").forGetter(PrintJob::body),
			Codec.LONG.fieldOf("Time").forGetter(PrintJob::gameTime)
		).apply(i, PrintJob::new));
	}

	private final List<PrintJob> jobs = new ArrayList<>();
	private int nextJobId = 1;
	private int pagesPrinted = 0;
	private boolean paperOutput = true;

	public PrinterBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlockEntities.PRINTER, pos, state, "printer");
	}

	public List<PrintJob> getJobs() { return jobs; }

	public int getPagesPrinted() { return pagesPrinted; }

	public boolean isPaperOutput() { return paperOutput; }

	public void setPaperOutput(boolean on) {
		paperOutput = on;
		setChanged();
	}

	public void clearQueue() {
		jobs.clear();
		setChanged();
	}

	public int print(String from, String title, String body) {
		long time = level == null ? 0 : level.getGameTime();
		PrintJob job = new PrintJob(nextJobId++, from, title.isBlank() ? "(untitled)" : title, body, time);
		jobs.add(job);
		while (jobs.size() > MAX_JOBS) jobs.removeFirst();
		pagesPrinted += Math.max(1, (int) Math.ceil(body.lines().count() / 40.0));
		if (paperOutput) dropPaper(job);
		setChanged();
		return job.id();
	}

	public String signature() {
		return getHostname() + (hasAddress() ? " (" + getIpAddress() + ")" : "");
	}

	public int printTestPage() {
		boolean link = isLinkUp(ETH0);
		List<String> page = new ArrayList<>(List.of(
			"PRINTER TEST PAGE",
			"",
			"Hostname: " + getHostname(),
			"",
			"NETWORK",
			"Address mode: " + (isDynamic() ? "DHCP" : hasAddress() ? "Static" : "none"),
			"IP address: " + (hasAddress() ? getIpAddress() : "none"),
			"Subnet mask: " + (hasAddress() ? Ipv4.format(Ipv4.maskOf(getPrefixLength())) : "none"),
			"Gateway: " + (getGateway().isEmpty() ? "none" : getGateway()),
			"DNS server: " + (getDnsServer().isEmpty() ? "none" : getDnsServer()),
			"MAC: " + Mac.linux(getMac()),
			"Link: " + (link ? "up, " + speedText(linkSpeed(ETH0)) : "down"),
			"",
			"PRINTING",
			"Raw TCP port: 9100",
			"Jobs in queue: " + jobs.size(),
			"Pages printed: " + pagesPrinted,
			"",
			"Print from a PC:",
			"lp -h " + (hasAddress() ? getIpAddress() : "<address>") + " <file>"));
		return print(signature(), "Test page", String.join("\n", page));
	}

	private void dropPaper(PrintJob job) {
		if (level == null || level.isClientSide()) return;
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		String title = job.title().length() > WrittenBookContent.TITLE_MAX_LENGTH
			? job.title().substring(0, WrittenBookContent.TITLE_MAX_LENGTH) : job.title();
		List<Filterable<Component>> pages = new ArrayList<>();
		for (String page : pages(job.body())) pages.add(Filterable.passThrough(Component.literal(page)));
		if (pages.isEmpty()) pages.add(Filterable.passThrough(Component.literal("")));
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), job.from(), 0, pages, true));
		Block.popResource(level, worldPosition.above(), book);
		level.playSound(null, worldPosition, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1.0F, 0.8F);
	}

	private static List<String> pages(String body) {
		List<String> lines = new ArrayList<>();
		for (String line : body.split("\n", -1)) {
			if (line.isEmpty()) lines.add("");
			while (!line.isEmpty()) {
				int cut = Math.min(PAGE_WIDTH, line.length());
				if (cut < line.length()) {
					int space = line.lastIndexOf(' ', cut);
					if (space > 0) cut = space + 1;
				}
				lines.add(line.substring(0, cut).stripTrailing());
				line = line.substring(cut);
			}
		}
		while (!lines.isEmpty() && lines.getLast().isEmpty()) lines.removeLast();
		List<String> pages = new ArrayList<>();
		for (int i = 0; i < lines.size() && pages.size() < MAX_PAGES; i += PAGE_LINES) {
			pages.add(String.join("\n", lines.subList(i, Math.min(lines.size(), i + PAGE_LINES))));
		}
		return pages;
	}

	@Override
	public String terminalTitle() {
		return getHostname() + " — Printer";
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		jobs.clear();
		input.read("PrintJobs", PrintJob.CODEC.listOf()).ifPresent(jobs::addAll);
		nextJobId = input.getIntOr("NextJobId", jobs.isEmpty() ? 1 : jobs.getLast().id() + 1);
		pagesPrinted = input.getIntOr("PagesPrinted", 0);
		paperOutput = input.getBooleanOr("PaperOutput", true);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("PrintJobs", PrintJob.CODEC.listOf(), List.copyOf(jobs));
		output.putInt("NextJobId", nextJobId);
		output.putInt("PagesPrinted", pagesPrinted);
		output.putBoolean("PaperOutput", paperOutput);
	}
}
