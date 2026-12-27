package harvey.chain;

public class CLMSIChain extends BurstTokenChain {
	
	static final String TICKER = "CLMSI";
	
	public CLMSIChain(BurstChain burst) {
		super(burst, TICKER, TICKER,
				burst.isTestnet() ? "0" : "10564927423159412675", 10_000);
	}
}
