package harvey.chain;

public class CLMSIChain extends SignumTokenChain {
	
	static final String TICKER = "CLMSI";
	
	public CLMSIChain(SignumChain signum) {
		super(signum, TICKER, TICKER,
				signum.isTestnet() ? "0" : "10564927423159412675", 10_000);
	}
}
