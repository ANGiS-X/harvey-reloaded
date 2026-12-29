package harvey.telegram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import harvey.Drop;
import harvey.Message;

class TelegramDropBoardTest {

	private static final long PAUSE = TelegramDropBoard.PAUSE_MILLIS;

	private final FakeApi api = new FakeApi();
	private final ScheduledExecutorService sender = Executors.newSingleThreadScheduledExecutor();
	private final TelegramMarkup markup = new TelegramMarkup(Set.of("bal"), id -> null);
	private final TelegramDropBoard board = new TelegramDropBoard(new TelegramMessenger(api, markup, sender), api, markup, sender);

	@AfterEach
	void stop() {
		sender.shutdownNow();
	}

	private void update(int receivers, boolean isOpen) {
		board.update(new Drop("t:-1:7", "-1", "100", "t.1", "TRT", 1, 9, 0, isOpen, Collections.nCopies(receivers, "t.2")),
				Message.text("state " + receivers));
	}

	private void waitForEdits(int count) throws Exception {
		long end = System.currentTimeMillis() + 3 * PAUSE;
		while(api.edits.size() < count && System.currentTimeMillis() < end)
			Thread.sleep(10);
		assertEquals(count, api.edits.size());
	}

	@Test
	void answersTheCommandWithAButton() {
		Drop drop = new Drop("t:-1:7", "-1", null, "t.1", "TRT", 1, 9, 0, true, List.of());
		assertEquals("100", board.show(drop, Message.text("new")).join());
		assertEquals(List.of("-1 >7: new [drop:t:-1:7]"), api.sent);
	}

	@Test
	void showsManyClicksWithFewEdits() throws Exception {
		assertEquals(4000, PAUSE);
		api.slowEditMillis = 500;
		update(1, true);
		waitForEdits(1);
		for (int i = 2; i <= 5; i++)
			update(i, true);
		update(3, true);
		waitForEdits(2);
		assertEquals(List.of("-1 100: state 1 [drop:t:-1:7]", "-1 100: state 5 [drop:t:-1:7]"), api.edits);
		assertTrue(api.editTimes.get(1) - api.editTimes.get(0) >= PAUSE);
	}

	@Test
	void alwaysShowsTheEnd() throws Exception {
		api.problems.add(FakeApi.error(429, 1));
		update(9, false);
		update(8, true);
		waitForEdits(1);
		assertEquals(List.of("-1 100: state 9"), api.edits);
	}
}
