package harvey;

import java.util.ArrayList;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.chain.SignumChain;

public class SwapManager {

	private static final String USER_PREFIX = "LP";
	private static final String USER_SEP = "-";

	private Logger log = LoggerFactory.getLogger(SwapManager.class);

	public class LiquidityPool {
		LiquidityPool(String xTicker, String yTicker) {
			this.xTicker = xTicker;
			this.yTicker = yTicker;
			this.user = String.join(USER_SEP, USER_PREFIX, xTicker, yTicker);
		}

		String getUser() {
			return user;
		}

		void updateBalances() throws Exception {
			x0 = db.getBalance(getUser(), xTicker);
			y0 = db.getBalance(getUser(), yTicker);
		}
		
		public long getXBalance() {
			return x0;
		}
		
		public long getYBalance() {
			return y0;
		}

		String user;
		String xTicker;
		String yTicker;

		long x0, y0;
	}

	private ArrayList<LiquidityPool> pools = new ArrayList<>();

	private Database db;

	public SwapManager(Properties conf, Database db) {
		this.db = db;

		for (int i = 1; i < 100; i++) {
			String poolX = conf.getProperty("poolX" + i);
			String poolY = conf.getProperty("poolY" + i);
			
			if(poolX == null || poolX.length() == 0 || poolY == null || poolY.length() == 0)
				break;
			
			LiquidityPool pool = new LiquidityPool(SignumChain.toTicker(poolX), SignumChain.toTicker(poolY));
			pools.add(pool);
			log.info("Liquidity pool added {}", pool.getUser());
		}

		for (LiquidityPool liquidityPool : pools) {
			try {
				liquidityPool.updateBalances();
			} catch (Exception e) {
				log.error(liquidityPool.getUser(), e.getMessage());
				e.printStackTrace();
			}
		}
	}
	
	public ArrayList<LiquidityPool> getPools() {
		return pools;
	}
}
