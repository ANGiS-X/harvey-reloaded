package harvey.chain;

public class PIZZAChain extends BurstTokenChain {
	
	static final String TICKER = "PIZZA";
	
	public PIZZAChain(BurstChain burst) {
		super(burst, TICKER, TICKER,
				burst.isTestnet() ? "0" : "2742339563614125644", 1_000);
	}
}
