package harvey.chain;

public class MEMEChain extends EthTokenChain {
	
	static final String CONTRACT = "0xd5525d397898e5502075ea5e830d8914f6f0affe";
	
	public MEMEChain(EthereumChain ethereum) {
		super(ethereum, CONTRACT, 1, 50_000);
	}
}
