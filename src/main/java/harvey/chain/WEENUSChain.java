package harvey.chain;

import java.io.FileInputStream;
import java.util.Properties;

public class WEENUSChain extends EthTokenChain {
	
	static final String CONTRACT = "0xaFF4481D10270F50f203E0763e2597776068CBc5";
	
	public WEENUSChain(EthereumChain ethereum) {
		super(ethereum, CONTRACT, 10, 100_000);
	}
	
	public static void main(String[] args) throws Exception {
		Properties conf = new Properties();
		conf.load(new FileInputStream("config.properties"));
		
		EthereumChain eth = new EthereumChain(conf, null, null, null);
		WEENUSChain weenus = new WEENUSChain(eth);
		
		System.out.println(weenus.getWalletBalance());
		
	}
}
