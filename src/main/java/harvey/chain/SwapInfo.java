package harvey.chain;

import java.util.Comparator;
import java.util.List;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.chain.PoolContracts.Contract;
import harvey.chain.PoolContracts.Token;

/**
 * Tells users the prices in the liquidity pools on the blockchain (SIP-49).
 * Harvey does not swap by himself, users do that with their own wallet.
 */
public class SwapInfo {

	private static final String DEFAULT_POOLS = "12678971275568162596;1542430461719358656";
	// both versions used by SignumSwap, they calculate alike and have the same memory
	private static final List<String> POOL_CODES = List.of("2588253152591293552", "5192999337183104486");
	// positions in the memory of the contract
	private static final int TOKEN_X = 1;
	private static final int TOKEN_Y = 2;
	private static final int SWAP_FEE = 6;
	private static final int PLATFORM_FEE = 7;

	private static final String LINK = "https://www.signumswap.com/liquidity-pools/";
	private static final double BIG_IMPACT = 0.05;
	private static final long CACHE_MILLIS = 60_000;

	private static final Logger log = LoggerFactory.getLogger(SwapInfo.class);

	record Reserve(String token, double amount) {
	}

	/** @param fee as a fraction, @param activation SIGNA the contract takes for each swap */
	record Pool(String id, Reserve x, Reserve y, double fee, double activation) {
		boolean has(String token) {
			return PoolContracts.isSame(x.token, token) || PoolContracts.isSame(y.token, token);
		}
	}

	private record Swap(Pool pool, Reserve in, Reserve out, double result) {
	}

	private final Pools<Pool> pools;

	public SwapInfo(Properties conf) {
		this(Pools.parseIds(conf.getProperty("swap.pools", DEFAULT_POOLS)), loadFrom(new PoolContracts(conf)));
	}

	SwapInfo(List<String> ids, Pools.Source<Pool> source) {
		pools = new Pools<>(ids, CACHE_MILLIS, id -> {
			Pool pool = source.load(id);
			if(!(pool.x.amount > 0 && pool.y.amount > 0))
				throw new Exception("the pool is empty");
			return pool;
		});
	}

	private static Pools.Source<Pool> loadFrom(PoolContracts contracts) {
		return id -> {
			Contract contract = contracts.load(id, POOL_CODES);
			return new Pool(id, getReserve(contracts, contract, TOKEN_X), getReserve(contracts, contract, TOKEN_Y),
					(contract.word(SWAP_FEE) + contract.word(PLATFORM_FEE)) / 10_000d, contract.activation());
		};
	}

	private static Reserve getReserve(PoolContracts contracts, Contract contract, int position) {
		long id = contract.word(position);
		Token token = contracts.getToken(id);
		return new Reserve(token.name(), contract.balances().getOrDefault(id, 0L) / token.factor());
	}

	/** @return what one gets, calculated like in the contract: the fee is not paid out, but counts for the reserve */
	static double estimate(double amount, double reserveIn, double reserveOut, double fee) {
		return reserveOut * amount * (1 - fee) / (reserveIn + amount);
	}

	/** @param args the command split at spaces, like swap [AMOUNT] [TICKER] [for TICKER] */
	public String answer(String[] args) {
		String command = args[0];
		try {
			Pools.Result<Pool> result = pools.get();
			List<Pool> all = result.pools();
			if(all.isEmpty())
				return "There are no liquidity pools set up.";

			String usage = "I know the prices of these pairs: " + String.join(", ", all.stream().map(SwapInfo::getPair).toList())
					+ ". Try `" + command + "` or " + getExample(all, command);

			if(args.length == 1)
				return describe(all, command);

			if(args.length == 2) {
				List<Pool> found = all.stream().filter(pool -> pool.has(args[1])).toList();
				if(found.isEmpty())
					return result.isComplete() ? usage : unavailable();
				return describe(found, command);
			}

			double amount = PoolContracts.parseAmount(args[1]);
			if(args.length != 5 || Double.isNaN(amount) || !args[3].equalsIgnoreCase("for"))
				return usage;
			// the best one, if there are several pools for the same pair
			return all.stream().filter(pool -> pool.has(args[2]) && pool.has(args[4]) && !isSameToken(pool, args[2], args[4]))
					.map(pool -> calculate(pool, amount, args[2]))
					.max(Comparator.comparingDouble(Swap::result))
					.map(swap -> describeSwap(swap, amount))
					.orElse(result.isComplete() ? usage : unavailable());
		}
		catch (Exception e) {
			log.warn("could not read the liquidity pools: {}", e.toString());
			return unavailable();
		}
	}

	private static String unavailable() {
		return "I can't reach the liquidity pool right now, please try again later.";
	}

	private static boolean isSameToken(Pool pool, String one, String other) {
		return PoolContracts.isSame(pool.x.token, one) == PoolContracts.isSame(pool.x.token, other);
	}

	private static Swap calculate(Pool pool, double amount, String from) {
		boolean isFromX = PoolContracts.isSame(pool.x.token, from);
		Reserve in = isFromX ? pool.x : pool.y;
		Reserve out = isFromX ? pool.y : pool.x;
		return new Swap(pool, in, out, estimate(amount, in.amount, out.amount, pool.fee));
	}

	private static String getPair(Pool pool) {
		return pool.x.token + "/" + pool.y.token;
	}

	private static String describePrice(Reserve one, Reserve other) {
		return "**1 " + one.token + " = " + format(other.amount / one.amount) + " " + other.token + "**";
	}

	private static String getExample(List<Pool> pools, String command) {
		return "`" + command + " 10 " + pools.get(0).x.token + " for " + pools.get(0).y.token + "`";
	}

	private static String describe(List<Pool> pools, String command) {
		String example = getExample(pools, command);
		return pools.size() == 1 ? describePool(pools.get(0), example) : describeAll(pools, example);
	}

	private static String describeAll(List<Pool> pools, String example) {
		StringBuilder text = new StringBuilder();
		for (Pool pool : pools)
			text.append(describePrice(pool.y, pool.x)).append(", [").append(getPair(pool)).append("](")
					.append(LINK).append(pool.id).append(")\n");
		return text + "\nSee what you would get: " + example;
	}

	private static String describePool(Pool pool, String example) {
		return describePrice(pool.y, pool.x) + "\n" + describePrice(pool.x, pool.y) + "\n"
				+ "The pool holds " + format(pool.x.amount) + " " + pool.x.token + " and "
				+ format(pool.y.amount) + " " + pool.y.token + ".\n\n"
				+ "See what you would get: " + example + "\n"
				+ "Swap with your own wallet: " + LINK + pool.id;
	}

	private static String describeSwap(Swap swap, double amount) {
		double impact = 1 - swap.result / (amount * swap.out.amount / swap.in.amount);

		String text = "**" + format(amount) + " " + swap.in.token + "** would give you about **"
				+ format(swap.result) + " " + swap.out.token + "**.\n"
				+ "The contract also takes " + format(swap.pool.activation) + " SIGNA for each swap, plus the network fee.\n";
		if(impact > BIG_IMPACT)
			text += "⚠️ This is " + Math.round(impact * 100) + " % worse than the current price, because the pool is small.\n";
		return text + "\nNothing was swapped. To do it, `!withdraw` to your own wallet and go to " + LINK + swap.pool.id;
	}

	private static String format(double value) {
		return PoolContracts.format(value);
	}
}
