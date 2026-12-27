package harvey;

import java.util.HashMap;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.locks.ReentrantLock;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class Markets extends TimerTask {

	private Logger log = LoggerFactory.getLogger(Markets.class);

	private OkHttpClient client;
	
	private long premium = 2;
	
	private static Markets instance;

	static public class Price {
		public double bid;
		public double ask;
		public double last;
		public String change;
		public String volume;
		
		/**
		 * Creates the price c_b
		 * 
		 * @param a_b
		 * @param a_c
		 */
		static Price c_b(Price a_b, Price a_c){
			Price c_b = new Price();
			
			// Assuming c is more liquid we already have the SIGNA bid/ask difference
			double a_c_price = (a_c.ask + a_c.bid)/2;
			if(a_c_price > 0) {
				c_b.bid = (a_b.bid)/a_c_price;
				c_b.ask = (a_b.ask)/a_c_price;
				c_b.last = (a_b.last)/a_c.last;
			}
			
			return c_b;
		}
		
		public static Price inv(Price a_b) {
			Price b_a = new Price();
			b_a.bid = (1.0e8/a_b.bid);
			b_a.ask = (1.0e8/a_b.ask);
			b_a.last = (1.0e8/a_b.last);
			
			return b_a;
		}
	}

	private HashMap<String, Price> prices = new HashMap<>();
	
	private ReentrantLock lock = new ReentrantLock();

	/**
	 * Simple test main function
	 * @param args
	 */
	public static void main(String[] args) {
		new Markets();
	}
	
	private Markets() {
		client = new OkHttpClient();

		Timer timer = new Timer("Markets timer");
		timer.schedule(this, 0, 60_000);
	}
	
	public static Markets getInstance() {
		if(instance!=null)
			return instance;
		
		return instance = new Markets();
	}
	
	public Price getPrice(String market) {
		Price p = null;
		lock.lock();
		try {
			p = prices.get(market);
		}
		finally {
			lock.unlock();
		}
		return p;
	}
	
	public double getBuyPrice(String market) {
		Price p = getPrice(market);
		if(p != null)
			return (p.bid * (100-premium))/100;

		return 0;
	}

	public double getSellPrice(String market) {
		Price p = getPrice(market);
		if(p != null)
			return (p.ask * (100+premium))/100;
		
		return 0;
	}

	@Override
	public void run() {
		lock.lock();
		try{			
			prices.clear();
			
			updateMarkets();
			
			Price btc_signa = prices.get("SIGNA-BTC");
			Price btc_doge = prices.get("DOGE-BTC");
			Price btc_ltc = prices.get("LTC-BTC");
			
			Price doge_signa = Price.c_b(btc_signa, btc_doge);
			Price ltc_signa = Price.c_b(btc_signa, btc_ltc);
			
			prices.put("BTC-SIGNA", btc_signa);
			prices.put("BTC-DOGE", btc_doge);
			prices.put("BTC-LTC", btc_ltc);
			prices.put("DOGE-SIGNA", doge_signa);
			prices.put("LTC-SIGNA", ltc_signa);
						
			Price usd_btc = prices.get("BTC-USD");
			Price btc_usd = Price.inv(usd_btc);
			
			Price usd_signa = Price.c_b(btc_signa, btc_usd);
			Price usd_doge = Price.c_b(btc_doge, btc_usd);
			Price usd_ltc = Price.c_b(btc_ltc, btc_usd);
			prices.put("USD-SIGNA", usd_signa);
			prices.put("USD-DOGE", usd_doge);
			prices.put("USD-LTC", usd_ltc);
		}
		catch (Exception e) {
			log.error(e.getMessage());
			e.printStackTrace();
			return;
		}
		finally {
			lock.unlock();
		}
	}
	
	private void updateMarkets() throws Exception {
		log.debug("checking bittrex markets");

		String url = "https://api.bittrex.com/v3/markets/tickers";

		Request request = new Request.Builder().url(url).build();
		Response responses = client.newCall(request).execute();
		String jsonData = responses.body().string();
		JsonArray results = JsonParser.parseString(jsonData).getAsJsonArray();
		for (JsonElement ri : results) {
				JsonObject result = ri.getAsJsonObject();
				String market = result.get("symbol").getAsString().toUpperCase();

				try {
					Price price = new Price();
					price.bid = Double.parseDouble(result.get("bidRate").getAsString());
					price.ask = Double.parseDouble(result.get("askRate").getAsString());
					price.last = Double.parseDouble(result.get("lastTradeRate").getAsString());

					log.debug("{} bid {} ask {} last {}", market, price.bid, price.ask, price.last);

					prices.put(market, price);
				}
				catch (Exception e) {
					// something went wrong with this market, no bid, no ask, etc.
				}
		}
		
		url = "https://api.bittrex.com/v3/markets/summaries";

		request = new Request.Builder().url(url).build();
		responses = client.newCall(request).execute();
		jsonData = responses.body().string();
		results = JsonParser.parseString(jsonData).getAsJsonArray();
		for (JsonElement ri : results) {
				JsonObject result = ri.getAsJsonObject();
				String market = result.get("symbol").getAsString().toUpperCase();
				Price price = prices.get(market);
				if(price == null) {
					continue;
				}

				try {
					price.volume = result.get("quoteVolume").getAsString();
					price.change = result.get("percentChange").getAsString();

					log.debug("{} bid {} ask {} last {} volume {} change {}", market, price.bid, price.ask, price.last, price.volume, price.change);
				}
				catch (Exception e) {
					// something went wrong with this market, no bid, no ask, etc.
				}
			}
		
		
		
	}

}
