package harvey;

import java.io.FileInputStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Properties;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.Markets.Price;
import harvey.chain.SignumChain;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.User;

public class SwapManager {

	private static final String USER_PREFIX = "LP";
	private static final String USER_SEP = "-";
	private static final long DECIMALS = 100_000_000L;

	private Logger log = LoggerFactory.getLogger(SwapManager.class);

	// 0.25 % fee
	private static final long FEE_DIV = 400L;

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

	private ReentrantLock lock = new ReentrantLock();
	private Database db;
	private JDA jda;
	private String admin;

	public SwapManager(Properties conf, Database db, JDA jda) {
		this.db = db;
		this.jda = jda;
		
		admin = conf.getProperty("admin");
		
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
	
	/**
	 * Test main function
	 * 
	 * @param args
	 * @throws Exception 
	 */
	public static void main(String[] args) throws Exception {
		String test_folder = "swap_test_db";
		Database db = new Database(test_folder);
		
		Properties conf = new Properties();
		conf.load(new FileInputStream("config.properties"));
		
		String x = "SIGNUM";
		String y = "TRT";
		String user = "USER";
		
		SwapManager sm = new SwapManager(conf, db, null);
		LiquidityPool pool = sm.findPool(x, y);
		
		long x0 = 10000*DECIMALS;
		long y0 = 33333*10000;
		db.changeBalance(pool.user, x, x0 - db.getBalance(pool.user, x));
		db.changeBalance(pool.user, y, y0 - db.getBalance(pool.user, y));
		pool.updateBalances();
		
		// A user only with x
		db.changeBalance(user, x, 10*DECIMALS - db.getBalance(user, x));
		db.changeBalance(user, y, 0 - db.getBalance(user, y));
		
		System.out.println("pool x: " + db.getBalance(pool.getUser(), x));
		System.out.println("pool y: " + db.getBalance(pool.getUser(), y));
		System.out.println("user x: " + db.getBalance(user, x));
		System.out.println("user y: " + db.getBalance(user, y));
		System.out.println("price: " + getPrice(pool).last/10000d + " " + y + " per " + x);
		System.out.println("price: " + 10000d/getPrice(pool).last + " " + x + " per " + y);
		
		sm.makeSwap(user, x, y, db.getBalance(user, x));
		
		System.out.println("pool x: " + db.getBalance(pool.getUser(), x));
		System.out.println("pool y: " + db.getBalance(pool.getUser(), y));
		System.out.println("user x: " + db.getBalance(user, x));
		System.out.println("user y: " + db.getBalance(user, y));
		System.out.println("price: " + getPrice(pool).last/10000d + " " + y + " per " + x);
		System.out.println("price: " + 10000d/getPrice(pool).last + " " + x + " per " + y);

		sm.makeSwap(user, y, x, db.getBalance(user, y));
		
		System.out.println("pool x: " + db.getBalance(pool.getUser(), x));
		System.out.println("pool y: " + db.getBalance(pool.getUser(), y));
		System.out.println("user x: " + db.getBalance(user, x));
		System.out.println("user y: " + db.getBalance(user, y));
		System.out.println("price: " + getPrice(pool).last/10000d + " " + y + " per " + x);
		System.out.println("price: " + 10000d/getPrice(pool).last + " " + x + " per " + y);
	}

	public LiquidityPool findPool(String x, String y) {
		for (LiquidityPool liquidityPool : pools) {
			if(liquidityPool.xTicker.equalsIgnoreCase(x) && liquidityPool.yTicker.equals(y))
				return liquidityPool;
		}
		return null;
	}
	
	public ArrayList<LiquidityPool> getPools() {
		return pools;
	}

	/**
	 * @param pool
	 * @return the price in y per x (1E8 scale for x)
	 * @throws Exception
	 */
	public static Price getPrice(LiquidityPool pool) throws Exception {

		pool.updateBalances();
		
		Price p = new Price();

		double x0 = pool.x0;
		double y0 = pool.y0;

		if(x0 > 0)
			p.last = (long)(y0*DECIMALS/x0);

		return p;
	}

	public long makeSwap(String user, String x, String y, long xin) throws Exception {
		boolean direct = true;

		LiquidityPool pool = findPool(x, y);
		if(pool == null) {
			direct = false;
			pool = findPool(y, x);
		}
		if(pool == null || pool.x0 == 0 || pool.y0 == 0)
			throw new Exception("swap " + x + " for " + y + " is not currently available.");
		
		if(xin > db.getBalance(user, x))
			throw new Exception("your don't have enough " + x + " balance for the swap.");
		
		lock.lock();

		try {
			long dx = 0;
			long dy = 0;
			BigInteger k0 = BigInteger.valueOf(pool.x0).multiply(BigInteger.valueOf(pool.y0));
			if(direct) {
				dx = xin;
				long fee = dx/FEE_DIV;
				long x1 = pool.x0 + dx;
				long y1 = k0.divide(BigInteger.valueOf(x1 - fee)).longValue();
				
				// 1.2 percent max for us to keep the price
				long xinMax = pool.x0*12/1000;
				if(xin > xinMax || fee >= x1/2)
					throw new Exception(" amount per trade exceeded, please try again with a smaller amount.");
				
				dy = y1 - pool.y0;
			}
			else {
				// reverse
				dy = xin;
				long fee = dy/FEE_DIV;
				long y1 = pool.y0 + dy;
				long x1 = k0.divide(BigInteger.valueOf(y1 - fee)).longValue();
				
				// 1.2 percent max for us to keep the price
				long xinMax = pool.y0*12/1000;
				if(xin > xinMax || fee >= y1/2)
					throw new Exception(" amount per trade exceeded, please try again with a smaller amount.");

				dx = (long)x1 - pool.x0;
			}
			
			// update the pool side
			pool.x0 += dx;
			pool.y0 += dy;			
			db.changeBalance(pool.getUser(), pool.xTicker, dx);
			db.recordTransaction(pool.getUser(), pool.xTicker, "swap", dx);
			db.changeBalance(pool.getUser(), pool.yTicker, dy);
			db.recordTransaction(pool.getUser(), pool.yTicker, "swap", dy);

			// update the user side
			db.changeBalance(user, pool.xTicker, -dx);
			db.recordTransaction(user, pool.xTicker, "swap", -dx);
			db.changeBalance(user, pool.yTicker, -dy);
			db.recordTransaction(user, pool.yTicker, "swap", -dy);

			log.info("swap {} {} dx {} dy {}", pool.xTicker, pool.yTicker, dx, dy);
			
			if(jda != null) {
				User adminUser = jda.retrieveUserById(admin).complete();
				if(adminUser!=null) {
					LiquidityPool mpool = pool;
					final long mdx = dx, mdy = dy;
					adminUser.openPrivateChannel().flatMap(channel ->
					channel.sendMessage("swap " + mdx + " " + mpool.xTicker + " " + mdy + " " + mpool.yTicker)).queue();
				}
			}
			
			return direct ? -dy : -dx;
		}
		finally {
			lock.unlock();
		}
	}
}

