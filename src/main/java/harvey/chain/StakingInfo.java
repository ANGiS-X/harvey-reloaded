package harvey.chain;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import signumj.entity.SignumAddress;
import signumj.entity.response.Transaction;
import signumj.service.NodeService;

/**
 * Tells users what staking TRT in the contract on the blockchain brings (SIP-45).
 * Harvey does not stake by himself, because staked coins are locked.
 */
public class StakingInfo {

	private static final String POOL = "13420738867631717395";
	private static final String POOL_CODE = "3735293229655148902";
	// positions in the memory of the contract
	private static final int PLEDGE_TOKEN = 2;
	private static final int MINIMUM = 9;
	private static final int LOCK_MINUTES = 16;

	private static final String LINK = "https://www.signumswap.com/staking-pools/" + POOL;
	private static final long DAY = 24 * 60 * 60 * 1000L;
	private static final int AVERAGE_DAYS = 7;
	private static final int MAX_TRANSACTIONS = 100;
	private static final long CACHE_MILLIS = 10 * 60_000;

	private static final Logger log = LoggerFactory.getLogger(StakingInfo.class);

	/** Amounts in TRT, except for perDay and activation in SIGNA */
	record Pool(double staked, double perDay, double minimum, double lockDays, double activation) {
	}

	interface Source {
		Pool load() throws Exception;
	}

	private final Source source;
	private Pool cached;
	private long cachedAt;

	/** Always from mainnet, also for a test bot. */
	public StakingInfo(Properties conf) {
		this(loadFrom(SwapInfo.getNode(conf)));
	}

	StakingInfo(Source source) {
		this.source = source;
	}

	private static Source loadFrom(NodeService service) {
		return () -> load(service);
	}

	private static Pool load(NodeService service) throws Exception {
		SignumAddress address = SignumAddress.fromId(POOL);
		SwapInfo.Contract contract = SwapInfo.loadContract(service, address, POOL_CODE);
		ByteBuffer memory = contract.memory();
		if(!Long.toUnsignedString(memory.getLong(PLEDGE_TOKEN * 8)).equals(SwapInfo.TRT_ID))
			throw new Exception("this is not the TRT staking pool");

		long now = System.currentTimeMillis();
		long oldest = now;
		Map<Long, Double> payouts = new HashMap<>();
		for (Transaction tx : service.getAccountTransactions(address, 0, MAX_TRANSACTIONS - 1, false).blockingGet()) {
			long time = tx.getTimestamp().getAsInstant().toEpochMilli();
			oldest = Math.min(oldest, time);
			boolean isPayout = tx.getType() == 2 && tx.getSubtype() == 8
					&& tx.getSender().getSignedLongId() == address.getSignedLongId();
			if(isPayout)
				payouts.merge(time, tx.getAmount().longValue() / SwapInfo.ONE_SIGNA, Double::sum);
		}
		return new Pool(contract.trt(), averagePerDay(payouts, oldest, now), memory.getLong(MINIMUM * 8) / SwapInfo.TRT_FACTOR,
				memory.getLong(LOCK_MINUTES * 8) / (24 * 60d), contract.activation());
	}

	/**
	 * @param payouts SIGNA by time in milliseconds
	 * @param oldest time since when all payouts are known
	 */
	static double averagePerDay(Map<Long, Double> payouts, long oldest, long now) {
		long span = Math.max(DAY, Math.min(AVERAGE_DAYS * DAY, now - oldest));
		double sum = 0;
		for (Map.Entry<Long, Double> payout : payouts.entrySet()) {
			if(payout.getKey() >= now - span)
				sum += payout.getValue();
		}
		return sum * DAY / span;
	}

	private synchronized Pool getPool() throws Exception {
		long now = System.currentTimeMillis();
		if(cached == null || now - cachedAt > CACHE_MILLIS) {
			cached = source.load();
			cachedAt = now;
		}
		return cached;
	}

	/** @param args the command split at spaces, like staking [AMOUNT [TRT]] */
	public String answer(String[] args) {
		String command = args[0];
		String usage = "I can tell what staking TRT brings, try `" + command + "` or `" + command + " 5000 TRT`";
		double amount = 0;
		if(args.length > 1) {
			try {
				amount = Double.parseDouble(args[1]);
			}
			catch (NumberFormatException e) {
				return usage;
			}
			if(!(amount > 0 && amount < 1e12) || args.length > 3 || (args.length == 3 && !SwapInfo.isTrt(args[2])))
				return usage;
		}

		try {
			Pool pool = getPool();
			if(args.length == 1)
				return describePool(pool, command);
			if(amount < pool.minimum)
				return "You need to stake at least " + SwapInfo.format(pool.minimum) + " TRT to get a share.";
			return "Staking **" + SwapInfo.format(amount) + " TRT** would give you about **"
					+ SwapInfo.format(pool.perDay * amount / (pool.staked + amount)) + " SIGNA** per day.\n"
					+ describeRisk(pool) + "\nStake with your own wallet: " + LINK;
		}
		catch (Exception e) {
			log.warn("could not read the staking pool: {}", e.toString());
			return "I can't reach the staking pool right now, please try again later.";
		}
	}

	private static String describePool(Pool pool, String command) {
		return "The pool pays about **" + SwapInfo.format(pool.perDay) + " SIGNA** a day to everyone who stakes TRT.\n"
				+ "Staked so far: " + SwapInfo.format(pool.staked) + " TRT\n"
				+ "You need at least " + SwapInfo.format(pool.minimum) + " TRT, and "
				+ SwapInfo.format(pool.activation) + " SIGNA for the contract.\n"
				+ describeRisk(pool) + "\n"
				+ "See what you would get: `" + command + " 5000 TRT`\n"
				+ "Stake with your own wallet: " + LINK;
	}

	private static String describeRisk(Pool pool) {
		return "Your TRT are **locked for " + Math.round(pool.lockDays) + " days**, which start again if you add more."
				+ " The payout is the average of the last days and can change or stop at any time.\n";
	}
}
