package com.redstonetracer.client.screen.panel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

public final class HtmlView {
	private static final FontDescription MONO = new FontDescription.Resource(Identifier.withDefaultNamespace("uniform"));
	private static final int BASE_LINE = 9;
	private static final float PX = 9f / 16f;

	private static final class Node {
		final String tag;
		final Map<String, String> attrs = new HashMap<>();
		final List<Node> children = new ArrayList<>();
		@Nullable Node parent;
		String text = "";

		Node(String tag) { this.tag = tag; }

		boolean isText() { return tag.equals("#text"); }

		String attr(String key) { return attrs.getOrDefault(key, ""); }
	}

	private static final Set<String> VOID = Set.of("br", "hr", "img", "input", "meta", "link", "wbr", "area", "base", "col", "source");
	private static final Set<String> RAW = Set.of("script", "style", "title", "textarea");
	private static final Set<String> BLOCK = Set.of("html", "body", "div", "p", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li",
		"pre", "blockquote", "center", "table", "hr", "header", "footer", "nav", "section", "article", "main", "aside", "form",
		"figure", "figcaption", "address", "dl", "dt", "dd", "fieldset", "legend", "details", "summary", "head");
	private static final Pattern ATTR = Pattern.compile("([a-zA-Z_:][-a-zA-Z0-9_:.]*)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+)))?");
	private static final Pattern ENTITY = Pattern.compile("&(#[0-9]+|#[xX][0-9a-fA-F]+|[a-zA-Z]+);");
	private static final Map<String, String> ENTITIES = Map.ofEntries(
		Map.entry("amp", "&"), Map.entry("lt", "<"), Map.entry("gt", ">"), Map.entry("quot", "\""), Map.entry("apos", "'"),
		Map.entry("nbsp", "\u00A0"), Map.entry("copy", "©"), Map.entry("reg", "®"), Map.entry("trade", "™"), Map.entry("hellip", "…"),
		Map.entry("mdash", "—"), Map.entry("ndash", "–"), Map.entry("laquo", "«"), Map.entry("raquo", "»"), Map.entry("bull", "•"),
		Map.entry("middot", "·"), Map.entry("deg", "°"), Map.entry("times", "×"), Map.entry("rarr", "→"), Map.entry("larr", "←"),
		Map.entry("euro", "€"), Map.entry("pound", "£"), Map.entry("check", "✓"), Map.entry("hearts", "♥"), Map.entry("star", "☆"));

	private static String decode(String s) {
		if (s.indexOf('&') < 0) return s;
		Matcher m = ENTITY.matcher(s);
		StringBuilder out = new StringBuilder();
		while (m.find()) {
			String e = m.group(1);
			String rep;
			try {
				if (e.startsWith("#x") || e.startsWith("#X")) rep = new String(Character.toChars(Integer.parseInt(e.substring(2), 16)));
				else if (e.startsWith("#")) rep = new String(Character.toChars(Integer.parseInt(e.substring(1))));
				else rep = ENTITIES.getOrDefault(e.toLowerCase(Locale.ROOT), m.group());
			} catch (RuntimeException ex) {
				rep = m.group();
			}
			m.appendReplacement(out, Matcher.quoteReplacement(rep));
		}
		m.appendTail(out);
		return out.toString();
	}

	private static Node parse(String html) {
		Node root = new Node("#root");
		Node cur = root;
		int i = 0, len = html.length();
		while (i < len) {
			int lt = html.indexOf('<', i);
			if (lt < 0) lt = len;
			if (lt > i) addText(cur, html.substring(i, lt));
			if (lt >= len) break;
			if (html.startsWith("<!--", lt)) {
				int end = html.indexOf("-->", lt);
				i = end < 0 ? len : end + 3;
				continue;
			}
			int gt = html.indexOf('>', lt);
			if (gt < 0) {
				addText(cur, html.substring(lt));
				break;
			}
			String inner = html.substring(lt + 1, gt).strip();
			i = gt + 1;
			if (inner.isEmpty() || inner.startsWith("!") || inner.startsWith("?")) continue;

			if (inner.startsWith("/")) {
				String name = inner.substring(1).strip().split("\\s", 2)[0].toLowerCase(Locale.ROOT);
				for (Node n = cur; n != null && n != root; n = n.parent) {
					if (n.tag.equals(name)) {
						cur = n.parent;
						break;
					}
				}
				continue;
			}

			boolean selfClose = inner.endsWith("/");
			if (selfClose) inner = inner.substring(0, inner.length() - 1).strip();
			String[] parts = inner.split("\\s+", 2);
			String name = parts[0].toLowerCase(Locale.ROOT);
			if (!name.matches("[a-z][a-z0-9]*")) {
				addText(cur, "<" + inner + ">");
				continue;
			}
			Node el = new Node(name);
			if (parts.length > 1) {
				Matcher m = ATTR.matcher(parts[1]);
				while (m.find()) {
					String v = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4) != null ? m.group(4) : "";
					el.attrs.put(m.group(1).toLowerCase(Locale.ROOT), decode(v));
				}
			}

			if (BLOCK.contains(name) && cur.tag.equals("p")) cur = cur.parent;
			switch (name) {
				case "li" -> cur = closeOpen(cur, Set.of("li"), Set.of("ul", "ol"));
				case "tr" -> cur = closeOpen(cur, Set.of("tr", "td", "th"), Set.of("table", "tbody", "thead", "tfoot"));
				case "td", "th" -> cur = closeOpen(cur, Set.of("td", "th"), Set.of("tr", "table"));
				case "dt", "dd" -> cur = closeOpen(cur, Set.of("dt", "dd"), Set.of("dl"));
				case "option" -> cur = closeOpen(cur, Set.of("option"), Set.of("select"));
				default -> {}
			}

			el.parent = cur;
			cur.children.add(el);
			if (RAW.contains(name)) {
				int end = html.toLowerCase(Locale.ROOT).indexOf("</" + name, i);
				el.text = html.substring(i, end < 0 ? len : end);
				if (end < 0) i = len;
				else {
					int close = html.indexOf('>', end);
					i = close < 0 ? len : close + 1;
				}
				continue;
			}
			if (!VOID.contains(name) && !selfClose) cur = el;
		}
		return root;
	}

	private static Node closeOpen(Node cur, Set<String> targets, Set<String> stopAt) {
		for (Node n = cur; n != null && n.parent != null; n = n.parent) {
			if (stopAt.contains(n.tag)) return cur;
			if (targets.contains(n.tag)) return n.parent;
		}
		return cur;
	}

	private static void addText(Node parent, String raw) {
		Node t = new Node("#text");
		t.text = decode(raw);
		t.parent = parent;
		parent.children.add(t);
	}

	private static @Nullable Node find(Node n, String tag) {
		if (n.tag.equals(tag)) return n;
		for (Node c : n.children) {
			Node f = find(c, tag);
			if (f != null) return f;
		}
		return null;
	}

	private static void collectStyles(Node n, StringBuilder css) {
		if (n.tag.equals("style")) css.append(n.text).append('\n');
		for (Node c : n.children) collectStyles(c, css);
	}

	private static final class Css {
		int color = 0xFF202124;
		boolean bold, italic, underline, strike, mono, pre;
		float scale = 1f;
		int align = 0;
		String listStyle = "";
		String display = "inline";
		@Nullable Integer bg;
		int mt, mb, ml, mr, pt, pb, pl, pr;
		boolean autoMargin;
		int width = -1, widthPct = -1, maxWidth = -1;
		@Nullable Integer border;
		int borderW = 0;
		@Nullable Integer borderLeft;

		Css inherit() {
			Css c = new Css();
			c.color = color;
			c.bold = bold;
			c.italic = italic;
			c.underline = underline;
			c.strike = strike;
			c.mono = mono;
			c.pre = pre;
			c.scale = scale;
			c.align = align;
			c.listStyle = listStyle;
			return c;
		}

		boolean isBlock() { return display.equals("block") || display.equals("list-item") || display.equals("table"); }
	}

	private record Compound(@Nullable String tag, @Nullable String id, List<String> classes) {}

	private record Rule(List<Compound> chain, Map<String, String> decls, int specificity, int order) {}

	private final List<Rule> rules = new ArrayList<>();

	private static final Pattern RULE = Pattern.compile("([^{}]+)\\{([^{}]*)}");
	private static final Pattern COMPOUND = Pattern.compile("^([a-zA-Z0-9*]+)?((?:[.#][-_a-zA-Z0-9]+)*)$");

	private void parseStylesheet(String css) {
		css = css.replaceAll("(?s)/\\*.*?\\*/", "");
		Matcher m = RULE.matcher(css);
		int order = 0;
		while (m.find()) {
			Map<String, String> decls = parseDecls(m.group(2));
			for (String selector : m.group(1).split(",")) {
				String sel = selector.strip();
				if (sel.isEmpty() || sel.startsWith("@")) continue;
				List<Compound> chain = new ArrayList<>();
				int spec = 0;
				boolean ok = true;
				for (String part : sel.replace(">", " ").replace("+", " ").replace("~", " ").strip().split("\\s+")) {
					String p = part;
					int colon = p.indexOf(':');
					if (colon >= 0) {
						String pseudo = p.substring(colon + 1);
						if (!pseudo.equals("link") && !pseudo.equals("visited")) {
							ok = false;
							break;
						}
						p = p.substring(0, colon);
					}
					Matcher cm = COMPOUND.matcher(p);
					if (!cm.matches()) {
						ok = false;
						break;
					}
					String tag = cm.group(1) == null || cm.group(1).equals("*") ? null : cm.group(1).toLowerCase(Locale.ROOT);
					String id = null;
					List<String> classes = new ArrayList<>();
					Matcher pm = Pattern.compile("([.#])([-_a-zA-Z0-9]+)").matcher(cm.group(2));
					while (pm.find()) {
						if (pm.group(1).equals("#")) id = pm.group(2);
						else classes.add(pm.group(2));
					}
					spec += (id != null ? 100 : 0) + classes.size() * 10 + (tag != null ? 1 : 0);
					chain.add(new Compound(tag, id, classes));
				}
				if (ok && !chain.isEmpty()) rules.add(new Rule(chain, decls, spec, order++));
			}
		}
		rules.sort(Comparator.comparingInt(Rule::specificity).thenComparingInt(Rule::order));
	}

	private static Map<String, String> parseDecls(String text) {
		Map<String, String> out = new java.util.LinkedHashMap<>();
		for (String decl : text.split(";")) {
			int colon = decl.indexOf(':');
			if (colon < 0) continue;
			out.put(decl.substring(0, colon).strip().toLowerCase(Locale.ROOT),
				decl.substring(colon + 1).replace("!important", "").strip());
		}
		return out;
	}

	private static boolean matches(Node n, Compound c) {
		if (c.tag() != null && !c.tag().equals(n.tag)) return false;
		if (c.id() != null && !c.id().equals(n.attr("id"))) return false;
		if (!c.classes().isEmpty()) {
			List<String> have = List.of(n.attr("class").strip().split("\\s+"));
			for (String cls : c.classes()) if (!have.contains(cls)) return false;
		}
		return true;
	}

	private static boolean matches(Node n, List<Compound> chain) {
		if (!matches(n, chain.getLast())) return false;
		Node anc = n.parent;
		for (int i = chain.size() - 2; i >= 0; i--) {
			while (anc != null && !matches(anc, chain.get(i))) anc = anc.parent;
			if (anc == null) return false;
			anc = anc.parent;
		}
		return true;
	}

	private Css compute(Node n, Css parent) {
		Css c = parent.inherit();
		String t = n.tag;
		if (BLOCK.contains(t)) c.display = "block";
		switch (t) {
			case "head", "script", "style", "title", "meta", "link" -> c.display = "none";
			case "body" -> c.mt = c.mb = c.ml = c.mr = 6;
			case "p", "dl" -> c.mt = c.mb = 5;
			case "h1" -> heading(c, 2f);
			case "h2" -> heading(c, 1.5f);
			case "h3" -> heading(c, 1.25f);
			case "h4" -> heading(c, 1f);
			case "h5" -> heading(c, 0.85f);
			case "h6" -> heading(c, 0.75f);
			case "ul", "ol" -> {
				c.mt = c.mb = 4;
				c.pl = 14;
				c.listStyle = t.equals("ol") ? "decimal" : parent.listStyle.equals("disc") ? "circle" : "disc";
			}
			case "li" -> c.display = "list-item";
			case "pre" -> {
				c.mono = true;
				c.pre = true;
				c.mt = c.mb = 4;
			}
			case "code", "kbd", "samp", "tt" -> c.mono = true;
			case "blockquote" -> {
				c.mt = c.mb = 4;
				c.ml = 10;
				c.pl = 6;
				c.borderLeft = 0xFFC0C0C0;
			}
			case "center" -> c.align = 1;
			case "a" -> {
				if (n.attrs.containsKey("href")) {
					c.color = 0xFF1A0DAB;
					c.underline = true;
				}
			}
			case "b", "strong", "th", "dt" -> c.bold = true;
			case "i", "em", "cite", "var", "address", "dfn" -> c.italic = true;
			case "u", "ins" -> c.underline = true;
			case "s", "strike", "del" -> c.strike = true;
			case "small" -> c.scale = parent.scale * 0.85f;
			case "big" -> c.scale = parent.scale * 1.2f;
			case "mark" -> c.bg = 0xFFFFF176;
			case "dd" -> c.ml = 20;
			case "table" -> {
				c.display = "table";
				c.mt = c.mb = 4;
			}
			case "figure" -> c.mt = c.mb = 6;
			default -> {}
		}
		if (t.equals("th")) c.align = 1;

		if (n.attrs.containsKey("bgcolor")) c.bg = parseColor(n.attr("bgcolor"));
		if (t.equals("font")) {
			Integer col = parseColor(n.attr("color"));
			if (col != null) c.color = col;
			String size = n.attr("size");
			if (size.matches("[1-7]")) c.scale = new float[] {0.65f, 0.8f, 1f, 1.15f, 1.5f, 2f, 3f}[Integer.parseInt(size) - 1];
		}
		if (n.attrs.containsKey("align")) applyDecl(c, parent, "text-align", n.attr("align"));
		if (n.attrs.containsKey("width") && c.isBlock()) applyDecl(c, parent, "width", n.attr("width").matches("\\d+") ? n.attr("width") + "px" : n.attr("width"));

		for (Rule r : rules) if (matches(n, r.chain())) r.decls().forEach((k, v) -> applyDecl(c, parent, k, v));
		if (n.attrs.containsKey("style")) parseDecls(n.attr("style")).forEach((k, v) -> applyDecl(c, parent, k, v));
		c.scale = Math.max(0.5f, Math.min(3f, c.scale));
		return c;
	}

	private static void heading(Css c, float scale) {
		c.display = "block";
		c.bold = true;
		c.scale = scale;
		c.mt = c.mb = Math.round(5 * scale);
	}

	private static final Map<String, Integer> NAMED = Map.ofEntries(
		Map.entry("black", 0x000000), Map.entry("white", 0xFFFFFF), Map.entry("red", 0xFF0000), Map.entry("green", 0x008000),
		Map.entry("blue", 0x0000FF), Map.entry("yellow", 0xFFFF00), Map.entry("orange", 0xFFA500), Map.entry("purple", 0x800080),
		Map.entry("gray", 0x808080), Map.entry("grey", 0x808080), Map.entry("silver", 0xC0C0C0), Map.entry("maroon", 0x800000),
		Map.entry("navy", 0x000080), Map.entry("teal", 0x008080), Map.entry("lime", 0x00FF00), Map.entry("aqua", 0x00FFFF),
		Map.entry("cyan", 0x00FFFF), Map.entry("fuchsia", 0xFF00FF), Map.entry("magenta", 0xFF00FF), Map.entry("olive", 0x808000),
		Map.entry("pink", 0xFFC0CB), Map.entry("brown", 0xA52A2A), Map.entry("gold", 0xFFD700), Map.entry("lightgray", 0xD3D3D3),
		Map.entry("lightgrey", 0xD3D3D3), Map.entry("darkgray", 0xA9A9A9), Map.entry("lightblue", 0xADD8E6), Map.entry("skyblue", 0x87CEEB),
		Map.entry("darkblue", 0x00008B), Map.entry("darkgreen", 0x006400), Map.entry("darkred", 0x8B0000), Map.entry("lightgreen", 0x90EE90),
		Map.entry("whitesmoke", 0xF5F5F5), Map.entry("beige", 0xF5F5DC), Map.entry("crimson", 0xDC143C), Map.entry("tomato", 0xFF6347),
		Map.entry("coral", 0xFF7F50), Map.entry("indigo", 0x4B0082), Map.entry("violet", 0xEE82EE), Map.entry("salmon", 0xFA8072),
		Map.entry("tan", 0xD2B48C), Map.entry("khaki", 0xF0E68C), Map.entry("steelblue", 0x4682B4), Map.entry("slategray", 0x708090),
		Map.entry("dodgerblue", 0x1E90FF), Map.entry("royalblue", 0x4169E1), Map.entry("forestgreen", 0x228B22), Map.entry("seagreen", 0x2E8B57));

	private static @Nullable Integer parseColor(String raw) {
		String v = raw.strip().toLowerCase(Locale.ROOT);
		try {
			if (v.matches("#[0-9a-f]{3}")) {
				int r = Character.digit(v.charAt(1), 16), g = Character.digit(v.charAt(2), 16), b = Character.digit(v.charAt(3), 16);
				return 0xFF000000 | (r * 17) << 16 | (g * 17) << 8 | b * 17;
			}
			if (v.matches("#[0-9a-f]{6}")) return 0xFF000000 | Integer.parseInt(v.substring(1), 16);
			if (v.matches("[0-9a-f]{6}")) return 0xFF000000 | Integer.parseInt(v, 16);
			Matcher m = Pattern.compile("rgba?\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+).*\\)").matcher(v);
			if (m.matches()) {
				return 0xFF000000 | Math.min(255, Integer.parseInt(m.group(1))) << 16 | Math.min(255, Integer.parseInt(m.group(2))) << 8
					| Math.min(255, Integer.parseInt(m.group(3)));
			}
		} catch (RuntimeException e) {
			return null;
		}
		Integer named = NAMED.get(v);
		return named == null ? null : 0xFF000000 | named;
	}

	private static @Nullable Integer length(String raw, float scale) {
		String v = raw.strip().toLowerCase(Locale.ROOT);
		try {
			if (v.equals("0")) return 0;
			if (v.endsWith("px")) return Math.round(Float.parseFloat(v.substring(0, v.length() - 2)) * PX);
			if (v.endsWith("rem")) return Math.round(Float.parseFloat(v.substring(0, v.length() - 3)) * BASE_LINE);
			if (v.endsWith("em")) return Math.round(Float.parseFloat(v.substring(0, v.length() - 2)) * BASE_LINE * scale);
			if (v.endsWith("pt")) return Math.round(Float.parseFloat(v.substring(0, v.length() - 2)) * 4f / 3f * PX);
			if (v.matches("\\d+(\\.\\d+)?")) return Math.round(Float.parseFloat(v) * PX);
		} catch (NumberFormatException e) {
			return null;
		}
		return null;
	}

	private static String[] box(String v) {
		String[] p = v.strip().split("\\s+");
		return switch (p.length) {
			case 1 -> new String[] {p[0], p[0], p[0], p[0]};
			case 2 -> new String[] {p[0], p[1], p[0], p[1]};
			case 3 -> new String[] {p[0], p[1], p[2], p[1]};
			default -> new String[] {p[0], p[1], p[2], p[3]};
		};
	}

	private static int len(String v, float scale) {
		Integer l = length(v, scale);
		return l == null ? 0 : Math.max(0, l);
	}

	private static void applyDecl(Css c, Css parent, String prop, String value) {
		String v = value.toLowerCase(Locale.ROOT).strip();
		switch (prop) {
			case "color" -> {
				Integer col = parseColor(v);
				if (col != null) c.color = col;
			}
			case "background", "background-color" -> {
				if (v.equals("none") || v.equals("transparent")) {
					c.bg = null;
					return;
				}
				for (String token : v.split("\\s+(?![^(]*\\))")) {
					Integer col = parseColor(token);
					if (col != null) {
						c.bg = col;
						return;
					}
				}
			}
			case "font-weight" -> c.bold = v.equals("bold") || v.equals("bolder") || v.matches("[6-9]00");
			case "font-style" -> c.italic = v.equals("italic") || v.equals("oblique");
			case "text-decoration", "text-decoration-line" -> {
				c.underline = v.contains("underline");
				c.strike = v.contains("line-through");
			}
			case "text-align" -> c.align = v.equals("center") ? 1 : v.equals("right") ? 2 : 0;
			case "font-size" -> {
				switch (v) {
					case "xx-small" -> c.scale = 0.6f;
					case "x-small" -> c.scale = 0.7f;
					case "small" -> c.scale = 0.85f;
					case "medium" -> c.scale = 1f;
					case "large" -> c.scale = 1.2f;
					case "x-large" -> c.scale = 1.5f;
					case "xx-large" -> c.scale = 2f;
					case "smaller" -> c.scale = parent.scale * 0.85f;
					case "larger" -> c.scale = parent.scale * 1.2f;
					default -> {
						try {
							if (v.endsWith("px")) c.scale = Float.parseFloat(v.substring(0, v.length() - 2)) / 16f;
							else if (v.endsWith("rem")) c.scale = Float.parseFloat(v.substring(0, v.length() - 3));
							else if (v.endsWith("em")) c.scale = parent.scale * Float.parseFloat(v.substring(0, v.length() - 2));
							else if (v.endsWith("%")) c.scale = parent.scale * Float.parseFloat(v.substring(0, v.length() - 1)) / 100f;
							else if (v.endsWith("pt")) c.scale = Float.parseFloat(v.substring(0, v.length() - 2)) / 12f;
						} catch (NumberFormatException ignored) {
						}
					}
				}
			}
			case "font-family" -> c.mono = v.contains("mono") || v.contains("courier") || v.contains("consolas");
			case "font" -> {
				if (v.contains("bold")) c.bold = true;
				if (v.contains("italic")) c.italic = true;
				if (v.contains("monospace")) c.mono = true;
			}
			case "white-space" -> c.pre = v.startsWith("pre");
			case "display" -> {
				switch (v) {
					case "none" -> c.display = "none";
					case "block", "flex", "grid", "flow-root" -> c.display = "block";
					case "list-item" -> c.display = "list-item";
					case "table" -> c.display = "table";
					default -> c.display = "inline";
				}
			}
			case "list-style", "list-style-type" -> {
				for (String s : new String[] {"none", "decimal", "disc", "circle", "square"}) if (v.contains(s)) c.listStyle = s;
			}
			case "margin" -> {
				String[] b = box(v);
				c.mt = len(b[0], c.scale);
				c.mr = len(b[1], c.scale);
				c.mb = len(b[2], c.scale);
				c.ml = len(b[3], c.scale);
				c.autoMargin = b[1].equals("auto") || b[3].equals("auto");
			}
			case "margin-top" -> c.mt = len(v, c.scale);
			case "margin-bottom" -> c.mb = len(v, c.scale);
			case "margin-left" -> {
				c.ml = len(v, c.scale);
				if (v.equals("auto")) c.autoMargin = true;
			}
			case "margin-right" -> c.mr = len(v, c.scale);
			case "padding" -> {
				String[] b = box(v);
				c.pt = len(b[0], c.scale);
				c.pr = len(b[1], c.scale);
				c.pb = len(b[2], c.scale);
				c.pl = len(b[3], c.scale);
			}
			case "padding-top" -> c.pt = len(v, c.scale);
			case "padding-bottom" -> c.pb = len(v, c.scale);
			case "padding-left" -> c.pl = len(v, c.scale);
			case "padding-right" -> c.pr = len(v, c.scale);
			case "border" -> {
				if (v.equals("none") || v.equals("0")) {
					c.border = null;
					c.borderW = 0;
					return;
				}
				c.borderW = 1;
				c.border = 0xFF000000;
				for (String token : v.split("\\s+(?![^(]*\\))")) {
					Integer col = parseColor(token);
					if (col != null) c.border = col;
					else if (length(token, c.scale) != null) c.borderW = Math.max(1, Math.min(4, length(token, c.scale)));
				}
			}
			case "border-color" -> {
				Integer col = parseColor(v);
				if (col != null) {
					c.border = col;
					if (c.borderW == 0) c.borderW = 1;
				}
			}
			case "border-left" -> {
				c.borderLeft = 0xFF000000;
				for (String token : v.split("\\s+")) {
					Integer col = parseColor(token);
					if (col != null) c.borderLeft = col;
				}
				if (c.pl == 0) c.pl = 4;
			}
			case "width" -> {
				if (v.endsWith("%")) {
					try {
						c.widthPct = Math.round(Float.parseFloat(v.substring(0, v.length() - 1)));
					} catch (NumberFormatException ignored) {
					}
				} else {
					Integer l = length(v, c.scale);
					if (l != null) c.width = l;
				}
			}
			case "max-width" -> {
				Integer l = length(v, c.scale);
				if (l != null) c.maxWidth = l;
			}
			default -> {}
		}
	}

	private static final class RectOp {
		int x, y, w, h, color;

		RectOp(int x, int y, int w, int h, int color) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.color = color;
		}
	}

	private record TextOp(Component text, float x, float y, float scale) {}

	private record LinkArea(int x, int y, int w, int h, String href) {}

	private sealed interface Atom permits Word, Break, InlineBox {}

	private record Word(String text, Css css, @Nullable String href) implements Atom {}

	private record Break() implements Atom {}

	private record InlineBox(int w, int h, String label, int fill, int border, int textColor, @Nullable String href) implements Atom {}

	private Node root = new Node("#root");
	private String title = "";
	private int pageBg = 0xFFFFFFFF;
	private final List<Object> ops = new ArrayList<>();
	private final List<LinkArea> links = new ArrayList<>();
	private int laidOutWidth = -1;
	private int contentHeight = 0;
	private int lastMarginBottom = 0;
	private boolean trailingSpace = true;
	private int scroll = 0;
	private Font font;

	public String title() { return title; }

	public void setHtml(String html) {
		rules.clear();
		root = parse(html);
		Node t = find(root, "title");
		title = t == null ? "" : decode(t.text).replaceAll("\\s+", " ").strip();
		StringBuilder css = new StringBuilder();
		collectStyles(root, css);
		parseStylesheet(css.toString());
		laidOutWidth = -1;
		scroll = 0;
	}

	private void layout(Font font, int width) {
		this.font = font;
		ops.clear();
		links.clear();
		lastMarginBottom = 0;
		Css base = new Css();
		base.display = "block";

		pageBg = 0xFFFFFFFF;
		Node html = find(root, "html");
		Node body = find(root, "body");
		Css htmlCss = html != null ? compute(html, base) : base;
		if (htmlCss.bg != null) pageBg = htmlCss.bg;
		if (body != null) {
			Css bodyCss = compute(body, htmlCss);
			if (bodyCss.bg != null) pageBg = bodyCss.bg;
		}

		boolean hasBody = body != null;
		int y = layoutContents(root, base, 0, 0, width, !hasBody);
		contentHeight = y;
		laidOutWidth = width;
	}

	private int layoutContents(Node n, Css c, int x, int y, int w, boolean implicitBody) {
		if (implicitBody) {
			x += 6;
			w -= 12;
			y += 6;
		}
		List<Atom> run = new ArrayList<>();
		int ly = y;
		int listIndex = 0;
		trailingSpace = true;
		for (Node child : n.children) {
			if (child.isText()) {
				addWords(child.text, c, null, run);
				continue;
			}
			Css cc = compute(child, c);
			if (cc.display.equals("none")) continue;
			if (cc.isBlock()) {
				if (!run.isEmpty()) {
					ly = layoutInline(run, x, ly, w, c.align);
					run.clear();
				}
				if (cc.display.equals("list-item")) listIndex++;
				ly = layoutBlock(child, cc, x, ly, w, listIndex);
				trailingSpace = true;
			} else {
				collectInline(child, cc, null, run);
			}
		}
		if (!run.isEmpty()) ly = layoutInline(run, x, ly, w, c.align);
		if (implicitBody) ly += 6;
		return ly;
	}

	private int layoutBlock(Node n, Css c, int x, int y, int w, int listIndex) {
		int top = y + Math.max(0, c.mt - lastMarginBottom);
		int avail = w - c.ml - c.mr;
		int bw = avail;
		if (c.width > 0) bw = Math.min(c.width, avail);
		if (c.widthPct > 0) bw = Math.min(avail, w * c.widthPct / 100);
		if (c.maxWidth > 0) bw = Math.min(bw, c.maxWidth);
		int bx = x + c.ml;
		if (c.autoMargin && bw < avail) bx = x + (w - bw) / 2;

		RectOp bgRect = null;
		if (c.bg != null) {
			bgRect = new RectOp(bx, top, bw, 0, c.bg);
			ops.add(bgRect);
		}
		int bt = c.border != null ? c.borderW : 0;
		int ix = bx + bt + c.pl;
		int iw = Math.max(10, bw - bt * 2 - c.pl - c.pr);
		int ly = top + bt + c.pt;
		lastMarginBottom = 0;

		if (n.tag.equals("hr")) {
			ops.add(new RectOp(bx, ly + 3, bw, 1, c.border != null ? c.border : 0xFFB8B8B8));
			ly += 7;
		} else if (c.display.equals("table")) {
			ly = layoutTable(n, c, ix, ly, iw);
		} else {
			if (c.display.equals("list-item") && !c.listStyle.equals("none")) {
				String marker = switch (c.listStyle) {
					case "decimal" -> listIndex + ".";
					case "circle" -> "◦";
					case "square" -> "▪";
					default -> "•";
				};
				Component m = styled(marker, c);
				float mw = font.width(m) * c.scale;
				ops.add(new TextOp(m, ix - mw - 3, ly + 1, c.scale));
			}
			ly = layoutContents(n, c, ix, ly, iw, false);
		}
		int bottom = ly + c.pb + bt;
		if (bgRect != null) bgRect.h = bottom - top;
		if (bt > 0) {
			int col = c.border;
			ops.add(new RectOp(bx, top, bw, bt, col));
			ops.add(new RectOp(bx, bottom - bt, bw, bt, col));
			ops.add(new RectOp(bx, top, bt, bottom - top, col));
			ops.add(new RectOp(bx + bw - bt, top, bt, bottom - top, col));
		}
		if (c.borderLeft != null) ops.add(new RectOp(bx, top, 2, bottom - top, c.borderLeft));
		lastMarginBottom = c.mb;
		return bottom + c.mb;
	}

	private int layoutTable(Node table, Css c, int x, int y, int w) {
		List<Node> rows = new ArrayList<>();
		for (Node child : table.children) {
			if (child.tag.equals("tr")) rows.add(child);
			else if (child.tag.equals("thead") || child.tag.equals("tbody") || child.tag.equals("tfoot")) {
				for (Node r : child.children) if (r.tag.equals("tr")) rows.add(r);
			} else if (child.tag.equals("caption")) {
				Css cc = compute(child, c);
				cc.align = 1;
				y = layoutContents(child, cc, x, y, w, false) + 2;
			}
		}
		int cols = 1;
		for (Node r : rows) cols = Math.max(cols, (int) r.children.stream().filter(n -> n.tag.equals("td") || n.tag.equals("th")).count());
		boolean borders = table.attr("border").matches("[1-9]\\d*") || c.border != null;
		int borderColor = c.border != null ? c.border : 0xFF9A9A9A;
		int pad = table.attrs.containsKey("cellpadding") ? Math.round(len(table.attr("cellpadding") + "px", 1) + 0f) : 2;
		int colW = w / cols;

		int ly = y;
		for (Node row : rows) {
			Css rowCss = compute(row, c);
			RectOp rowBg = rowCss.bg != null ? new RectOp(x, ly, colW * cols, 0, rowCss.bg) : null;
			if (rowBg != null) ops.add(rowBg);
			int rowH = font.lineHeight + pad * 2;
			int col = 0;
			List<RectOp> cellBgs = new ArrayList<>();
			for (Node cell : row.children) {
				if (!(cell.tag.equals("td") || cell.tag.equals("th"))) continue;
				Css cellCss = compute(cell, rowCss);
				int cx = x + col * colW;
				RectOp bg = null;
				if (cellCss.bg != null) {
					bg = new RectOp(cx, ly, colW, 0, cellCss.bg);
					ops.add(bg);
					cellBgs.add(bg);
				}
				int cp = Math.max(pad, cellCss.pt);
				lastMarginBottom = 0;
				int bottom = layoutContents(cell, cellCss, cx + Math.max(pad, cellCss.pl) + 1, ly + cp + 1, colW - Math.max(pad, cellCss.pl) * 2 - 2, false) + cp + 1;
				rowH = Math.max(rowH, bottom - ly);
				col++;
			}
			for (RectOp bg : cellBgs) bg.h = rowH;
			if (rowBg != null) rowBg.h = rowH;
			if (borders) {
				for (int i = 0; i < cols; i++) {
					int cx = x + i * colW;
					ops.add(new RectOp(cx, ly, colW, 1, borderColor));
					ops.add(new RectOp(cx, ly + rowH, colW + 1, 1, borderColor));
					ops.add(new RectOp(cx, ly, 1, rowH, borderColor));
					ops.add(new RectOp(cx + colW, ly, 1, rowH, borderColor));
				}
			}
			ly += rowH;
		}
		lastMarginBottom = 0;
		return ly + (borders ? 1 : 0);
	}

	private void collectInline(Node n, Css c, @Nullable String href, List<Atom> run) {
		if (n.tag.equals("a") && n.attrs.containsKey("href")) href = n.attr("href");
		switch (n.tag) {
			case "br" -> {
				run.add(new Break());
				trailingSpace = true;
				return;
			}
			case "img" -> {
				int iw = n.attrs.containsKey("width") ? len(n.attr("width") + "px", 1) : 48;
				int ih = n.attrs.containsKey("height") ? len(n.attr("height") + "px", 1) : 30;
				String alt = n.attr("alt").isEmpty() ? "image" : n.attr("alt");
				run.add(new InlineBox(Math.max(12, iw), Math.max(10, ih), "▣ " + alt, 0xFFE8EAED, 0xFFB0B4BA, 0xFF5F6368, href));
				trailingSpace = false;
				return;
			}
			case "input" -> {
				String type = n.attr("type").toLowerCase(Locale.ROOT);
				if (type.equals("hidden")) return;
				boolean isButton = type.equals("submit") || type.equals("button") || type.equals("reset");
				String label = isButton ? (n.attr("value").isEmpty() ? "Submit" : n.attr("value"))
					: type.equals("checkbox") || type.equals("radio") ? (n.attrs.containsKey("checked") ? "☑" : "☐")
					: n.attr("value").isEmpty() ? n.attr("placeholder") : n.attr("value");
				int bw = isButton || type.equals("checkbox") || type.equals("radio") ? font.width(label) + 10 : 90;
				run.add(isButton ? new InlineBox(bw, 13, label, 0xFFE8E8E8, 0xFF8A8A8A, 0xFF202020, href)
					: new InlineBox(bw, 13, label, 0xFFFFFFFF, 0xFF8A8A8A, 0xFF707070, href));
				trailingSpace = false;
				return;
			}
			case "button", "select", "textarea" -> {
				String label = n.tag.equals("textarea") ? n.text.strip() : textOf(n).strip();
				if (n.tag.equals("select")) label = label.split("\\s{2,}|\n")[0] + " ▾";
				boolean area = n.tag.equals("textarea");
				run.add(new InlineBox(area ? 140 : font.width(label) + 10, area ? 30 : 13, label,
					n.tag.equals("button") ? 0xFFE8E8E8 : 0xFFFFFFFF, 0xFF8A8A8A, 0xFF202020, href));
				trailingSpace = false;
				return;
			}
			default -> {}
		}
		for (Node child : n.children) {
			if (child.isText()) {
				addWords(child.text, c, href, run);
				continue;
			}
			Css cc = compute(child, c);
			if (cc.display.equals("none")) continue;
			if (cc.isBlock()) {
				run.add(new Break());
				trailingSpace = true;
				collectInline(child, cc, href, run);
				run.add(new Break());
				trailingSpace = true;
			} else {
				collectInline(child, cc, href, run);
			}
		}
	}

	private static String textOf(Node n) {
		if (n.isText()) return n.text;
		StringBuilder sb = new StringBuilder();
		for (Node c : n.children) sb.append(textOf(c)).append(' ');
		return sb.toString();
	}

	private void addWords(String text, Css c, @Nullable String href, List<Atom> run) {
		if (c.pre) {
			String[] lines = text.replace("\t", "    ").split("\n", -1);
			for (int i = 0; i < lines.length; i++) {
				if (i > 0) run.add(new Break());
				if (!lines[i].isEmpty()) run.add(new Word(lines[i], c, href));
			}
			trailingSpace = false;
			return;
		}
		String collapsed = text.replaceAll("[ \\t\\r\\n\\f]+", " ");
		if (collapsed.isEmpty()) return;
		if (trailingSpace && collapsed.startsWith(" ")) collapsed = collapsed.substring(1);
		if (collapsed.isEmpty()) return;
		for (String word : collapsed.split("(?<= )")) run.add(new Word(word, c, href));
		trailingSpace = collapsed.endsWith(" ");
	}

	private static Component styled(String text, Css c) {
		Style s = Style.EMPTY.withColor(c.color & 0xFFFFFF).withBold(c.bold).withItalic(c.italic)
			.withUnderlined(c.underline).withStrikethrough(c.strike);
		if (c.mono) s = s.withFont(MONO);
		return Component.literal(text.replace('\u00A0', ' ')).withStyle(s);
	}

	private record Placed(Atom atom, Component text, int width, int height) {}

	private int layoutInline(List<Atom> run, int x, int y, int w, int align) {
		List<List<Placed>> lines = new ArrayList<>();
		List<Placed> line = new ArrayList<>();
		int cx = 0;
		for (Atom a : run) {
			switch (a) {
				case Break b -> {
					lines.add(line);
					line = new ArrayList<>();
					cx = 0;
				}
				case Word word -> {
					if (line.isEmpty() && word.text().isBlank() && !word.css().pre) continue;
					Component comp = styled(word.text(), word.css());
					int pw = Math.round(font.width(comp) * word.css().scale);
					int ph = Math.round(font.lineHeight * word.css().scale);
					if (!word.css().pre && cx + pw > w && !line.isEmpty()) {
						lines.add(line);
						line = new ArrayList<>();
						cx = 0;
						if (word.text().isBlank()) continue;
					}
					line.add(new Placed(word, comp, pw, ph));
					cx += pw;
				}
				case InlineBox box -> {
					int bw = Math.min(box.w(), w);
					if (cx + bw > w && !line.isEmpty()) {
						lines.add(line);
						line = new ArrayList<>();
						cx = 0;
					}
					line.add(new Placed(box, Component.empty(), bw + 2, box.h()));
					cx += bw + 2;
				}
			}
		}
		if (!line.isEmpty()) lines.add(line);

		int ly = y;
		for (List<Placed> l : lines) {
			int lineW = 0, lineH = font.lineHeight;
			for (Placed p : l) {
				lineW += p.width();
				lineH = Math.max(lineH, p.height());
			}
			if (!l.isEmpty() && l.getLast().atom() instanceof Word lw && lw.text().endsWith(" ")) {
				lineW -= Math.round(font.width(" ") * lw.css().scale);
			}
			lineH += 2;
			int px = x + (align == 1 ? (w - lineW) / 2 : align == 2 ? w - lineW : 0);
			for (Placed p : l) {
				int py = ly + lineH - 1 - p.height();
				switch (p.atom()) {
					case Word word -> {
						if (word.css().bg != null) ops.add(new RectOp(px, py - 1, p.width(), p.height() + 1, word.css().bg));
						ops.add(new TextOp(p.text(), px, py, word.css().scale));
						if (word.href() != null) links.add(new LinkArea(px, py - 1, p.width(), p.height() + 1, word.href()));
					}
					case InlineBox box -> {
						int bw = p.width() - 2;
						ops.add(new RectOp(px, py, bw, box.h(), box.border()));
						ops.add(new RectOp(px + 1, py + 1, bw - 2, box.h() - 2, box.fill()));
						String label = box.label();
						if (font.width(label) > bw - 6) label = font.plainSubstrByWidth(label, Math.max(0, bw - 6));
						ops.add(new TextOp(Component.literal(label).withColor(box.textColor() & 0xFFFFFF), px + 3, py + (box.h() - font.lineHeight) / 2f + 1, 1f));
						if (box.href() != null) links.add(new LinkArea(px, py, bw, box.h(), box.href()));
					}
					case Break b -> {}
				}
				px += p.width();
			}
			ly += lineH;
		}
		lastMarginBottom = 0;
		trailingSpace = true;
		return ly;
	}

	private int viewX, viewY, viewW, viewH;

	public void render(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
		viewX = x + 1;
		viewY = y + 1;
		viewW = w - 2;
		viewH = h - 2;
		int contentW = viewW - 4;
		if (laidOutWidth != contentW) layout(font, contentW);
		scroll = Math.max(0, Math.min(scroll, contentHeight - viewH));

		g.fill(x, y, x + w, y + h, 0xFF8A8F96);
		g.fill(viewX, viewY, viewX + viewW, viewY + viewH, pageBg);
		g.enableScissor(viewX, viewY, viewX + viewW, viewY + viewH);
		int ox = viewX, oy = viewY - scroll;
		for (Object op : ops) {
			if (op instanceof RectOp r) {
				if (oy + r.y + r.h < viewY || oy + r.y > viewY + viewH) continue;
				g.fill(ox + r.x, oy + r.y, ox + r.x + r.w, oy + r.y + r.h, r.color);
			} else if (op instanceof TextOp t) {
				if (oy + t.y() + font.lineHeight * t.scale() < viewY || oy + t.y() > viewY + viewH) continue;
				if (t.scale() == 1f) {
					g.text(font, t.text(), Math.round(ox + t.x()), Math.round(oy + t.y()), 0xFFFFFFFF, false);
				} else {
					g.pose().pushMatrix();
					g.pose().translate(ox + t.x(), oy + t.y());
					g.pose().scale(t.scale(), t.scale());
					g.text(font, t.text(), 0, 0, 0xFFFFFFFF, false);
					g.pose().popMatrix();
				}
			}
		}
		LinkArea hover = linkAreaAt(mouseX, mouseY);
		if (hover != null) {
			for (LinkArea l : links) {
				if (l.href().equals(hover.href())) g.fill(ox + l.x(), oy + l.y(), ox + l.x() + l.w(), oy + l.y() + l.h(), 0x301A0DAB);
			}
		}
		g.disableScissor();

		if (contentHeight > viewH) {
			int barH = Math.max(10, viewH * viewH / contentHeight);
			int barY = viewY + (viewH - barH) * scroll / Math.max(1, contentHeight - viewH);
			g.fill(viewX + viewW - 3, barY, viewX + viewW - 1, barY + barH, 0x80606060);
		}
	}

	private @Nullable LinkArea linkAreaAt(double mx, double my) {
		if (mx < viewX || mx >= viewX + viewW || my < viewY || my >= viewY + viewH) return null;
		double dx = mx - viewX, dy = my - viewY + scroll;
		for (LinkArea l : links) {
			if (dx >= l.x() && dx < l.x() + l.w() && dy >= l.y() && dy < l.y() + l.h()) return l;
		}
		return null;
	}

	public @Nullable String linkAt(double mx, double my) {
		LinkArea l = linkAreaAt(mx, my);
		return l == null ? null : l.href();
	}

	public boolean scroll(double mx, double my, double amount) {
		if (mx < viewX || mx >= viewX + viewW || my < viewY || my >= viewY + viewH) return false;
		scroll = Math.max(0, scroll - (int) Math.signum(amount) * 18);
		return true;
	}
}
