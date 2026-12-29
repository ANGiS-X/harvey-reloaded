package harvey.telegram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import harvey.Message;

class TelegramMessengerTest {

	private final FakeApi api = new FakeApi();
	private final ScheduledExecutorService sender = Executors.newSingleThreadScheduledExecutor();
	private final TelegramMessenger messenger = new TelegramMessenger(api, new TelegramMarkup(Set.of("bal"), id -> null), sender);

	@AfterEach
	void stop() {
		sender.shutdownNow();
	}

	@Test
	void writesToThePrivateChat() {
		assertTrue(messenger.send("t.123", Message.text("some_text")).join());
		assertEquals(List.of("123: some_text"), api.sent);
	}

	@Test
	void tellsIfAUserCannotBeReached() {
		api.problems.add(FakeApi.error(403, null));
		assertFalse(messenger.send("t.123", Message.text("hi")).join());
	}

	@Test
	void waitsIfTelegramAsksForIt() {
		api.problems.add(FakeApi.error(429, 1));
		long start = System.nanoTime();
		assertTrue(messenger.send("t.123", Message.text("hi")).join());
		assertTrue(System.nanoTime() - start >= 1_000_000_000L);
		assertEquals(List.of("123: hi"), api.sent);
	}

	@Test
	void doesNotHoldUpOthersWhileWaiting() {
		api.problems.add(FakeApi.error(429, 1));
		var first = messenger.send("t.1", Message.text("first"));
		assertTrue(messenger.send("t.2", Message.text("second")).join());
		assertTrue(first.join());
		assertEquals(List.of("2: second", "1: first"), api.sent);
	}

	@Test
	void sendsLongMessagesInOrderWithTheButtonAtTheEnd() {
		String text = ("a".repeat(99) + "\n").repeat(45) + "end";
		assertEquals(101, messenger.sendTo("-5", 7, Message.text(text), "Go", "x:1").join());
		assertEquals(2, api.sent.size());
		assertTrue(api.sent.get(0).startsWith("-5 >7: aaa") && !api.sent.get(0).contains("[x:1]"));
		assertTrue(api.sent.get(1).endsWith("end [x:1]"));
	}

	@Test
	void failsIfAMessageToARoomCannotBeSent() {
		api.problems.add(FakeApi.error(400, null));
		Assertions.assertThrows(CompletionException.class, () -> messenger.sendTo("-5", null, Message.text("x"), null, null).join());
	}
}
