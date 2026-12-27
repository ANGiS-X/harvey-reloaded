package harvey.chain;

public class TMGChain extends BurstTokenChain {
	
	static final String TICKER = "TMG";
	
	public TMGChain(BurstChain burst) {
		super(burst, TICKER, TICKER,
				burst.isTestnet() ? "0" : "11955007191311588286", 1_000_000);
	}
}
