package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.apache.commons.codec.binary.Hex;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Database;
import harvey.Database.Booking;

class SignumWithdrawalsTest {

	// a real mainnet payment
	private static final String TX = "002026ed4817a00551d13b2dd2d7a1a71a9ca4de03d1bca8abc3c0d031149cf363a159d39cf73932cf15998c463bcd7a47c2333d0000000080841e0000000000000000000000000000000000000000000000000000000000000000000000000002efbf93145df65511660a793354c3df28245032b194079236d9c201466a9708bfa706ae773216e5d15c1ea684af14e3b98fb9a95155b0561423783307c954510000000087ba180071a0876797ac9d333387fd3b2153bbf5";
	private static final String TXID = "10256209286833423025";
	private static final long EXPIRES = 390741670L;
	private static final long SAFE = EXPIRES + SignumWithdrawals.REFUND_MARGIN_SECONDS + 1;
	private static final String SIGNUM = "SIGNUM";

	private static class FakeNode implements SignumWithdrawals.Node {
		boolean online = true;
		boolean accepts = true;
		int confirmations = -1;
		long chainTime = EXPIRES - 1000;
		List<byte[]> received = new ArrayList<>();

		@Override
		public void broadcast(byte[] signedTx) throws Exception {
			if(!online || !accepts)
				throw new Exception("rejected");
			received.add(signedTx);
		}

		@Override
		public int getConfirmations(String txid) throws Exception {
			assertEquals(TXID, txid);
			if(!online)
				throw new Exception("offline");
			return confirmations;
		}

		@Override
		public long getChainTime() throws Exception {
			if(!online)
				throw new Exception("offline");
			return chainTime;
		}
	}

	@TempDir
	Path dir;

	private Database db;
	private byte[] tx;
	private final FakeNode node = new FakeNode();
	private final FakeNode other = new FakeNode();
	private final List<String> messages = new ArrayList<>();
	private SignumWithdrawals withdrawals;

	@BeforeEach
	void open() throws Exception {
		tx = Hex.decodeHex(TX.toCharArray());
		db = new Database(dir.toString());
		db.changeBalance("alice", SIGNUM, 100);
		withdrawals = new SignumWithdrawals(db, SIGNUM, Arrays.asList(node, other),
				(user, message) -> CompletableFuture.completedFuture(messages.add(user + ": " + message.title())));
	}

	private void withdraw() throws Exception {
		withdrawals.start("alice", tx, Arrays.asList(new Booking("alice", SIGNUM, -60), new Booking("bot", SIGNUM, 2)));
	}

	private void assertPaid() throws Exception {
		assertEquals(40, db.getBalance("alice", SIGNUM));
		assertEquals(2, db.getBalance("bot", SIGNUM));
	}

	private void assertRefunded() throws Exception {
		assertEquals(100, db.getBalance("alice", SIGNUM));
		assertEquals(0, db.getBalance("bot", SIGNUM));
	}

	@Test
	void knowsIdAndExpirationBeforeSending() throws Exception {
		assertEquals(TXID, SignumWithdrawals.getTransactionId(tx));
		assertEquals(EXPIRES, SignumWithdrawals.getExpiration(tx));
	}

	@Test
	void paysAndFinishesOnceFinal() throws Exception {
		withdraw();
		assertPaid();
		assertArrayEquals(tx, node.received.get(0));
		assertEquals(Arrays.asList("alice: Withdraw has been broadcast!"), messages);

		node.confirmations = SignumWithdrawals.FINAL_CONFIRMATIONS;
		withdrawals.process();
		assertTrue(db.getOpenWithdrawals(SIGNUM).isEmpty());
		assertPaid();
	}

	@Test
	void sendsNothingWithoutEnoughBalance() throws Exception {
		assertThrows(Exception.class, () -> withdrawals.start("alice", tx,
				Arrays.asList(new Booking("alice", SIGNUM, -101))));
		assertTrue(node.received.isEmpty());
		assertEquals(100, db.getBalance("alice", SIGNUM));
	}

	@Test
	void usesAnotherNodeIfTheFirstOneFails() throws Exception {
		node.online = false;
		withdraw();
		assertEquals(1, other.received.size());
	}

	@Test
	void resendsTheSameTransactionUntilAccepted() throws Exception {
		node.accepts = other.accepts = false;
		withdraw();
		assertPaid();
		assertEquals(Arrays.asList("alice: Withdraw is being processed"), messages);

		node.accepts = true;
		withdrawals.process();
		assertArrayEquals(tx, node.received.get(0));
		assertPaid();
	}

	@Test
	void continuesAfterARestart() throws Exception {
		node.accepts = other.accepts = false;
		withdraw();
		node.accepts = true;
		new SignumWithdrawals(new Database(dir.toString()), SIGNUM, Arrays.asList(node), (user, message) -> CompletableFuture.completedFuture(true)).process();
		assertArrayEquals(tx, node.received.get(0));
	}

	@Test
	void doesNotRefundBeforeTheSafetyMargin() throws Exception {
		withdraw();
		node.chainTime = other.chainTime = SAFE - 1;
		withdrawals.process();
		assertPaid();
	}

	@Test
	void refundsExactlyOnceWhenExpired() throws Exception {
		withdraw();
		node.chainTime = other.chainTime = SAFE;
		withdrawals.process();
		withdrawals.process();
		assertRefunded();
		assertEquals("alice: Withdraw refunded", messages.get(1));
		assertEquals(2, messages.size());
	}

	@Test
	void doesNotRefundIfAnyNodeKnowsTheTransaction() throws Exception {
		withdraw();
		node.chainTime = other.chainTime = SAFE;
		other.confirmations = 1;
		withdrawals.process();
		assertPaid();
	}

	@Test
	void doesNotRefundIfANodeIsBehind() throws Exception {
		withdraw();
		node.chainTime = SAFE;
		withdrawals.process();
		assertPaid();
	}

	@Test
	void doesNotRefundWhileAllNodesAreOffline() throws Exception {
		withdraw();
		node.online = other.online = false;
		withdrawals.process();
		assertPaid();
		assertEquals(1, db.getOpenWithdrawals(SIGNUM).size());
	}

	@Test
	void aDeadNodeDoesNotBlockTheRefund() throws Exception {
		withdraw();
		node.online = false;
		other.chainTime = SAFE;
		withdrawals.process();
		assertRefunded();
	}

	@Test
	void countsDelayedWithdrawals() throws Exception {
		withdraw();
		long started = EXPIRES - SignumWithdrawals.DEADLINE_MINUTES * 60;
		long limit = started + SignumWithdrawals.DELAYED_MINUTES * 60;
		assertEquals(0, withdrawals.countDelayed(limit));
		assertEquals(1, withdrawals.countDelayed(limit + 1));
		db.confirmWithdrawal(TXID);
		assertEquals(0, withdrawals.countDelayed(limit + 1));
	}
}
