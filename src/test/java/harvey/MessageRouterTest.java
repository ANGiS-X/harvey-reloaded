package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;

class MessageRouterTest {

	private static final Message MESSAGE = Message.of("Title", "text");

	private static class Recorder implements Messenger {
		final List<String> users = new ArrayList<>();

		@Override
		public CompletableFuture<Boolean> send(String user, Message message) {
			users.add(user);
			return CompletableFuture.completedFuture(true);
		}
	}

	private final Recorder discord = new Recorder();
	private final Recorder telegram = new Recorder();

	@Test
	void sendsByThePrefixOfTheUser() {
		MessageRouter router = new MessageRouter(discord, telegram);
		assertTrue(router.send("111", MESSAGE).join());
		assertTrue(router.send("t.111", MESSAGE).join());
		assertEquals(List.of("111"), discord.users);
		assertEquals(List.of("t.111"), telegram.users);
	}

	@Test
	void answersFalseWithoutTelegram() {
		assertFalse(new MessageRouter(discord, null).send("t.1", MESSAGE).join());
		assertEquals(List.of(), discord.users);
	}

	@Test
	void neverThrows() {
		Messenger throwing = (user, message) -> {
			throw new IllegalStateException("no connection");
		};
		Messenger failing = (user, message) -> CompletableFuture.failedFuture(new IllegalStateException("refused"));
		MessageRouter router = new MessageRouter(throwing, failing);
		assertFalse(router.send("1", MESSAGE).join());
		assertFalse(router.send("t.1", MESSAGE).join());
	}

	@Test
	void copiesOfAMessageKeepTheOriginal() {
		Message message = MESSAGE.withField("a", "b", true).withFooter("end");
		assertEquals(new Message("Title", "text", List.of(new Message.Field("a", "b", true)), "end"), message);
		assertEquals(List.of(), MESSAGE.fields());
		assertTrue(Message.text("hi").isPlain());
		assertFalse(MESSAGE.isPlain());
		assertFalse(Message.text("hi").withFooter("end").isPlain());
	}
}
