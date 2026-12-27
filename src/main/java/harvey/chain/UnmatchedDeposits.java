package harvey.chain;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.Database;
import harvey.Database.Booking;

/**
 * Sends deposits back that cannot be assigned to a user, because their memo is
 * missing or unknown.
 */
class UnmatchedDeposits {

	/** What the sender pays for a refund, in NQT */
	static final long FEE = 10_000_000;
	/** More than for normal deposits, because the coins leave the wallet again */
	static final int CONFIRMATIONS = 10;
	static final String REFUND_MESSAGE = "Refund of deposit ";

	static class Deposit {
		String txid;
		String ticker;
		long sender;
		long amount;
		/** null if missing or not readable */
		String memo;
		/** false for tokens and payments made by contracts */
		boolean isPlainPayment = true;
		int confirmations;
		/** Signum time */
		long timestamp;
	}

	interface Payer {
		byte[] sign(long recipient, long amount, String message) throws Exception;
	}

	/** Payments before this time may have been settled by hand and are not touched */
	private static final String START = "refunds.start";
	private static final String USER_PREFIX = "deposit:";

	private static final Logger log = LoggerFactory.getLogger(UnmatchedDeposits.class);

	private final Database db;
	private final SignumWithdrawals withdrawals;
	private final Payer payer;
	private final Set<Long> topUpAccounts;
	private final Consumer<String> operator;
	private final long start;
	private final Set<String> logged = new HashSet<>();

	/** @param now current Signum time */
	UnmatchedDeposits(Database db, SignumWithdrawals withdrawals, Payer payer, Set<Long> topUpAccounts,
			Consumer<String> operator, long now) throws Exception {
		this.db = db;
		this.withdrawals = withdrawals;
		this.payer = payer;
		this.topUpAccounts = topUpAccounts;
		this.operator = operator;

		if(db.getMisc(START) == null)
			db.setMisc(START, Long.toString(now));
		// fails here if it could not be stored
		start = Long.parseLong(db.getMisc(START));
	}

	/** @return true if a withdrawal is a refund and does not belong to a user */
	static boolean isRefund(String user) {
		return user.startsWith(USER_PREFIX);
	}

	/** To be called regularly for every deposit without a user, until it is recorded. */
	void handle(Deposit deposit) throws Exception {
		if(logged.add(deposit.txid))
			log.info("deposit {} has no user associated, memo {}", deposit.txid, deposit.memo);

		if(deposit.timestamp < start || deposit.confirmations < CONFIRMATIONS
				|| db.isTransactionRecorded(deposit.ticker, deposit.txid))
			return;

		List<String> memoTickers = deposit.memo == null ? Collections.emptyList() : db.getAddressTickers(deposit.memo);
		if(memoTickers.contains(deposit.ticker))
			return; // it does have a user, who could just not be read

		if(topUpAccounts.contains(deposit.sender))
			keep(deposit, null);
		else if(deposit.memo != null && deposit.memo.startsWith(REFUND_MESSAGE))
			keep(deposit, "it is a refund itself");
		else if(!memoTickers.isEmpty())
			keep(deposit, "its memo is for " + memoTickers);
		else if(!deposit.isPlainPayment)
			keep(deposit, "it is a token or was sent by a contract");
		else if(deposit.amount <= FEE)
			keep(deposit, null);
		else
			refund(deposit);
	}

	private void keep(Deposit deposit, String reason) throws Exception {
		db.book(deposit.txid, new Booking(USER_PREFIX + deposit.txid, deposit.ticker, 0));
		log.info("deposit {} stays in the wallet", deposit.txid);
		if(reason != null)
			operator.accept("Deposit " + deposit.txid + " (" + deposit.ticker + ") has no user and was not refunded, because "
					+ reason + ". Please check it.");
	}

	private void refund(Deposit deposit) throws Exception {
		String problem = deposit.memo == null ? "memo missing" : "memo unknown";
		byte[] signedTx = payer.sign(deposit.sender, deposit.amount - FEE, REFUND_MESSAGE + deposit.txid + ": " + problem);
		withdrawals.startRefund(USER_PREFIX + deposit.txid, deposit.ticker, deposit.txid, signedTx);

		String refundId = SignumWithdrawals.getTransactionId(signedTx);
		log.info("deposit {} is refunded with {}", deposit.txid, refundId);
		operator.accept("Deposit " + deposit.txid + " was sent back, " + problem + ". Refund: " + refundId);
	}
}
