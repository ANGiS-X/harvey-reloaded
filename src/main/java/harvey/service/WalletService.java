package harvey.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import harvey.Chain;
import harvey.Database;
import harvey.History;
import harvey.chain.SignumChain;

/** What users can see and do with their own coins. */
public class WalletService {

	/** @param pending a line for each payment that is not confirmed yet */
	public record Balance(Chain chain, long amount, List<String> pending) {
	}

	private final Map<String, Chain> chains;
	private final History history;
	private final int withdrawFee;

	/** @param withdrawFee per thousand */
	public WalletService(Database db, Map<String, Chain> chains, int withdrawFee) {
		this.chains = chains;
		this.withdrawFee = withdrawFee;
		history = new History(db, this::formatAmount);
	}

	public Collection<Chain> getChains() {
		return chains.values();
	}

	/** @return null if there is no such coin */
	public Chain findChain(String name) {
		return chains.get(SignumChain.toTicker(name));
	}

	/** @return 0 if it is not a positive number */
	public long parseAmount(Chain chain, String amount) {
		try {
			return Math.max(0, chain.parse(amount));
		}
		catch (Exception e) {
			return 0;
		}
	}

	/** @return only the coins the user has or is waiting for */
	public List<Balance> getBalances(String user) throws Exception {
		List<Balance> balances = new ArrayList<>();
		for (Chain chain : chains.values()) {
			long amount = chain.getBalance(user);
			List<String> pending = chain.getPending(user);
			if(amount > 0 || !pending.isEmpty())
				balances.add(new Balance(chain, amount, pending));
		}
		return balances;
	}

	public List<String> getHistory(String user, int limit) throws Exception {
		return history.describe(user, limit);
	}

	/**
	 * @param amount null or "0" for everything
	 * @throws Exception with a text for the user if nothing was booked and nothing was sent
	 */
	public void withdraw(String user, Chain chain, String address, String amount) throws Exception {
		chain.withdraw(user, address, "0".equals(amount) ? null : amount, withdrawFee);
	}

	public float getWithdrawFeePercent() {
		return withdrawFee / 10f;
	}

	/** @return null if there is no such coin anymore */
	public String formatAmount(String ticker, long amount) {
		Chain chain = chains.get(ticker);
		return chain == null ? null : chain.format(amount) + " " + chain.getTickerDisplay();
	}
}
