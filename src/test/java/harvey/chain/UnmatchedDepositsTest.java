package harvey.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.apache.commons.codec.binary.Hex;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Database;
import harvey.chain.UnmatchedDeposits.Deposit;

class UnmatchedDepositsTest {

	// a real mainnet payment
	private static final String TX = "002026ed4817a00551d13b2dd2d7a1a71a9ca4de03d1bca8abc3c0d031149cf363a159d39cf73932cf15998c463bcd7a47c2333d0000000080841e0000000000000000000000000000000000000000000000000000000000000000000000000002efbf93145df65511660a793354c3df28245032b194079236d9c201466a9708bfa706ae773216e5d15c1ea684af14e3b98fb9a95155b0561423783307c954510000000087ba180071a0876797ac9d333387fd3b2153bbf5";
	private static final String SIGNUM = "SIGNUM";
	private static final long SENDER = 77;
	private static final long OWNER = 88;
	private static final long START = 1000;

	private static class SilentNode implements SignumWithdrawals.Node {
		long chainTime;

		@Override
		public void broadcast(byte[] signedTx) {
		}

		@Override
		public int getConfirmations(String txid) {
			return -1;
		}

		@Override
		public long getChainTime() {
			return chainTime;
		}
	}

	@TempDir
	Path dir;

	private final List<String> payments = new ArrayList<>();
	private final List<String> notices = new ArrayList<>();
	private final List<String> messages = new ArrayList<>();
	private final SilentNode node = new SilentNode();
	private boolean nodeWorks = true;
	private Database db;
	private SignumWithdrawals withdrawals;
	private UnmatchedDeposits unmatched;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		db.setAddress("alice", SIGNUM, "alicememo");
		db.setAddress("alice", "TSIGNA", "testmemo");
		unmatched = create(START);
	}

	private UnmatchedDeposits create(long now) throws Exception {
		withdrawals = new SignumWithdrawals(db, SIGNUM, Arrays.asList(node),
				(user, message) -> CompletableFuture.completedFuture(notices.add(user + ": " + message.title())));
		return new UnmatchedDeposits(db, withdrawals, new UnmatchedDeposits.Payer() {
			@Override
			public byte[] sign(long recipient, long amount, String message) throws Exception {
				if(!nodeWorks)
					throw new Exception("offline");
				payments.add(recipient + " gets " + amount + ", " + message);
				return Hex.decodeHex(TX.toCharArray());
			}

			@Override
			public void sendMessage(long recipient, String message) throws Exception {
				if(!nodeWorks)
					throw new Exception("offline");
				messages.add(recipient + ": " + message);
			}
		}, new HashSet<>(Arrays.asList(OWNER)), notices::add, now);
	}

	private static Deposit deposit(String memo) {
		Deposit deposit = new Deposit();
		deposit.txid = "5";
		deposit.ticker = SIGNUM;
		deposit.sender = SENDER;
		deposit.amount = 1_000_000_000;
		deposit.memo = memo;
		deposit.confirmations = 10;
		deposit.timestamp = START + 1;
		return deposit;
	}

	private void assertRefundedOnce() throws Exception {
		assertEquals(1, payments.size());
		assertTrue(payments.get(0).startsWith("77 gets 990000000, Refund of deposit 5"), payments.get(0));
		assertTrue(db.isTransactionRecorded(SIGNUM, "5"));
		assertEquals(1, db.getOpenWithdrawals(SIGNUM).size());
	}

	private void assertKept(boolean settled) throws Exception {
		assertEquals(Collections.emptyList(), payments);
		assertTrue(db.getOpenWithdrawals(SIGNUM).isEmpty());
		assertEquals(settled, db.isTransactionRecorded(SIGNUM, "5"));
	}

	@Test
	void refundsAMissingMemoMinusTheFee() throws Exception {
		unmatched.handle(deposit(null));
		assertRefundedOnce();
		assertFalse(notices.isEmpty());
	}

	@Test
	void refundsAnUnknownMemo() throws Exception {
		unmatched.handle(deposit("typo"));
		assertRefundedOnce();
	}

	@Test
	void neverRefundsTwiceEvenAfterARestart() throws Exception {
		unmatched.handle(deposit(null));
		unmatched.handle(deposit(null));
		create(START + 5000).handle(deposit(null));
		assertRefundedOnce();
	}

	@Test
	void changesNoBalances() throws Exception {
		unmatched.handle(deposit(null));
		assertEquals(0, db.getBalanceTotal(SIGNUM));
	}

	@Test
	void waitsUntilTheDepositIsSafe() throws Exception {
		Deposit deposit = deposit(null);
		deposit.confirmations = 9;
		unmatched.handle(deposit);
		assertKept(false);
	}

	@Test
	void keepsTopUpsOfTheOwner() throws Exception {
		Deposit deposit = deposit(null);
		deposit.sender = OWNER;
		unmatched.handle(deposit);
		assertKept(true);
	}

	@Test
	void keepsAMemoOfAnotherCoinAndTellsTheOperator() throws Exception {
		unmatched.handle(deposit("testmemo"));
		assertKept(true);
		assertEquals(1, notices.size());
	}

	@Test
	void leavesAValidDepositForTheNextUpdate() throws Exception {
		// happens if the user could not be read from the database for a moment
		unmatched.handle(deposit("alicememo"));
		assertKept(false);
	}

	@Test
	void ignoresPaymentsFromBeforeTheFirstStart() throws Exception {
		Deposit deposit = deposit(null);
		deposit.timestamp = START - 1;
		unmatched.handle(deposit);
		assertKept(false);
	}

	@Test
	void refundsPaymentsMadeWhileTheBotWasDown() throws Exception {
		create(START + 5000).handle(deposit(null));
		assertRefundedOnce();
	}

	@Test
	void keepsTokensAndContractPaymentsAndTellsTheOperator() throws Exception {
		Deposit deposit = deposit(null);
		deposit.isPlainPayment = false;
		unmatched.handle(deposit);
		assertKept(true);
		assertEquals(1, notices.size());
	}

	@Test
	void doesNotReturnARefundOfAnotherBot() throws Exception {
		unmatched.handle(deposit("Refund of deposit 123"));
		assertKept(true);
	}

	@Test
	void keepsWhatDoesNotCoverTheFee() throws Exception {
		Deposit deposit = deposit(null);
		deposit.amount = UnmatchedDeposits.FEE;
		unmatched.handle(deposit);
		assertKept(true);
	}

	@Test
	void triesAgainIfTheNodeFails() throws Exception {
		nodeWorks = false;
		assertThrows(Exception.class, () -> unmatched.handle(deposit(null)));
		assertKept(false);
		nodeWorks = true;
		unmatched.handle(deposit(null));
		assertRefundedOnce();
	}

	@Test
	void anExpiredRefundIsReportedAndNotRepeated() throws Exception {
		unmatched.handle(deposit(null));
		notices.clear();
		node.chainTime = Long.MAX_VALUE;
		withdrawals.process();

		assertEquals(1, notices.size());
		assertTrue(db.getOpenWithdrawals(SIGNUM).isEmpty());
		assertEquals(0, db.getBalanceTotal(SIGNUM));
		unmatched.handle(deposit(null));
		assertEquals(1, payments.size());
	}

	private static Deposit fresh(String memo, int confirmations) {
		Deposit deposit = deposit(memo);
		deposit.confirmations = confirmations;
		return deposit;
	}

	@Test
	void tellsTheSenderOnceThatARefundWillCome() throws Exception {
		unmatched.handle(fresh(null, 0));
		assertEquals(0, messages.size());

		unmatched.handle(fresh(null, 1));
		unmatched.handle(fresh(null, 2));
		create(START + 5000).handle(fresh(null, 3));
		assertEquals(1, messages.size());
		assertTrue(messages.get(0).startsWith("77: ") && messages.get(0).contains("no memo"), messages.get(0));
		assertKept(false);

		unmatched.handle(fresh(null, 10));
		assertRefundedOnce();
		assertEquals(1, messages.size());
	}

	@Test
	void tellsTheSenderThatTheMemoIsWrong() throws Exception {
		unmatched.handle(fresh("typo", 1));
		assertTrue(messages.get(0).contains("unknown memo"), messages.get(0));
	}

	@Test
	void promisesNoRefundIfThereWillBeNone() throws Exception {
		Deposit owner = fresh(null, 1);
		owner.sender = OWNER;
		Deposit dust = fresh(null, 1);
		dust.amount = UnmatchedDeposits.FEE;
		Deposit token = fresh(null, 1);
		token.isPlainPayment = false;
		Deposit old = fresh(null, 1);
		old.timestamp = START - 1;
		for (Deposit deposit : Arrays.asList(owner, dust, token, old, fresh("testmemo", 1), fresh("alicememo", 1),
				fresh("Refund of deposit 1", 1)))
			unmatched.handle(deposit);
		assertEquals(Collections.emptyList(), messages);
		assertKept(false);
	}

	@Test
	void stillRefundsIfTheMessageCannotBeSent() throws Exception {
		nodeWorks = false;
		unmatched.handle(fresh(null, 1));
		nodeWorks = true;
		unmatched.handle(fresh(null, 10));
		assertRefundedOnce();
	}

	@Test
	void theMessageFitsIntoTwoFeeUnits() throws Exception {
		Deposit deposit = fresh("typo", 1);
		deposit.txid = "18446744073709551615";
		unmatched.handle(deposit);
		int length = messages.get(0).length() - "77: ".length();
		// two units of 184 bytes, minus the transaction itself
		assertTrue(length > 0 && length <= 2 * 184 - 176 - 5, "length " + length);
	}

	private static Deposit small(int confirmations) {
		Deposit deposit = fresh("alicememo", confirmations);
		deposit.amount = 999_999_999;
		deposit.minimum = 1_000_000_000;
		return deposit;
	}

	@Test
	void sendsBackADepositBelowTheMinimum() throws Exception {
		unmatched.handle(small(1));
		assertEquals(1, messages.size());
		assertTrue(messages.get(0).contains("below the minimum of 10 SIGNA"), messages.get(0));

		unmatched.handle(small(10));
		assertEquals(1, payments.size());
		assertTrue(payments.get(0).startsWith("77 gets 989999999, "), payments.get(0));
		assertTrue(payments.get(0).endsWith("below the minimum"), payments.get(0));
	}

	@Test
	void creditsTheMinimumItselfAndDepositsFromBeforeTheFirstStart() {
		assertTrue(unmatched.isTooSmall(999, 1000, START));
		assertFalse(unmatched.isTooSmall(1000, 1000, START));
		assertFalse(unmatched.isTooSmall(999, 1000, START - 1));
	}

	@Test
	void tellsTheOperatorAboutASmallDepositFromATopUpAccount() throws Exception {
		Deposit deposit = small(10);
		deposit.sender = OWNER;
		unmatched.handle(deposit);
		assertKept(true);
		assertEquals(1, notices.size());
	}
}
