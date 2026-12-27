package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseTest {

	private static final String BURST = "BURST";
	private static final String MEMO = "0123456789abcdef0123456789abcdef";

	@TempDir
	Path dir;

	private Database db;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		db.changeBalance("alice", BURST, 100);
		db.setAddress("alice", BURST, MEMO);
	}

	@Test
	void findsTheOwnerOfADepositMemo() {
		assertEquals("alice", db.getUser(MEMO, BURST));
		assertNull(db.getUser(MEMO, "TRT"));
		assertNull(db.getUser("unknown", BURST));
	}

	@Test
	void depositMemoCannotRunItsOwnSql() throws Exception {
		assertNull(db.getUser("';DELETE FROM balances;--", BURST));
		assertEquals(100, db.getBalanceTotal(BURST));
	}

	@Test
	void depositMemoCannotMatchAnotherUser() {
		assertNull(db.getUser("' OR user='alice", BURST));
	}

	@Test
	void valuesWithQuotesAreStoredLiterally() throws Exception {
		String user = "o'brien";
		assertTrue(db.changeBalance(user, BURST, 7));
		assertTrue(db.recordTransaction(user, BURST, "tx'1", 7));
		db.setAddress(user, BURST, "me'mo");
		db.setMisc("na'me", "va'lue");

		assertEquals(7, db.getBalance(user, BURST));
		assertEquals(7, db.getBalanceFromHistory(user, BURST));
		assertTrue(db.isTransactionRecorded(BURST, "tx'1"));
		assertEquals("me'mo", db.getAddress(user, BURST));
		assertEquals("va'lue", db.getMisc("na'me"));
	}

	@Test
	void updatingOneMiscValueLeavesTheOthersAlone() throws Exception {
		db.setMisc("t.bob", "1");
		db.setMisc("t.carol", "2");
		db.setMisc("t.bob", "3");

		assertEquals("3", db.getMisc("t.bob"));
		assertEquals("2", db.getMisc("t.carol"));
	}

	@Test
	void tracksBalancesPerUserAndTicker() throws Exception {
		db.changeBalance("alice", BURST, -30);
		db.changeBalance("alice", "TRT", 5);
		db.changeBalance("bob", BURST, 200);

		assertEquals(70, db.getBalance("alice", BURST));
		assertEquals(5, db.getBalance("alice", "TRT"));
		assertEquals(270, db.getBalanceTotal(BURST));
		assertEquals(Arrays.asList("bob", "alice"), db.getTopAccounts(BURST, 10));
		assertEquals(Arrays.asList("bob"), db.getTopAccounts(BURST, 1));
	}

	@Test
	void knowsWhichUsersAndTransactionsItHasSeen() throws Exception {
		assertTrue(db.hasRecord("alice", BURST));
		assertFalse(db.hasRecord("nobody", BURST));
		assertFalse(db.isTransactionRecorded(BURST, "tx1"));
		db.recordTransaction("alice", BURST, "tx1", 1);
		assertTrue(db.isTransactionRecorded(BURST, "tx1"));
		assertFalse(db.isTransactionRecorded("TRT", "tx1"));
		assertEquals(Arrays.asList(MEMO), db.getAddresses(BURST));
	}

	@Test
	void concurrentBalanceChangesAreNotLost() throws Exception {
		int threads = 8, changes = 200;
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		try {
			List<Future<Boolean>> results = IntStream.range(0, threads * changes)
					.mapToObj(i -> pool.submit(() -> db.changeBalance("alice", BURST, 1)))
					.collect(Collectors.toList());
			for (Future<Boolean> result : results)
				assertTrue(result.get());
		}
		finally {
			pool.shutdownNow();
		}
		assertEquals(100 + threads * changes, db.getBalance("alice", BURST));
	}

	@Test
	void dumpWritesTheScriptAndTheBackup() throws Exception {
		File sql = dir.resolve("dump.sql").toFile();
		File zip = dir.resolve("dump.sql.zip").toFile();
		db.dump(sql.getPath(), zip.getPath());
		assertTrue(sql.length() > 0);
		assertTrue(zip.length() > 0);
	}
}
