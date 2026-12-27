package harvey.chain;

public class TMGChain extends SignumTokenChain {
	
	static final String TICKER = "TMG";
	
	public TMGChain(SignumChain signum) {
		super(signum, TICKER, TICKER,
				signum.isTestnet() ? "0" : "11955007191311588286", 1_000_000);
	}
}
