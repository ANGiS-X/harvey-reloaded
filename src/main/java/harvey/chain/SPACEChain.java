package harvey.chain;

public class SPACEChain extends SignumTokenChain {
	
	static final String TICKER = "SPACE";
	
	public SPACEChain(SignumChain signum) {
		super(signum, TICKER, TICKER,
				signum.isTestnet() ? "0" : "10361645263074805285", 1_000_000);
	}
}
