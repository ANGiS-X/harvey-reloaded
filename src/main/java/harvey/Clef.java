package harvey;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonObject;

/**
 * Finds the topic of a question with Clef, a decision model that runs at Cloudflare. It does not
 * write text, but returns a probability for each topic.
 * See https://developers.cloudflare.com/workers-ai/concepts/decision-models/
 */
class Clef implements Faq.Rater {

	private final WorkersAi ai;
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
		return new Clef(WorkersAi.API_URL, accountId, apiToken, conf.getProperty("ai.decisionModel", "@cf/cloudflare/clef-2").trim(),
				Integer.parseInt(conf.getProperty("ai.maxPerDay", "200").trim()));
	}

	Clef(String url, String accountId, String apiToken, String model, int maxPerDay) {
		this.ai = new WorkersAi(url, accountId, apiToken, model, Duration.ofSeconds(5));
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

	private static JsonObject createLanguageQuestion() {
		JsonObject criteria = new JsonObject();
		criteria.addProperty("en", "English");
		criteria.addProperty("de", "German");
		criteria.addProperty("other", "Another language");
		JsonObject question = new JsonObject();
		question.addProperty("type", "choice");
		question.addProperty("instructions", "Which language is the question written in?");
		question.add("criteria", criteria);
		return question;
	}

	@Override
	public CompletableFuture<Faq.Rating> rate(String question, Map<String, String> topics) {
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
		questions.add("language", createLanguageQuestion());
		JsonObject body = new JsonObject();
		body.addProperty("model", model.substring(model.lastIndexOf('/') + 1));
		body.addProperty("state", Faq.withoutMentions(question));
		body.add("questions", questions);

		return ai.run(body).thenApply(Clef::read);
	}

	private static Faq.Rating read(JsonObject result) {
		JsonObject answers = result.getAsJsonObject("answers");
		Map<String, Double> topics = new HashMap<>();
		answers.getAsJsonObject("topic").getAsJsonObject("probabilities").entrySet()
				.forEach(entry -> topics.put(entry.getKey(), entry.getValue().getAsDouble()));
		return new Faq.Rating(topics, answers.getAsJsonObject("language").get("choice").getAsString());
	}
}
