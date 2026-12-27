package harvey.chain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import harvey.Database;

/**
 * The tokens on the Signum blockchain that users can deposit and tip, from the setting SIGNUM.tokens.
 * Balances are stored by ticker, so a ticker must never change its token while users hold it.
 */
class SignumTokens {

	private static final String SAVED = "token.";
	private static final List<String> RESERVED = Arrays.asList("SIGNUM", "SIGNA", "BURST", "TSIGNA");

	record Spec(String ticker, String id, int decimals) {
	}

	interface Decimals {
		int get(String id) throws Exception;
	}

	/** @return the tokens Harvey had before they could be configured */
	static List<Spec> getDefaults(boolean isTestnet) {
		if(isTestnet)
			return Arrays.asList(new Spec("TRT", "13868324881938171674", 4));
		return Arrays.asList(
				new Spec("TRT", "12402415494995249540", 4),
				new Spec("TMG", "11955007191311588286", 2),
				new Spec("SPACE", "10361645263074805285", 2),
				new Spec("CLMSI", "10564927423159412675", 4),
				new Spec("CSLICE", "13848459226087369532", 4),
				new Spec("PIZZA", "2742339563614125644", 5));
	}

	/**
	 * @param setting like TICKER:ID;TICKER:ID, null for the defaults
	 * @param node asked for the decimals of tokens that are not in the defaults
	 */
	static List<Spec> parse(String setting, boolean isTestnet, Decimals node) throws Exception {
		List<Spec> defaults = getDefaults(isTestnet);
		if(setting == null)
			return defaults;

		List<Spec> specs = new ArrayList<>();
		for (String entry : setting.split(";")) {
			if(entry.isBlank())
				continue;
			String[] parts = entry.trim().split("\\s*:\\s*");
			if(parts.length != 2 || !parts[1].matches("\\d{1,20}"))
				throw new IllegalArgumentException("SIGNUM.tokens: '" + entry.trim() + "' is not like TICKER:ID");
			String ticker = parts[0].toUpperCase();
			String id = parts[1];
			// names on the blockchain have up to 10 characters, and only digits would look like an amount
			if(!ticker.matches("[A-Z0-9]{1,10}") || ticker.matches("\\d+") || RESERVED.contains(ticker))
				throw new IllegalArgumentException("SIGNUM.tokens: " + ticker
						+ " cannot be used, take up to 10 letters and digits that are not a name of SIGNA");
			if(specs.stream().anyMatch(spec -> spec.ticker.equals(ticker) || spec.id.equals(id)))
				throw new IllegalArgumentException("SIGNUM.tokens: " + entry.trim() + " is there twice");

			Spec known = defaults.stream().filter(spec -> spec.id.equals(id)).findAny().orElse(null);
			int decimals = known != null ? known.decimals : node.get(id);
			if(decimals < 0 || decimals > 8)
				throw new IllegalArgumentException("SIGNUM.tokens: " + ticker + " has " + decimals + " decimals, only 0 to 8 work");
			specs.add(new Spec(ticker, id, decimals));
		}
		return specs;
	}

	/**
	 * Refuses a ticker if users hold something else with the same name, and remembers the tokens for the next time.
	 *
	 * @param operator is told about tokens that users hold, but which are not set anymore
	 */
	static void check(Database db, List<Spec> specs, boolean isTestnet, Consumer<String> operator) throws Exception {
		Map<String, String> known = new LinkedHashMap<>();
		for (Spec spec : getDefaults(isTestnet))
			known.put(spec.ticker, spec.id);
		known.putAll(db.getMiscValues(SAVED));

		for (Spec spec : specs) {
			if(!spec.id.equals(known.get(spec.ticker)) && db.getBalanceTotal(spec.ticker) != 0) {
				throw new IllegalArgumentException("SIGNUM.tokens: users already have balances in another " + spec.ticker
						+ (known.containsKey(spec.ticker) ? " with the ID " + known.get(spec.ticker) : "")
						+ ", choose another ticker for " + spec.id);
			}
		}
		for (Spec spec : specs) {
			db.setMisc(SAVED + spec.ticker, spec.id);
			known.remove(spec.ticker);
		}
		for (String ticker : known.keySet()) {
			if(db.getBalanceTotal(ticker) != 0)
				operator.accept("Users hold " + ticker + ", but it is missing in SIGNUM.tokens. They can't use it, and"
						+ " deposits are not credited. Add " + ticker + ":" + known.get(ticker));
		}
	}
}
