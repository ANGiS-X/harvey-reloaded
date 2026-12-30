package harvey.telegram;

import static harvey.telegram.Updates.message;
import static harvey.telegram.Updates.user;
import static harvey.telegram.Updates.withMention;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.telegram.telegrambots.meta.api.objects.Message;

import harvey.Database;
import harvey.telegram.TipReceivers.Result;

class TipReceiversTest {

	private static final long GROUP = -100;

	@TempDir
	Path dir;

	private Database db;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		db.setTelegramUser("t.2", "bob", "Bob");
	}

	private Result find(Message message, TipReceivers.Members members) {
		return new TipReceivers(db, members).find(message);
	}

	private static Message tip(String mention) {
		return withMention(message(GROUP, user(1, "alice", false), "/tip 1 TRT " + mention), mention, null);
	}

	private static Message replyTo(Message message, org.telegram.telegrambots.meta.api.objects.User author) {
		message.setReplyToMessage(message(GROUP, author, "hi"));
		return message;
	}

	private static Result found(String... users) {
		return new Result(List.of(users), List.of());
	}

	private static Result unclear(String name) {
		return new Result(List.of(), List.of(name));
	}

	@Test
	void replyIsEnough() {
		assertEquals(found("t.3"), find(replyTo(message(GROUP, user(1, null, false), "/tip 1 TRT"), user(3, null, false)), null));
		assertEquals(found(), find(message(GROUP, user(1, null, false), "/tip 1 TRT"), null));
	}

	@Test
	void theNoticeOfATopicIsNoReply() {
		Message message = message(GROUP, user(1, null, false), "/tip 1 TRT");
		message.setReplyToMessage(message(GROUP, user(3, null, false), null));
		assertEquals(found(), find(message, null));
	}

	@Test
	void mentionsWinOverTheReply() {
		assertEquals(found("t.2"), find(replyTo(tip("@bob"), user(3, null, false)), (chat, user) -> "bob"));
	}

	@Test
	void mentionWithoutUsername() {
		Message message = withMention(message(GROUP, user(1, null, false), "/tip 1 TRT Carol"), "Carol", user(4, null, false));
		assertEquals(found("t.4"), find(message, null));
	}

	@Test
	void knownName() {
		assertEquals(found("t.2"), find(tip("@Bob"), (chat, user) -> chat == GROUP && user == 2 ? "BOB" : null));
		assertEquals(unclear("@carol"), find(tip("@carol"), (chat, user) -> "carol"));
	}

	@Test
	void namesThatTelegramDoesNotKnow() {
		Message message = message(GROUP, user(1, null, false), "/tip@HarveyBot 1 TRT @\u0416\u043e\u0440\u0430");
		assertEquals(unclear("@\u0416\u043e\u0440\u0430"), find(replyTo(message, user(3, null, false)), null));
		message = withMention(message(GROUP, user(1, null, false), "/tip 1 TRT @bob @x"), "@bob", null);
		assertEquals(new Result(List.of("t.2"), List.of("@x")), find(message, (chat, user) -> "bob"));
	}

	@Test
	void nameMovedToSomebodyElse() {
		assertEquals(unclear("@bob"), find(tip("@bob"), (chat, user) -> "robert"));
		assertEquals(unclear("@bob"), find(tip("@bob"), (chat, user) -> ""));
		assertEquals(unclear("@bob"), find(tip("@bob"), (chat, user) -> null));
	}

	@Test
	void telegramCannotBeAsked() {
		assertEquals(unclear("@bob"), find(tip("@bob"), (chat, user) -> {
			throw new Exception("offline");
		}));
	}

	@Test
	void neverBotsOrChannels() {
		Message message = message(GROUP, user(1, null, false), "/tip 1 TRT Botty");
		assertEquals(unclear("Botty"), find(withMention(message, "Botty", user(5, null, true)), null));
		assertEquals(unclear("Name5"), find(replyTo(message(GROUP, user(1, null, false), "/tip 1 TRT"), user(5, null, true)), null));
		assertEquals(unclear("Name777000"),
				find(replyTo(message(GROUP, user(1, null, false), "/tip 1 TRT"), user(777000, null, false)), null));
	}
}
