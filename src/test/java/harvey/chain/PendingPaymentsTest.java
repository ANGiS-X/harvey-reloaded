package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Database;
import harvey.Database.Booking;
import harvey.chain.PendingPayments.Deposit;

class PendingPaymentsTest {

	private static final String SIGNUM = "SIGNUM";

	@TempDir
	Path dir;

	private Database db;
	private PendingPayments pending;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		db.changeBalance("alice", SIGNUM, 100);
		db.changeBalance("alice", "TRT", 100);
		pending = new PendingPayments(db, 4);
	}

	private List<String> describe(String user, String ticker) throws Exception {
		return pending.describe(user, ticker, Long::toString);
	}

	private void withdraw(String user, String txid, Booking... bookings) throws Exception {
		db.startWithdrawal(SIGNUM, user, txid, "cafe", 1000, Arrays.asList(bookings));
	}

	@Test
	void showsADepositWithItsProgressOnlyToItsUser() throws Exception {
		pending.setDeposits(Arrays.asList(new Deposit("1", "alice", SIGNUM, 50, 2)));

		assertEquals(Arrays.asList("⏳ +50 deposit, 2 of 4 confirmations"), describe("alice", SIGNUM));
		assertEquals(Collections.emptyList(), describe("alice", "TRT"));
		assertEquals(Collections.emptyList(), describe("bob", SIGNUM));
	}

	@Test
	void showsADepositThatIsNotInABlockYet() throws Exception {
		pending.setDeposits(Arrays.asList(new Deposit("1", "alice", SIGNUM, 50, -1)));
		assertEquals(Arrays.asList("⏳ +50 deposit, 0 of 4 confirmations"), describe("alice", SIGNUM));
	}

	@Test
	void forgetsADepositThatWasCreditedOrVanished() throws Exception {
		Deposit first = new Deposit("1", "alice", SIGNUM, 50, 3);
		Deposit second = new Deposit("2", "alice", SIGNUM, 7, 0);
		pending.setDeposits(Arrays.asList(first, second));

		pending.removeDeposit("1");
		assertEquals(Arrays.asList("⏳ +7 deposit, 0 of 4 confirmations"), describe("alice", SIGNUM));

		pending.setDeposits(Collections.emptyList());
		assertEquals(Collections.emptyList(), describe("alice", SIGNUM));
	}

	@Test
	void showsAWithdrawalUntilItIsFinal() throws Exception {
		withdraw("alice", "9", new Booking("alice", SIGNUM, -20), new Booking("bot", SIGNUM, 1));

		assertEquals(Arrays.asList("⏳ -20 withdrawal, being confirmed"), describe("alice", SIGNUM));
		assertEquals(Collections.emptyList(), describe("bot", SIGNUM));

		db.confirmWithdrawal("9");
		assertEquals(Collections.emptyList(), describe("alice", SIGNUM));
	}

	@Test
	void showsATokenWithdrawalForTheToken() throws Exception {
		withdraw("alice", "9", new Booking("alice", "TRT", -30));

		assertEquals(Arrays.asList("⏳ -30 withdrawal, being confirmed"), describe("alice", "TRT"));
		assertEquals(Collections.emptyList(), describe("alice", SIGNUM));
	}
}
