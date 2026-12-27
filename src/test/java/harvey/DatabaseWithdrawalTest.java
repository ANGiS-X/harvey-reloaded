package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Database.Booking;
import harvey.Database.Withdrawal;

class DatabaseWithdrawalTest {

	private static final String BURST = "BURST";

	@TempDir
	Path dir;

	private Database db;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		db.changeBalance("alice", BURST, 100);
		db.changeBalance("alice", "TRT", 50);
	}

	private void start(String txid, Booking... bookings) throws Exception {
		db.startWithdrawal(BURST, "alice", txid, "cafe", 1000, Arrays.asList(bookings));
	}

	@Test
	void booksBalancesHistoryAndTheSignedTransactionTogether() throws Exception {
		start("1", new Booking("alice", BURST, -60), new Booking("bot", BURST, 2));

		assertEquals(40, db.getBalance("alice", BURST));
		assertEquals(2, db.getBalance("bot", BURST));
		assertEquals(-60, db.getBalanceFromHistory("alice", BURST));
		assertTrue(db.isTransactionRecorded(BURST, "1"));

		List<Withdrawal> open = db.getOpenWithdrawals(BURST);
		assertEquals(1, open.size());
		assertEquals("alice", open.get(0).user);
		assertEquals("1", open.get(0).txid);
		assertEquals("cafe", open.get(0).signedTx);
		assertEquals(1000, open.get(0).expires);
		assertTrue(db.getOpenWithdrawals("TSIGNA").isEmpty());
	}

	@Test
	void changesNothingIfAnyBalanceIsTooLow() throws Exception {
		assertThrows(Exception.class, () -> start("1",
				new Booking("alice", BURST, -60), new Booking("alice", "TRT", -51)));

		assertEquals(100, db.getBalance("alice", BURST));
		assertEquals(50, db.getBalance("alice", "TRT"));
		assertFalse(db.isTransactionRecorded(BURST, "1"));
		assertTrue(db.getOpenWithdrawals(BURST).isEmpty());
	}

	@Test
	void sameTransactionCannotBeBookedTwice() throws Exception {
		start("1", new Booking("alice", BURST, -10));
		assertThrows(Exception.class, () -> start("1", new Booking("alice", BURST, -10)));
		assertEquals(90, db.getBalance("alice", BURST));
	}

	@Test
	void refundReversesEveryBookingExactlyOnce() throws Exception {
		start("1", new Booking("alice", BURST, -1), new Booking("alice", "TRT", -50), new Booking("bot", "TRT", 3));

		assertTrue(db.refundWithdrawal("1"));
		assertFalse(db.refundWithdrawal("1"));

		assertEquals(100, db.getBalance("alice", BURST));
		assertEquals(50, db.getBalance("alice", "TRT"));
		assertEquals(0, db.getBalance("bot", "TRT"));
		assertEquals(0, db.getBalanceFromHistory("alice", "TRT"));
		assertTrue(db.getOpenWithdrawals(BURST).isEmpty());
	}

	@Test
	void confirmedWithdrawalCannotBeRefunded() throws Exception {
		start("1", new Booking("alice", BURST, -60));
		assertTrue(db.confirmWithdrawal("1"));
		assertFalse(db.refundWithdrawal("1"));
		assertEquals(40, db.getBalance("alice", BURST));
		assertTrue(db.getOpenWithdrawals(BURST).isEmpty());
	}

	@Test
	void databaseStillWorksAfterARejectedWithdrawal() throws Exception {
		assertThrows(Exception.class, () -> start("1", new Booking("alice", BURST, -101)));
		assertTrue(db.changeBalance("alice", BURST, 1));
		assertEquals(101, new Database(dir.toString()).getBalance("alice", BURST));
	}
}
