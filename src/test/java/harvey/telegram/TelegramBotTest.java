package harvey.telegram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Properties;

import org.junit.jupiter.api.Test;

class TelegramBotTest {

	private static TelegramBot create(String username, String token) {
		Properties conf = new Properties();
		conf.setProperty("t.username", username);
		conf.setProperty("t.token", token);
		return TelegramBot.create(conf, null);
	}

	@Test
	void isOffWithoutAToken() {
		assertNull(TelegramBot.create(new Properties(), null));
		assertNull(create("HarveyBot", " "));
		assertThrows(IllegalArgumentException.class, () -> create("", "1:a"));
	}

	@Test
	void linksToThePrivateChat() {
		TelegramBot bot = create("@HarveyBot", "1:a");
		assertEquals("@HarveyBot", bot.getInfo().botName());
		assertEquals("Please [open our private chat](https://t.me/HarveyBot?start=hi), press Start and try again.",
				bot.getInfo().privateHint());
		assertNotNull(bot.findConnectionProblem());
	}
}
