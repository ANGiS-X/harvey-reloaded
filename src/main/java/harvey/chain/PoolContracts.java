package harvey.chain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

import signumj.entity.SignumAddress;
import signumj.entity.SignumID;
import signumj.entity.response.AT;
import signumj.entity.response.Account;
import signumj.entity.response.Asset;
import signumj.entity.response.AssetBalance;
import signumj.service.NodeService;

/** Reads the standard contracts for liquidity (SIP-49) and staking (SIP-45), always from mainnet. */
class PoolContracts {

	static final double ONE_SIGNA = 100_000_000;
	static final String SIGNA = "SIGNA";

	record Token(String name, double factor) {
	}

	/** @param balances by token ID, with 0 for SIGNA, @param activation SIGNA it takes for each transaction */
	record Contract(ByteBuffer memory, Map<Long, Long> balances, double activation) {
		long word(int position) {
			return memory.getLong(position * 8);
		}
	}

	final NodeService service;
	private final Map<Long, Token> tokens = new ConcurrentHashMap<>();

	PoolContracts(Properties conf) {
		service = NodeService.getInstance(conf.getProperty("swap.node", "https://europe.signum.network"));
	}

	/** @param codeIds the known versions, makes sure that we read the memory of the right kind of contract */
	Contract load(String id, List<String> codeIds) throws Exception {
		SignumAddress address = SignumAddress.fromId(id);
		AT contract = service.getAt(address).blockingGet();
		String codeId = contract.getMachineCodeHashId().getID();
		if(!codeIds.contains(codeId))
			throw new Exception("this is another kind or version of contract, with the code " + codeId);

		Account account = service.getAccount(address).blockingGet();
		Map<Long, Long> balances = new HashMap<>();
		balances.put(0L, account.getBalance().longValue());
		for (AssetBalance balance : account.getAssetBalances())
			balances.put(balance.getAssetId().getSignedLongId(), balance.getBalance().longValue());
		return new Contract(ByteBuffer.wrap(contract.getMachineData()).order(ByteOrder.LITTLE_ENDIAN), balances,
				contract.getMinimumActivation().longValue() / ONE_SIGNA);
	}

	/** @param id 0 for SIGNA */
	Token getToken(long id) {
		if(id == 0)
			return new Token(SIGNA, ONE_SIGNA);
		return tokens.computeIfAbsent(id, key -> {
			Asset asset = service.getAsset(SignumID.fromLong(Long.toUnsignedString(key))).blockingGet();
			return new Token(asset.getName(), Math.pow(10, asset.getDecimals()));
		});
	}

	static boolean isSame(String name, String input) {
		return name.equalsIgnoreCase(input)
				|| (name.equals(SIGNA) && SignumChain.toTicker(input).equals(SignumChain.TICKER_SIGNUM));
	}

	/** @return the amount, or NaN if it is not a usable number */
	static double parseAmount(String text) {
		try {
			double amount = Double.parseDouble(text);
			return amount > 0 && amount < 1e12 ? amount : Double.NaN;
		}
		catch (NumberFormatException e) {
			return Double.NaN;
		}
	}

	/** Small values keep 4 digits, because some tokens are worth very little. */
	static String format(double value) {
		if(value > 0 && value < 1)
			return new BigDecimal(value).round(new MathContext(4)).stripTrailingZeros().toPlainString();
		return new DecimalFormat("#,##0.####", DecimalFormatSymbols.getInstance(Locale.ENGLISH)).format(value);
	}
}
