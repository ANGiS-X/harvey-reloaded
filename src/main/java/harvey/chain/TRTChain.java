package harvey.chain;

public class TRTChain extends BurstTokenChain {
	
	static final String TRT_TICKER = "TRT";
	
	public TRTChain(BurstChain burst) {
		super(burst, TRT_TICKER, "\u0167",
				burst.isTestnet() ? "13868324881938171674" : "12402415494995249540", 10_000);
	}
}
