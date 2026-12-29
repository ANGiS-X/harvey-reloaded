package harvey.telegram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

class TelegramPollingTest {

	private final Deque<List<Update>> answers = new ArrayDeque<>();
	private final List<Integer> offsets = new ArrayList<>();
	private final List<Integer> handled = new ArrayList<>();
	private Instant now = Instant.ofEpochSecond(1_000_000);
	private boolean isOnline = true;
	private final TelegramPolling polling = new TelegramPolling(offset -> {
		offsets.add(offset);
		if(!isOnline)
			throw new TelegramApiException("offline");
		return answers.isEmpty() ? List.of() : answers.poll();
	}, update -> {
		handled.add(update.getUpdateId());
		if(update.getUpdateId() == 13)
			throw new IllegalStateException("broken");
	}, () -> now);

	private static Update update(int id) {
		Update update = new Update();
		update.setUpdateId(id);
		return update;
	}

	@Test
	void continuesAfterTheLastUpdate() {
		answers.add(List.of(update(12), update(13), update(14)));
		assertEquals(0, polling.poll());
		assertEquals(0, polling.poll());
		assertEquals(List.of(12, 13, 14), handled);
		assertEquals(List.of(0, 15), offsets);
	}

	@Test
	void waitsWhileTelegramIsNotAvailable() {
		assertNotNull(polling.findProblem());
		isOnline = false;
		assertEquals(TelegramPolling.PAUSE_SECONDS, polling.poll());
		assertNotNull(polling.findProblem());
		isOnline = true;
		assertEquals(0, polling.poll());
		assertNull(polling.findProblem());
		now = now.plus(Duration.ofMinutes(4));
		assertNotNull(polling.findProblem());
	}

	@Test
	void acceptsAnyNumberAfterAQuietWeek() {
		answers.add(List.of(update(1000)));
		polling.poll();
		now = now.plus(Duration.ofDays(5));
		polling.poll();
		now = now.plus(Duration.ofDays(2));
		polling.poll();
		assertEquals(List.of(0, 1001, 0), offsets);
	}
}
