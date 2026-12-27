package harvey.chain;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import signumj.entity.SignumAddress;
import signumj.entity.response.AT;
import signumj.entity.response.Account;
import signumj.entity.response.AssetBalance;
import signumj.service.NodeService;

/**
 * Tells users what the SIGNA/TRT liquidity pool on the blockchain offers (SIP-49).
 * Harvey does not swap by himself, users do that with their own wallet.
 */
public class SwapInfo {

	static final String POOL = "12678971275568162596";
	private static final String POOL_CODE = "5192999337183104486";
	static final String TRT_ID = "12402415494995249540";
	static final double TRT_FACTOR = 10_000;
	static final double ONE_SIGNA = 100_000_000;
	// positions in the memory of the contract
	private static final int TOKEN_X = 1;
	private static final int TOKEN_Y = 2;
	private static final int SWAP_FEE = 6;
	private static final int PLATFORM_FEE = 7;

	private static final String LINK = "https://www.signumswap.com/liquidity-pools/" + POOL;
	private static final String TRT = "TRT";
	private static final double BIG_IMPACT = 0.05;
	private static final long CACHE_MILLIS = 60_000;

	private static final Logger log = LoggerFactory.getLogger(SwapInfo.class);

	/** @param fee as a fraction, @param activation SIGNA the contract takes for each swap */
	record Pool(double signa, double trt, double fee, double activation) {
	}

	interface Source {
		Pool load() throws Exception;
	}

	private final Source source;
	private Pool cached;
	private long cachedAt;

	/** Prices are always from mainnet, also for a test bot. */
	public SwapInfo(Properties conf) {
		this(loadFrom(getNode(conf)));
	}

	SwapInfo(Source source) {
		this.source = source;
	}

	static NodeService getNode(Properties conf) {
		return NodeService.getInstance(conf.getProperty("swap.node", "https://europe.signum.network"));
	}

	private static Source loadFrom(NodeService service) {
		return () -> load(service);
	}

	/** @param signa and trt what the contract holds, @param activation SIGNA it takes for each transaction */
	record Contract(ByteBuffer memory, double signa, double trt, double activation) {
	}

	/** @param codeId makes sure that we read the memory of the right kind of contract */
	static Contract loadContract(NodeService service, SignumAddress address, String codeId) throws Exception {
		AT contract = service.getAt(address).blockingGet();
		if(!contract.getMachineCodeHashId().getID().equals(codeId))
			throw new Exception("unexpected contract code");

		Account account = service.getAccount(address).blockingGet();
		double trt = 0;
		for (AssetBalance balance : account.getAssetBalances()) {
			if(balance.getAssetId().getID().equals(TRT_ID))
				trt = balance.getBalance().longValue() / TRT_FACTOR;
		}
		return new Contract(ByteBuffer.wrap(contract.getMachineData()).order(ByteOrder.LITTLE_ENDIAN),
				account.getBalance().longValue() / ONE_SIGNA, trt, contract.getMinimumActivation().longValue() / ONE_SIGNA);
	}

	private static Pool load(NodeService service) throws Exception {
		Contract contract = loadContract(service, SignumAddress.fromId(POOL), POOL_CODE);
		ByteBuffer memory = contract.memory;
		if(memory.getLong(TOKEN_X * 8) != 0
				|| !Long.toUnsignedString(memory.getLong(TOKEN_Y * 8)).equals(TRT_ID))
			throw new Exception("this is not the SIGNA/TRT pool");
		return new Pool(contract.signa, contract.trt,
				(memory.getLong(SWAP_FEE * 8) + memory.getLong(PLATFORM_FEE * 8)) / 10_000d,
				contract.activation);
	}

	private synchronized Pool getPool() throws Exception {
		long now = System.currentTimeMillis();
		if(cached == null || now - cachedAt > CACHE_MILLIS) {
			Pool pool = source.load();
			if(!(pool.signa > 0 && pool.trt > 0))
				throw new Exception("the pool is empty");
			cached = pool;
			cachedAt = now;
		}
		return cached;
	}

	/** @return what one gets, calculated like in the contract: the fee is not paid out, but counts for the reserve */
	static double estimate(double amount, double reserveIn, double reserveOut, double fee) {
		return reserveOut * amount * (1 - fee) / (reserveIn + amount);
	}

	/** @param args the command split at spaces, like swap [AMOUNT] [TICKER] [for TICKER] */
	public String answer(String[] args) {
		String command = args[0];
		String usage = "I know the price of SIGNA and TRT, try `" + command + "` or `" + command + " 10 SIGNA for TRT`";

		boolean isEstimate = args.length == 5;
		double amount = 0;
		boolean fromSigna = false;
		if(isEstimate) {
			try {
				amount = Double.parseDouble(args[1]);
			}
			catch (NumberFormatException e) {
				return usage;
			}
			fromSigna = isSigna(args[2]);
			boolean isValid = amount > 0 && amount < 1e12 && args[3].equalsIgnoreCase("for")
					&& (fromSigna ? isTrt(args[4]) : isTrt(args[2]) && isSigna(args[4]));
			if(!isValid)
				return usage;
		}
		else if(args.length > 2 || (args.length == 2 && !isSigna(args[1]) && !isTrt(args[1])))
			return usage;

		try {
			Pool pool = getPool();
			return isEstimate ? describeSwap(pool, amount, fromSigna) : describePrices(pool, command);
		}
		catch (Exception e) {
			log.warn("could not read the liquidity pool: {}", e.toString());
			return "I can't reach the liquidity pool right now, please try again later.";
		}
	}

	private static boolean isSigna(String ticker) {
		return SignumChain.toTicker(ticker).equals(SignumChain.TICKER_SIGNUM);
	}

	static boolean isTrt(String ticker) {
		return ticker.equalsIgnoreCase(TRT);
	}

	private static String describePrices(Pool pool, String command) {
		return "**1 TRT = " + format(pool.signa / pool.trt) + " SIGNA**\n"
				+ "**1 SIGNA = " + format(pool.trt / pool.signa) + " TRT**\n"
				+ "The pool holds " + format(pool.signa) + " SIGNA and " + format(pool.trt) + " TRT.\n\n"
				+ "See what you would get: `" + command + " 10 SIGNA for TRT`\n"
				+ "Swap with your own wallet: " + LINK;
	}

	private static String describeSwap(Pool pool, double amount, boolean fromSigna) {
		double in = fromSigna ? pool.signa : pool.trt;
		double out = fromSigna ? pool.trt : pool.signa;
		double result = estimate(amount, in, out, pool.fee);
		double impact = 1 - result / (amount * out / in);

		String text = "**" + format(amount) + (fromSigna ? " SIGNA" : " TRT") + "** would give you about **"
				+ format(result) + (fromSigna ? " TRT" : " SIGNA") + "**.\n"
				+ "The contract also takes " + format(pool.activation) + " SIGNA for each swap, plus the network fee.\n";
		if(impact > BIG_IMPACT)
			text += "⚠️ This is " + Math.round(impact * 100) + " % worse than the current price, because the pool is small.\n";
		return text + "\nNothing was swapped. To do it, `withdraw` to your own wallet and go to " + LINK;
	}

	static String format(double value) {
		return new DecimalFormat("#,##0.####", DecimalFormatSymbols.getInstance(Locale.ENGLISH)).format(value);
	}
}
