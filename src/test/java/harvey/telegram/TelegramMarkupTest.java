package harvey.telegram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import harvey.Message;

class TelegramMarkupTest {

	private final TelegramMarkup markup = new TelegramMarkup(Set.of("bal", "balance", "tip"),
			Map.of("t.123", "A <b> _c_")::get);

	private void assertHtml(String html, String text) {
		assertEquals(html, markup.toHtml(text));
	}

	@Test
	void translatesTheMarkup() {
		assertHtml("<b>5 TRT</b> &amp; <code>a_b*c</code>", "**5 TRT** & `a_b*c`");
		assertHtml("<a href=\"https://x.io/?a=1&amp;b=2\">x_y</a>", "[x_y](https://x.io/?a=1&b=2)");
		assertHtml("https://signum.network/exchanges", "<https://signum.network/exchanges>");
		assertHtml("2 ** 3 &lt; 9", "2 ** 3 < 9");
		assertHtml("<b><a href=\"https://x.io\">x</a></b>, and more", "**[x](https://x.io)**, and more");
	}

	@Test
	void writesCommandsWithASlash() {
		assertHtml("Hello! Use /bal", "Hello! Use !bal");
		assertHtml("Check your /balance or call", "Check your !balance or call");
		assertHtml("<code>/tip 10 TRT @bob</code>", "`!tip 10 TRT @bob`");
		assertHtml("wow !nothing, !tipsy", "wow !nothing, !tipsy");
	}

	@Test
	void namesUsers() {
		assertHtml("<a href=\"tg://user?id=123\">A &lt;b&gt; _c_</a>", "<@t.123>");
		assertHtml("<a href=\"tg://user?id=5\">someone</a>", "<@t.5>");
		assertHtml("a Discord user", "<@111>");
	}

	@Test
	void writesTimes() {
		assertHtml("30 April 2016", "<t:1462015105:d>");
		assertHtml("ends 30 April 2016, 11:18 UTC", "ends <t:1462015105:R>");
	}

	@Test
	void showsAllPartsOfAMessage() {
		assertEquals(List.of("<b>Title &amp; more</b>\n\ntext\n\n<b>SIGNA</b>\n<b>5</b>\n\n<i>Use /bal</i>"),
				markup.render(Message.of("Title & more", "text").withField("SIGNA", "**5**", true).withFooter("Use !bal")));
		assertEquals(List.of("hi"), markup.render(Message.text("hi")));
		assertEquals(List.of("<b>Title</b>"), markup.render(Message.of("Title", null)));
	}

	private static void assertBalanced(String html) {
		for (String tag : new String[] { "b", "code", "i" })
			assertEquals(html.split("<" + tag + ">", -1).length, html.split("</" + tag + ">", -1).length, html);
		assertTrue(html.length() <= TelegramMarkup.MAX_LENGTH, "too long: " + html.length());
	}

	@Test
	void splitsLongTexts() {
		List<String> parts = markup.render(Message.of("Title", ("**" + "x".repeat(90) + "** `y`\n").repeat(200)).withFooter("end"));
		assertTrue(parts.size() > 1);
		parts.forEach(TelegramMarkupTest::assertBalanced);
		assertEquals(200, String.join("", parts).split("<code>y</code>", -1).length - 1);
	}

	@Test
	void splitsLongLines() {
		List<String> parts = markup.render(Message.text("&".repeat(10_000)));
		parts.forEach(TelegramMarkupTest::assertBalanced);
		assertEquals("&amp;".repeat(10_000), String.join("", parts));
	}
}
