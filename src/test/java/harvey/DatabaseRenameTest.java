package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Database.Booking;

class DatabaseRenameTest {

	private static final String SIGNUM = "SIGNUM";

	@TempDir
	Path dir;

	private Database db;

	@BeforeEach
	void createOldDatabase() throws Exception {
		db = new Database(dir.toString());
		db.changeBalance("alice", "BURST", 100);
		db.changeBalance("alice", "TRT", 5);
		db.changeBalance("LP-BURST-TRT", "BURST", 30);
		db.changeBalance("LP-BURST-TRT", "TRT", 7);
		db.recordTransaction("LP-BURST-TRT", "TRT", "swap", 7);
		db.recordTransaction("alice", "BURST", "tx1", 100);
		db.setAddress("alice", "BURST", "memo");
		db.startWithdrawal("BURST", "alice", "tx2", "cafe", 1, Arrays.asList(new Booking("alice", "BURST", -10)));
	}

	private int backups() {
		return dir.toFile().list((d, name) -> name.startsWith("before-rename-")).length;
	}

	@Test
	void movesEverythingToTheNewName() throws Exception {
		Database renamed = new Database(dir.toString());

		assertEquals(0, renamed.getBalanceTotal("BURST"));
		assertEquals(120, renamed.getBalanceTotal(SIGNUM));
		assertEquals(90, renamed.getBalance("alice", SIGNUM));
		assertEquals(90, renamed.getBalanceFromHistory("alice", SIGNUM));
		assertEquals(5, renamed.getBalance("alice", "TRT"));
		assertEquals(30, renamed.getBalance("LP-SIGNUM-TRT", SIGNUM));
		assertEquals(7, renamed.getBalance("LP-SIGNUM-TRT", "TRT"));
		assertEquals(7, renamed.getBalanceFromHistory("LP-SIGNUM-TRT", "TRT"));
		assertEquals("alice", renamed.getUser("memo", SIGNUM));
		assertEquals(true, renamed.isTransactionRecorded(SIGNUM, "tx1"));
		assertEquals(1, renamed.getOpenWithdrawals(SIGNUM).size());
	}

	@Test
	void makesOneBackupAndRunsOnlyOnce() throws Exception {
		assertEquals(0, backups());
		new Database(dir.toString());
		assertEquals(1, backups());
		assertEquals(120, new Database(dir.toString()).getBalanceTotal(SIGNUM));
		assertEquals(1, backups());
	}

	@Test
	void refusesToMixOldAndNewBalances() throws Exception {
		db.changeBalance("alice", SIGNUM, 1);
		assertThrows(Exception.class, () -> new Database(dir.toString()));
		assertEquals(120, db.getBalanceTotal("BURST"));
		assertEquals(1, db.getBalanceTotal(SIGNUM));
	}

	@Test
	void keepsTheOrderOfTransactionsFromAnOldDatabase() throws Exception {
		db.recordTransaction("bob", "BURST", "first", 1);
		db.recordTransaction("bob", "TRT", "second", 2);
		db.recordTransaction("bob", "BURST", "third", 3);
		// old databases have no numbers
		try (Connection connection = DriverManager.getConnection("jdbc:h2:" + dir + "/db", "bot", "");
				Statement statement = connection.createStatement()) {
			statement.execute("ALTER TABLE transactions DROP PRIMARY KEY");
			statement.execute("ALTER TABLE transactions DROP COLUMN id");
		}

		List<String> order = new ArrayList<>();
		for (Database.Transaction transaction : new Database(dir.toString()).getTransactions("bob", 10))
			order.add(transaction.txid);
		assertEquals(Arrays.asList("third", "second", "first"), order);
	}

	@Test
	void makesRoomForLongerTickersInAnOldDatabase() throws Exception {
		db.changeBalance("bob", "TRT", 5);
		db.recordTransaction("bob", "TRT", "first", 5);
		db.recordTransaction("bob", "TRT", "second", 5);
		try (Connection connection = DriverManager.getConnection("jdbc:h2:" + dir + "/db", "bot", "");
				Statement statement = connection.createStatement()) {
			for (String table : new String[] { "balances", "transactions", "addresses" })
				statement.execute("ALTER TABLE " + table + " ALTER COLUMN ticker VARCHAR(6)");
		}

		Database old = new Database(dir.toString());
		old.changeBalance("bob", "SOVRNSTACK", 7);
		old.recordTransaction("bob", "SOVRNSTACK", "third", 7);
		old.setAddress("bob", "SOVRNSTACK", "memo");
		assertEquals(7, old.getBalance("bob", "SOVRNSTACK"));
		assertEquals(5, old.getBalance("bob", "TRT"));
		List<String> order = new ArrayList<>();
		for (Database.Transaction transaction : old.getTransactions("bob", 10))
			order.add(transaction.txid);
		assertEquals(Arrays.asList("third", "second", "first"), order);
	}
}
