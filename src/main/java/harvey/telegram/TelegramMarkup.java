package harvey.telegram;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import harvey.Message;
import harvey.MessageRouter;

/**
 * Translates a {@link Message} to the HTML of Telegram. Its own Markdown refuses messages with names
 * like some_user.
 */
class TelegramMarkup {

	static final int MAX_LENGTH = 4096;
	/** Characters of a line that always fit into a message, even if each one is written as &amp;amp; */
	private static final int MAX_PIECE = 800;

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).withZone(ZoneOffset.UTC);
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm 'UTC'", Locale.ENGLISH)
			.withZone(ZoneOffset.UTC);

	private final Pattern commands;
	private final Pattern markup;
	private final Function<String, String> names;

	/**
	 * @param commands names without prefix
	 * @param names display name for a user like t.123, null if unknown
	 */
	TelegramMarkup(Set<String> commands, Function<String, String> names) {
		this.names = names;
		String command = "(?<![\\w!])!(?=(?:" + commands.stream().sorted(Comparator.comparingInt(String::length).reversed())
				.map(Pattern::quote).collect(Collectors.joining("|")) + ")(?!\\w))";
		this.commands = Pattern.compile(command);
		markup = Pattern.compile("`(?<code>[^`]+)`"
				+ "|\\[(?<label>[^\\]]+)\\]\\((?<url>https?://[^\\s)]+)\\)"
				+ "|\\*\\*(?<bold>\\S|\\S.*?\\S)\\*\\*"
				+ "|<@!?(?<user>[\\w.]+|t\\.-\\d+)>"
				+ "|<t:(?<time>\\d{1,11}):(?<style>\\w)>"
				+ "|<(?<link>https?://[^\\s>]+)>"
				+ "|(?<command>" + command + ")");
	}

	/** @param text a single line, others are not wrong but markup must end in the line where it starts */
	String toHtml(String text) {
		StringBuilder html = new StringBuilder();
		Matcher matcher = markup.matcher(text);
		int end = 0;
		while(matcher.find()) {
			html.append(escape(text.substring(end, matcher.start()))).append(translate(matcher));
			end = matcher.end();
		}
		return html.append(escape(text.substring(end))).toString();
	}

	private String translate(Matcher found) {
		if(found.group("code") != null)
			return "<code>" + escape(commands.matcher(found.group("code")).replaceAll("/")) + "</code>";
		if(found.group("label") != null)
			return link(found.group("url"), found.group("label"));
		if(found.group("bold") != null)
			return "<b>" + toHtml(found.group("bold")) + "</b>";
		if(found.group("user") != null)
			return mention(found.group("user"));
		if(found.group("time") != null)
			return (found.group("style").equals("d") ? DAY : TIME).format(Instant.ofEpochSecond(Long.parseLong(found.group("time"))));
		if(found.group("link") != null)
			return escape(found.group("link"));
		return "/";
	}

	private String mention(String user) {
		// An anonymous admin's sender ID belongs to the group, not a Telegram user.
		if(user.startsWith(MessageRouter.TELEGRAM_PREFIX + "-"))
			return "someone";
		if(!user.startsWith(MessageRouter.TELEGRAM_PREFIX))
			return "a Discord user";
		String name = names.apply(user);
		return link("tg://user?id=" + user.substring(MessageRouter.TELEGRAM_PREFIX.length()), name == null ? "someone" : name);
	}

	private static String link(String url, String label) {
		return "<a href=\"" + escape(url).replace("\"", "&quot;") + "\">" + escape(label) + "</a>";
	}

	private static String escape(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	/** For places where Telegram shows no markup. */
	String toPlain(String text) {
		return commands.matcher(text.replace("**", "").replace("`", "")).replaceAll("/");
	}

	/** A line, or a part of one that is too long */
	private record Piece(String html, boolean isNewLine) {
	}

	/** @return HTML in parts that Telegram accepts, at least one */
	List<String> render(Message message) {
		List<Piece> pieces = new ArrayList<>();
		if(message.title() != null)
			addBlock(pieces, message.title(), "b");
		if(message.text() != null)
			addBlock(pieces, message.text(), null);
		for (Message.Field field : message.fields()) {
			addBlock(pieces, field.name(), "b");
			addLines(pieces, field.text(), null);
		}
		if(message.footer() != null)
			addBlock(pieces, message.footer(), "i");

		List<String> parts = new ArrayList<>();
		StringBuilder part = new StringBuilder();
		for (Piece piece : pieces) {
			if(part.length() + 1 + piece.html.length() > MAX_LENGTH) {
				parts.add(part.toString());
				part.setLength(0);
			}
			if(part.isEmpty() && piece.html.isBlank())
				continue;
			if(!part.isEmpty() && piece.isNewLine)
				part.append('\n');
			part.append(piece.html);
		}
		if(!part.isEmpty() || parts.isEmpty())
			parts.add(part.toString());
		return parts;
	}

	private void addBlock(List<Piece> pieces, String text, String tag) {
		if(!pieces.isEmpty())
			pieces.add(new Piece("", true));
		addLines(pieces, text, tag);
	}

	private void addLines(List<Piece> pieces, String text, String tag) {
		for (String line : text.split("\n")) {
			String html = wrap(toHtml(line), tag);
			if(html.length() < MAX_LENGTH) {
				pieces.add(new Piece(html, true));
				continue;
			}
			for (int start = 0; start < line.length(); start += MAX_PIECE)
				pieces.add(new Piece(wrap(escape(line.substring(start, Math.min(line.length(), start + MAX_PIECE))), tag), start == 0));
		}
	}

	private static String wrap(String html, String tag) {
		return tag == null || html.isEmpty() ? html : "<" + tag + ">" + html + "</" + tag + ">";
	}
}
