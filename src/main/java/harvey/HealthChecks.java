package harvey;

import java.util.Collection;
import java.util.Properties;

import harvey.chain.SignumChain;
import net.dv8tion.jda.api.JDA;

/** What the {@link Monitor} looks after. */
class HealthChecks {

	private static final long MINUTE = 60_000;

	static void addTo(Monitor monitor, Properties conf, Database db, JDA jda, SignumChain signum,
			Collection<Chain> signumChains) {
		long started = System.currentTimeMillis();

		monitor.addCheck("Discord connection", 10, () -> jda.getStatus() == JDA.Status.CONNECTED ? null
				: "Not connected to Discord, status is " + jda.getStatus() + ".");
		monitor.addCheck("Signum updates", 0, () -> updateProblem(
				Math.max(started, signum.getLastUpdate()), System.currentTimeMillis()));
		monitor.addCheck("Signum node", 0, () -> blockProblem(signum.getLastBlockTime(), System.currentTimeMillis()));
		monitor.addCheck("Withdrawals", 0, () -> withdrawalProblem(signum.countDelayedWithdrawals()));

		for (Chain chain : signumChains) {
			String ticker = chain.getTicker();
			String allowed = conf.getProperty("monitor.allowedShortfall." + ticker, "0").trim();
			long allowedAmount;
			try {
				allowedAmount = Double.parseDouble(allowed) == 0 ? 0 : chain.parse(allowed);
			}
			catch (Exception e) {
				throw new IllegalArgumentException("monitor.allowedShortfall." + ticker + " is not a number: " + allowed);
			}
			// the grace time covers balances that change while they are compared
			monitor.addCheck(ticker + " coverage", 5, () -> signum.getLastUpdate() == 0 ? null
					: coverageProblem(chain, db.getBalanceTotal(ticker), allowedAmount));
		}
	}

	static String updateProblem(long lastUpdate, long now) {
		long minutes = (now - lastUpdate) / MINUTE;
		return minutes < 15 ? null : "Deposits and balances were not updated for " + minutes
				+ " minutes. Either no Signum node can be reached or a transaction cannot be processed, see the log.";
	}

	static String blockProblem(long lastBlockTime, long now) {
		if(lastBlockTime == 0)
			return null;
		long minutes = (now - lastBlockTime) / MINUTE;
		return minutes < 60 ? null : "The latest block of the Signum node is " + minutes
				+ " minutes old. The node is probably out of sync.";
	}

	static String withdrawalProblem(int delayed) {
		return delayed == 0 ? null : delayed + " withdrawal(s) are not final after 90 minutes."
				+ " They are sent again automatically and refunded if they expire.";
	}

	static String coverageProblem(Chain chain, long owed, long allowed) {
		long wallet = chain.getWalletBalance();
		long missing = owed - wallet;
		return missing <= allowed ? null : "The wallet holds less than the users own: " + chain.format(wallet) + " "
				+ chain.getTickerDisplay() + " in the wallet, " + chain.format(owed) + " in the database, "
				+ chain.format(missing) + " missing.";
	}
}
