package harvey.chain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.chain.PoolContracts.Contract;
import harvey.chain.PoolContracts.Token;
import signumj.entity.SignumAddress;
import signumj.entity.response.Transaction;

/**
 * Tells users what staking in the contracts on the blockchain brings (SIP-45).
 * Harvey does not stake by himself, because staked coins can be locked.
 */
public class StakingInfo {

	private static final String DEFAULT_POOLS = "13420738867631717395";
	private static final List<String> POOL_CODES = List.of("3735293229655148902");
	// positions in the memory of the contract
	private static final int PLEDGE_TOKEN = 2;
	private static final int YIELD_TOKEN = 4;
	private static final int EXPIRY_BLOCK = 8;
	private static final int MINIMUM = 9;
	private static final int LOCK_MINUTES = 16;

	private static final String LINK = "https://www.signumswap.com/staking-pools/";
	private static final long DAY = 24 * 60 * 60 * 1000L;
	private static final int AVERAGE_DAYS = 7;
	private static final int MAX_TRANSACTIONS = 100;
	private static final long CACHE_MILLIS = 10 * 60_000;

	private static final Logger log = LoggerFactory.getLogger(StakingInfo.class);

	/**
	 * @param staked and minimum in the token, perDay and activation in SIGNA
	 * @param yieldToken paid in addition, null if none
	 * @param expiryBlock 0 if it does not end
	 */
	record Pool(String id, String token, double staked, double perDay, double minimum, double lockDays,
			double activation, String yieldToken, long expiryBlock) {
	}

	private final Pools<Pool> pools;

	public StakingInfo(Properties conf) {
		this(Pools.parseIds(conf.getProperty("staking.pools", DEFAULT_POOLS)), loadFrom(new PoolContracts(conf)));
	}

	StakingInfo(List<String> ids, Pools.Source<Pool> source) {
		pools = new Pools<>(ids, CACHE_MILLIS, source);
	}

	private static Pools.Source<Pool> loadFrom(PoolContracts contracts) {
		return id -> load(contracts, id);
	}

	private static Pool load(PoolContracts contracts, String id) throws Exception {
		Contract contract = contracts.load(id, POOL_CODES);
		long tokenId = contract.word(PLEDGE_TOKEN);
		Token token = contracts.getToken(tokenId);
		long yieldId = contract.word(YIELD_TOKEN);

		SignumAddress address = SignumAddress.fromId(id);
		long now = System.currentTimeMillis();
		long oldest = now;
		Map<Long, Double> payouts = new HashMap<>();
		for (Transaction tx : contracts.service.getAccountTransactions(address, 0, MAX_TRANSACTIONS - 1, false).blockingGet()) {
			long time = tx.getTimestamp().getAsInstant().toEpochMilli();
			oldest = Math.min(oldest, time);
			boolean isPayout = tx.getType() == 2 && tx.getSubtype() == 8
					&& tx.getSender().getSignedLongId() == address.getSignedLongId();
			if(isPayout)
				payouts.merge(time, tx.getAmount().longValue() / PoolContracts.ONE_SIGNA, Double::sum);
		}
		return new Pool(id, token.name(), contract.balances().getOrDefault(tokenId, 0L) / token.factor(),
				averagePerDay(payouts, oldest, now), contract.word(MINIMUM) / token.factor(),
				contract.word(LOCK_MINUTES) / (24 * 60d), contract.activation(),
				yieldId == 0 ? null : contracts.getToken(yieldId).name(), contract.word(EXPIRY_BLOCK));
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

	/** @param args the command split at spaces, like staking [AMOUNT] [TICKER] */
	public String answer(String[] args) {
		String command = args[0];
		try {
			Pools.Result<Pool> result = pools.get();
			List<Pool> all = result.pools();
			if(all.isEmpty())
				return "There are no staking pools set up.";

			List<String> tokens = all.stream().map(Pool::token).distinct().toList();
			String usage = "I can tell what staking brings for " + String.join(", ", tokens) + ". Try `" + command + "` or " + getExample(all.get(0), command);

			if(args.length == 1)
				return all.size() == 1 ? describePool(all.get(0), command) : describeAll(all, command);

			double amount = PoolContracts.parseAmount(args[1]);
			boolean isAmount = !Double.isNaN(amount);
			boolean isValid = args.length == 2 ? !isAmount || (tokens.size() == 1 && result.isComplete()) : args.length == 3 && isAmount;
			if(!isValid)
				return usage;

			String ticker = args.length == 3 ? args[2] : isAmount ? tokens.get(0) : args[1];
			List<String> answers = all.stream().filter(pool -> PoolContracts.isSame(pool.token, ticker))
					.map(pool -> isAmount ? describeStake(pool, amount) : describePool(pool, command)).toList();
			if(answers.isEmpty())
				return result.isComplete() ? usage : unavailable();
			return String.join("\n\n", answers);
		}
		catch (Exception e) {
			log.warn("could not read the staking pools: {}", e.toString());
			return unavailable();
		}
	}

	private static String unavailable() {
		return "I can't reach the staking pool right now, please try again later.";
	}

	private static String getExample(Pool pool, String command) {
		return "`" + command + " 5000 " + pool.token + "`";
	}

	private static String describeAll(List<Pool> pools, String command) {
		StringBuilder text = new StringBuilder();
		for (Pool pool : pools)
			text.append("**").append(pool.token).append("**: about ").append(format(pool.perDay)).append(" SIGNA a day for ")
					.append(format(pool.staked)).append(" staked, ").append(describeLock(pool)).append(", [open](")
					.append(LINK).append(pool.id).append(")\n");
		return text + "\nThe payouts are the average of the last days and can change or stop at any time.\n"
				+ "See what you would get: " + getExample(pools.get(0), command);
	}

	private static String describeStake(Pool pool, double amount) {
		if(amount < pool.minimum)
			return "You need to stake at least " + format(pool.minimum) + " " + pool.token + " to get a share.";
		return "Staking **" + format(amount) + " " + pool.token + "** would give you about **"
				+ format(pool.perDay * amount / (pool.staked + amount)) + " SIGNA** per day.\n"
				+ describeRisk(pool) + "\nStake with your own wallet: " + LINK + pool.id;
	}

	private static String describePool(Pool pool, String command) {
		return "The pool pays about **" + format(pool.perDay) + " SIGNA** a day to everyone who stakes " + pool.token + ".\n\n"
				+ "• **Staked so far:** " + format(pool.staked) + " " + pool.token + "\n"
				+ "• **You need:** at least " + format(pool.minimum) + " " + pool.token + ", and "
				+ format(pool.activation) + " SIGNA for the contract\n\n"
				+ describeRisk(pool) + "\n"
				+ "See what you would get: " + getExample(pool, command) + "\n"
				+ "Stake with your own wallet: " + LINK + pool.id;
	}

	private static String describeLock(Pool pool) {
		return pool.lockDays > 0 ? "locked for " + Math.max(1, Math.round(pool.lockDays)) + " days" : "not locked";
	}

	private static String describeRisk(Pool pool) {
		return "Your " + pool.token + " are **" + describeLock(pool) + "**"
				+ (pool.lockDays > 0 ? ", which start again if you add more." : ".")
				+ " The payout is the average of the last days and can change or stop at any time.\n"
				+ (pool.yieldToken != null ? "The pool can also pay " + pool.yieldToken + ", which is not counted here.\n" : "")
				+ (pool.expiryBlock != 0 ? "The pool ends at block " + pool.expiryBlock + ".\n" : "");
	}

	private static String format(double value) {
		return PoolContracts.format(value);
	}
}
