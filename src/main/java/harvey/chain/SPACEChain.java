package harvey.chain;

public class SPACEChain extends BurstTokenChain {
	
	static final String TICKER = "SPACE";
	
	public SPACEChain(BurstChain burst) {
		super(burst, TICKER, TICKER,
				burst.isTestnet() ? "0" : "10361645263074805285", 1_000_000);
	}
}
