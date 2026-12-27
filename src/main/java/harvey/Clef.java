package harvey;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Finds the topic of a question with Clef, a decision model that runs at Cloudflare. It does not
 * write text, but returns a probability for each topic.
 * See https://developers.cloudflare.com/workers-ai/concepts/decision-models/
 */
class Clef implements Faq.Rater {

	static final String API_URL = "https://api.cloudflare.com/client/v4";
	private static final Duration TIMEOUT = Duration.ofSeconds(5);

	private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
	private final URI uri;
	private final String apiToken;
	private final String model;
	private final int maxPerDay;
	private LocalDate day;
	private int requests;

	/** @return null if it is not configured */
	static Clef create(Properties conf) {
		String accountId = conf.getProperty("ai.accountId", "").trim();
		String apiToken = conf.getProperty("ai.apiToken", "").trim();
		if(accountId.isEmpty() || apiToken.isEmpty())
			return null;
		return new Clef(API_URL, accountId, apiToken, conf.getProperty("ai.model", "@cf/cloudflare/clef-2").trim(),
				Integer.parseInt(conf.getProperty("ai.maxPerDay", "500").trim()));
	}

	Clef(String url, String accountId, String apiToken, String model, int maxPerDay) {
		if(!accountId.matches("\\w+") || !model.matches("@cf/[\\w-]+/\\w[\\w.-]*"))
			throw new IllegalArgumentException("ai.accountId or ai.model is not valid, a model is like @cf/cloudflare/clef-2");
		this.uri = URI.create(url + "/accounts/" + accountId + "/ai/run/" + model);
		this.apiToken = apiToken;
		this.model = model;
		this.maxPerDay = maxPerDay;
	}

	private synchronized boolean isAllowed() {
		// the free allocation is reset at 00:00 UTC
		LocalDate today = LocalDate.now(ZoneOffset.UTC);
		if(!today.equals(day)) {
			day = today;
			requests = 0;
		}
		return requests++ < maxPerDay;
	}

	@Override
	public CompletableFuture<Map<String, Double>> rate(String question, Map<String, String> topics) {
		if(!isAllowed())
			return CompletableFuture.failedFuture(new IllegalStateException("ai.maxPerDay is reached"));

		JsonObject criteria = new JsonObject();
		topics.forEach(criteria::addProperty);
		criteria.addProperty(Faq.NONE, "The question is about something else, or none of the other topics answers it");
		JsonObject choice = new JsonObject();
		choice.addProperty("type", "choice");
		choice.addProperty("instructions", "Somebody asks Harvey a question in a chat, mostly in English or German. Harvey is a bot that keeps"
				+ " small balances and sends tips in SIGNA, the coin of the Signum blockchain. Which topic answers the question?");
		choice.add("criteria", criteria);
		JsonObject questions = new JsonObject();
		questions.add("topic", choice);
		JsonObject body = new JsonObject();
		body.addProperty("model", model.substring(model.lastIndexOf('/') + 1));
		body.addProperty("state", Faq.withoutMentions(question));
		body.add("questions", questions);

		HttpRequest request = HttpRequest.newBuilder(uri)
				.timeout(TIMEOUT)
				.header("Authorization", "Bearer " + apiToken)
				.header("Content-Type", "application/json")
				.header("User-Agent", "harvey-bot")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString()))
				.build();
		return client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(Clef::read);
	}

	private static Map<String, Double> read(HttpResponse<String> response) {
		if(response.statusCode() / 100 != 2)
			throw new IllegalStateException("Cloudflare answered " + response.statusCode() + ": " + response.body());
		Map<String, Double> rating = new HashMap<>();
		JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonObject("result").getAsJsonObject("answers")
				.getAsJsonObject("topic").getAsJsonObject("probabilities").entrySet()
				.forEach(entry -> rating.put(entry.getKey(), entry.getValue().getAsDouble()));
		return rating;
	}
}
