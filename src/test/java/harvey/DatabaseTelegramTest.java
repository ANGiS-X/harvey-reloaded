package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseTelegramTest {

	@TempDir
	Path dir;

	private Database db;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		db.setTelegramUser("t.1", "Alice_A", "Alice");
	}

	@Test
	void findsUsersInAnyCase() throws Exception {
		assertEquals("t.1", db.findTelegramUser("alice_a"));
		assertEquals("t.1", db.findTelegramUser("ALICE_A"));
		assertNull(db.findTelegramUser("aliceXa"));
		assertEquals("Alice", db.getTelegramName("t.1"));
		assertNull(db.getTelegramName("t.2"));
	}

	@Test
	void aNameBelongsToTheLastOneWhoUsedIt() throws Exception {
		db.setTelegramUser("t.2", "alice_a", "Bob");
		assertEquals("t.2", db.findTelegramUser("Alice_A"));
		assertEquals("Alice", db.getTelegramName("t.1"));
	}

	@Test
	void usersCanChangeOrLoseTheirName() throws Exception {
		db.setTelegramUser("t.1", null, "Alice B.");
		assertNull(db.findTelegramUser("alice_a"));
		assertEquals("Alice B.", db.getTelegramName("t.1"));
	}

	@Test
	void shortensLongNames() throws Exception {
		db.setTelegramUser("t.1", null, "x".repeat(1000));
		assertEquals(256, db.getTelegramName("t.1").length());
	}
}
