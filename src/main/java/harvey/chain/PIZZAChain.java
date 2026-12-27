package harvey.chain;

public class PIZZAChain extends SignumTokenChain {
	
	static final String TICKER = "PIZZA";
	
	public PIZZAChain(SignumChain signum) {
		super(signum, TICKER, TICKER,
				signum.isTestnet() ? "0" : "2742339563614125644", 1_000);
	}
}
