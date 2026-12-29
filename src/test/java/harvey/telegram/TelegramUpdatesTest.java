package harvey.telegram;

import static harvey.telegram.Updates.message;
import static harvey.telegram.Updates.user;
import static harvey.telegram.Updates.withMention;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;

import harvey.Database;
import harvey.command.Command;
import harvey.command.Commands;
import harvey.command.Request;

class TelegramUpdatesTest {

	private static final long GROUP = -100123;
	private static final User ALICE = user(1, "alice", false);

	@TempDir
	Path dir;

	private final FakeApi api = new FakeApi();
	private final ScheduledExecutorService sender = Executors.newSingleThreadScheduledExecutor();
	private final TelegramMessenger messenger = new TelegramMessenger(api, new TelegramMarkup(Set.of("bal"), id -> null), sender);
	private final List<Request> requests = new ArrayList<>();
	private final List<String> errors = new ArrayList<>();
	private Instant now = Instant.ofEpochSecond(1462015105);
	private Database db;
	private TelegramUpdates updates;
	private int nextUpdate = 1000;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		updates = create();
	}

	@AfterEach
	void stop() {
		sender.shutdownNow();
	}

	private TelegramUpdates create() {
		Commands commands = new Commands(List.of(
				Command.of(null, (request, reply) -> requests.add(request), "bal", "tip", "ask"),
				Command.of(null, (request, reply) -> {
					requests.add(request);
					throw new IllegalStateException("broken");
				}, "fail")));
		return new TelegramUpdates(db, api, messenger, commands, new TipReceivers(db, api::getUsername), "HarveyBot",
				(where, e) -> errors.add(where + ": " + e.getMessage()), () -> now);
	}

	private void handle(int number, Message message) {
		Update update = new Update();
		update.setUpdateId(number);
		update.setMessage(message);
		updates.handle(update);
	}

	private void handle(Message message) {
		handle(nextUpdate++, message);
	}

	private void assertRequests(int count) {
		assertEquals(count, requests.size());
	}

	@Test
	void findsCommandsForThisBot() {
		for (String text : new String[] { "/bal", "/bal@HarveyBot", "/BAL@harveybot here" })
			handle(message(GROUP, ALICE, text));
		assertRequests(3);
		assertEquals(List.of("here"), requests.get(2).args());
	}

	@Test
	void ignoresEverythingElse() {
		for (String text : new String[] { "/bal@OtherBot", "bal", "hello /bal", "/", "/unknown", null })
			handle(message(GROUP, ALICE, text));
		handle(message(GROUP, user(5, "bot", true), "/bal"));
		handle(message(GROUP, null, "/bal"));
		Update edited = new Update();
		edited.setUpdateId(nextUpdate++);
		edited.setEditedMessage(message(GROUP, ALICE, "/bal"));
		updates.handle(edited);
		assertRequests(0);
		assertEquals(List.of(), errors);
	}

	@Test
	void startShowsTheHelp() throws Exception {
		handle(message(1, ALICE, "/start hi"));
		sender.submit(() -> {}).get();
		assertEquals(1, api.sent.size());
		assertEquals("1: <b>How can I help you?</b>", api.sent.get(0).split("\n")[0]);
	}

	@Test
	void sameUpdateRunsOnce() {
		handle(5, message(GROUP, ALICE, "/bal"));
		handle(5, message(GROUP, ALICE, "/bal"));
		updates = create();
		handle(5, message(GROUP, ALICE, "/bal"));
		assertRequests(1);
	}

	@Test
	void storedBeforeItRuns() {
		handle(5, message(GROUP, ALICE, "/fail"));
		handle(5, message(GROUP, ALICE, "/fail"));
		assertRequests(1);
		assertEquals(List.of("Telegram command /fail: broken"), errors);
	}

	private Message bal() {
		Message message = message(GROUP, ALICE, "/bal");
		message.setDate((int) now.getEpochSecond());
		return message;
	}

	@Test
	void lowerNumbersAfterAQuietWeek() {
		handle(1000, bal());
		now = now.plus(Duration.ofHours(1));
		handle(5, bal());
		assertRequests(1);
		now = now.plus(Duration.ofDays(7));
		handle(5, bal());
		assertRequests(2);
	}

	@Test
	void oldCommandsAreIgnored() {
		Message message = bal();
		now = now.plus(Duration.ofMinutes(9));
		handle(message);
		assertRequests(1);
		now = now.plus(Duration.ofMinutes(2));
		handle(message);
		assertRequests(1);
	}

	@Test
	void describesATip() throws Exception {
		Message message = withMention(message(GROUP, ALICE, "/tip 10 TRT Bob"), "Bob", user(2, null, false));
		handle(message);
		Request request = requests.get(0);
		assertEquals("t.1", request.user());
		assertEquals("t:-100123:1462015105:7:tip", request.operationId("tip"));
		assertEquals("t:-100123:7", request.messageId());
		assertEquals("-100123", request.room());
		assertEquals(List.of("t.2"), request.mentioned());
		assertEquals(List.of("10", "TRT", "Bob"), request.args());
		assertEquals("t.1", db.findTelegramUser("alice"));
		assertEquals(false, request.isAdmin() || request.isPrivate());
	}

	@Test
	void keepsNamesOutOfQuestions() {
		Message message = withMention(message(1, ALICE, "/ask does @bob know Carol C?"), "@bob", null);
		handle(withMention(message, "Carol C", user(3, null, false)));
		assertEquals("does <@0> know <@0>?", requests.get(0).rawText());
		assertEquals(true, requests.get(0).isPrivate());
	}

	@Test
	void learnsNamesFromEachMessage() throws Exception {
		handle(message(GROUP, user(3, "carol", false), "hello"));
		assertEquals("t.3", db.findTelegramUser("carol"));
		assertEquals("Name3", db.getTelegramName("t.3"));
		assertNull(db.findTelegramUser("alice"));
	}
}
