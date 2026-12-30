package harvey.telegram;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

/**
 * Asks Telegram for updates. The session of the library stops for everybody if a single update cannot be
 * read, and does not tell that it has problems.
 */
class TelegramPolling implements Runnable {

	static final long PAUSE_SECONDS = 5;
	/** Longer than a request takes if nothing happens */
	private static final Duration MAX_SILENCE = Duration.ofMinutes(3);
	/** After a week without updates Telegram continues with a random number */
	private static final Duration OFFSET_VALID = Duration.ofDays(6);

	private static final Logger log = LoggerFactory.getLogger(TelegramPolling.class);

	interface Source {
		/** @param offset the first number we want, 0 for all that we did not confirm yet */
		List<Update> getUpdates(int offset) throws TelegramApiException;
	}

	private final Source source;
	private final Consumer<Update> listener;
	private final Supplier<Instant> clock;
	private int offset;
	private Instant lastUpdate = Instant.EPOCH;
	/** null if we never reached Telegram */
	private volatile Instant lastSuccess;

	TelegramPolling(Source source, Consumer<Update> listener, Supplier<Instant> clock) {
		this.source = source;
		this.listener = listener;
		this.clock = clock;
	}

	@Override
	public void run() {
		while(!Thread.currentThread().isInterrupted()) {
			try {
				TimeUnit.SECONDS.sleep(poll());
			}
			catch (InterruptedException e) {
				return;
			}
		}
	}

	/** @return seconds to wait until the next call */
	long poll() {
		if(lastUpdate.plus(OFFSET_VALID).isBefore(clock.get()))
			offset = 0;
		List<Update> updates;
		try {
			updates = source.getUpdates(offset);
		}
		catch (TelegramApiException | RuntimeException e) {
			log.warn("could not get updates from Telegram, trying again: {}", e.toString());
			return PAUSE_SECONDS;
		}
		lastSuccess = clock.get();
		for (Update update : updates) {
			offset = update.getUpdateId() + 1;
			lastUpdate = clock.get();
			try {
				listener.accept(update);
			}
			catch (RuntimeException e) {
				log.error("could not handle update {}", update.getUpdateId(), e);
			}
		}
		return 0;
	}

	/** @return null if all is fine */
	String findProblem() {
		Instant last = lastSuccess;
		if(last == null)
			return "Telegram was never reached since the start. Is t.token right?";
		long minutes = Duration.between(last, clock.get()).toMinutes();
		return minutes < MAX_SILENCE.toMinutes() ? null : "Telegram was not reached for " + minutes + " minutes.";
	}
}
