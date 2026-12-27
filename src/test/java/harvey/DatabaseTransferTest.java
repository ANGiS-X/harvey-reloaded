package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Database.Booking;

class DatabaseTransferTest {

	private static final String TRT = "TRT";
	private static final String SIGNUM = "SIGNUM";
	/** Does not fit into the database, so that booking it fails */
	private static final String UNBOOKABLE = "x".repeat(10_000);

	@TempDir
	Path dir;

	private Database db;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		db.changeBalance("alice", TRT, 100);
	}

	@Test
	void paysEveryReceiverAndKeepsTheHistory() throws Exception {
		assertTrue(db.transfer("alice", TRT, "tip", 30, Arrays.asList("bob", "carol")));

		assertEquals(40, db.getBalance("alice", TRT));
		assertEquals(30, db.getBalance("bob", TRT));
		assertEquals(30, db.getBalance("carol", TRT));
		assertEquals(-60, db.getBalanceFromHistory("alice", TRT));
		assertEquals(30, db.getBalanceFromHistory("carol", TRT));
	}

	@Test
	void refusesATransferTheSenderCannotPay() throws Exception {
		assertFalse(db.transfer("alice", TRT, "tip", 51, Arrays.asList("bob", "carol")));

		assertEquals(100, db.getBalance("alice", TRT));
		assertEquals(0, db.getBalance("bob", TRT));
	}

	@Test
	void sendingToOneselfNeedsTheBalanceButChangesNothing() throws Exception {
		assertTrue(db.transfer("alice", TRT, "tip", 100, Arrays.asList("alice")));
		assertFalse(db.transfer("alice", TRT, "tip2", 101, Arrays.asList("alice")));
		assertEquals(100, db.getBalance("alice", TRT));
	}

	@Test
	void losesNothingIfAReceiverCannotBeBooked() throws Exception {
		assertThrows(Exception.class,
				() -> db.transfer("alice", TRT, "tip", 10, Arrays.asList("bob", UNBOOKABLE, "carol")));

		assertEquals(100, db.getBalance("alice", TRT));
		assertEquals(0, db.getBalance("bob", TRT));
		assertEquals(0, db.getBalanceFromHistory("alice", TRT));
	}

	@Test
	void rejectsAmountsThatWouldTakeFromTheReceivers() throws Exception {
		db.changeBalance("bob", TRT, 50);
		assertThrows(IllegalArgumentException.class, () -> db.transfer("alice", TRT, "tip", -10, Arrays.asList("bob")));
		assertThrows(IllegalArgumentException.class, () -> db.transfer("alice", TRT, "tip", 0, Arrays.asList("bob")));
		assertEquals(50, db.getBalance("bob", TRT));
	}

	@Test
	void rejectsATotalThatOverflows() throws Exception {
		assertThrows(ArithmeticException.class,
				() -> db.transfer("alice", TRT, "tip", Long.MAX_VALUE, Arrays.asList("bob", "carol")));
		assertEquals(0, db.getBalance("bob", TRT));
	}

	@Test
	void theSameCoinsCannotBeSpentTwiceAtTheSameTime() throws Exception {
		ExecutorService threads = Executors.newFixedThreadPool(8);
		try {
			List<Future<Boolean>> results = new ArrayList<>();
			for (int i = 0; i < 40; i++) {
				String txid = "tip" + i;
				results.add(threads.submit(() -> db.transfer("alice", TRT, txid, 10, Arrays.asList("bob"))));
			}
			int paid = 0;
			for (Future<Boolean> result : results)
				paid += result.get() ? 1 : 0;
			assertEquals(10, paid);
		}
		finally {
			threads.shutdownNow();
		}
		assertEquals(0, db.getBalance("alice", TRT));
		assertEquals(100, db.getBalance("bob", TRT));
	}

	@Test
	void booksASwapCompletelyOrNotAtAll() throws Exception {
		db.changeBalance("pool", SIGNUM, 5);
		assertThrows(Exception.class, () -> db.book("swap",
				new Booking("pool", TRT, 20), new Booking("pool", SIGNUM, -6),
				new Booking("alice", TRT, -20), new Booking("alice", SIGNUM, 6)));

		assertEquals(100, db.getBalance("alice", TRT));
		assertEquals(0, db.getBalance("alice", SIGNUM));
		assertEquals(0, db.getBalance("pool", TRT));
		assertEquals(5, db.getBalance("pool", SIGNUM));
	}

	@Test
	void aDepositThatCannotBeCreditedIsNotMarkedAsReceived() throws Exception {
		assertThrows(Exception.class, () -> db.book("deposit", new Booking(UNBOOKABLE, TRT, 10)));
		assertFalse(db.isTransactionRecorded(TRT, "deposit"));

		db.book("deposit", new Booking("bob", TRT, 10));
		assertTrue(db.isTransactionRecorded(TRT, "deposit"));
		assertEquals(10, db.getBalance("bob", TRT));
	}
}
