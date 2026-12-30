package harvey.discord;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

import harvey.discord.DiscordBot.DiscordCommand;

class DiscordCommandTest {

	@Test
	void keepsNamesInTheArgumentsAndIdsInTheRawText() {
		assertEquals(new DiscordCommand(false, "tip", List.of("10", "TRT", "@Bob"), "10 TRT <@2>"),
				DiscordCommand.parse("!tip 10  TRT @Bob", "!tip 10 TRT <@2>"));
		assertEquals(new DiscordCommand(false, "bal", List.of(), ""), DiscordCommand.parse("!bal", "!bal"));
	}

	@Test
	void usesTheAccountOfTheBot() {
		assertEquals(new DiscordCommand(true, "ask", List.of("what", "now"), "what now"),
				DiscordCommand.parse("!bot !ask what now", "!bot !ask what now"));
	}

	@Test
	void ignoresEverythingElse() {
		for (String text : new String[] { "", "!", "hello !bal", "! wow", "?" })
			assertNull(DiscordCommand.parse(text, text), text);
	}
}
