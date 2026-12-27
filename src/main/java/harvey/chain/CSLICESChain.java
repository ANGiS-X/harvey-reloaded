package harvey.chain;

public class CSLICESChain extends BurstTokenChain {
	
	static final String TICKER = "CSLICE";
	
	public CSLICESChain(BurstChain burst) {
		super(burst, TICKER, "CSLICES",
				burst.isTestnet() ? "0" : "13848459226087369532", 10_000);
	}
}
