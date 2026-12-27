package harvey.chain;

public class TRTChain extends SignumTokenChain {
	
	static final String TRT_TICKER = "TRT";
	
	public TRTChain(SignumChain signum) {
		super(signum, TRT_TICKER, "\u0167",
				signum.isTestnet() ? "13868324881938171674" : "12402415494995249540", 10_000);
	}
}
