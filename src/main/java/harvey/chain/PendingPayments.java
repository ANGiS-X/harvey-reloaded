package harvey.chain;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;

import harvey.Database;

/** Deposits and withdrawals the network has not confirmed enough yet, to show them to their users. */
class PendingPayments {

	static class Deposit {
		final String txid;
		final String user;
		final String ticker;
		final long amount;
		final int confirmations;

		Deposit(String txid, String user, String ticker, long amount, int confirmations) {
			this.txid = txid;
			this.user = user;
			this.ticker = ticker;
			this.amount = amount;
			this.confirmations = confirmations;
		}
	}

	private final Database db;
	private final int nconfs;
	private List<Deposit> deposits = new ArrayList<>();

	PendingPayments(Database db, int nconfs) {
		this.db = db;
		this.nconfs = nconfs;
	}

	/** Replaces all deposits, so that one that vanished from the network is not shown forever. */
	synchronized void setDeposits(List<Deposit> found) {
		deposits = new ArrayList<>(found);
	}

	/** To be called when a deposit is credited, so that it does not show up twice. */
	synchronized void removeDeposit(String txid) {
		deposits.removeIf(deposit -> deposit.txid.equals(txid));
	}

	/** @return a line for each payment of the user, empty if there is none */
	synchronized List<String> describe(String user, String ticker, LongFunction<String> format) throws Exception {
		List<String> lines = new ArrayList<>();
		for (Deposit deposit : deposits) {
			if(deposit.user.equals(user) && deposit.ticker.equals(ticker))
				lines.add("⏳ +" + format.apply(deposit.amount) + " deposit, "
						+ Math.max(0, deposit.confirmations) + " of " + nconfs + " confirmations");
		}
		for (long amount : db.getOpenWithdrawalAmounts(user, ticker))
			lines.add("⏳ -" + format.apply(amount) + " withdrawal, being confirmed");
		return lines;
	}
}
