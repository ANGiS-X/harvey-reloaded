package harvey.chain;

public class CSLICESChain extends SignumTokenChain {
	
	static final String TICKER = "CSLICE";
	
	public CSLICESChain(SignumChain signum) {
		super(signum, TICKER, "CSLICES",
				signum.isTestnet() ? "0" : "13848459226087369532", 10_000);
	}
}
