package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Properties;

import org.junit.jupiter.api.Test;

class BotAccountTest {

	@Test
	void usesTheConfiguredBotAccount() {
		Properties conf = new Properties();
		assertEquals("7", DiscordBot.getBotId(conf, () -> "7"));
		conf.setProperty("botId", "");
		assertEquals("7", DiscordBot.getBotId(conf, () -> "7"));
		conf.setProperty("botId", "5");
		assertEquals("5", DiscordBot.getBotId(conf, () -> "7"));
	}
}
