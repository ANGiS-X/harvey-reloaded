package harvey;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Runs a model at Cloudflare, see https://developers.cloudflare.com/workers-ai/ */
class WorkersAi {

	static final String API_URL = "https://api.cloudflare.com/client/v4";

	private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private final URI uri;
	private final String apiToken;
	private final Duration timeout;

	/** @param model the full ID, like @cf/cloudflare/clef-2 */
	WorkersAi(String url, String accountId, String apiToken, String model, Duration timeout) {
		if(!accountId.matches("\\w+") || !model.matches("@cf/[\\w-]+/\\w[\\w.-]*"))
			throw new IllegalArgumentException("ai.accountId or the model is not valid, a model is like @cf/cloudflare/clef-2");
		this.uri = URI.create(url + "/accounts/" + accountId + "/ai/run/" + model);
		this.apiToken = apiToken;
		this.timeout = timeout;
	}

	CompletableFuture<JsonObject> run(JsonObject body) {
		HttpRequest request = HttpRequest.newBuilder(uri)
				.timeout(timeout)
				.header("Authorization", "Bearer " + apiToken)
				.header("Content-Type", "application/json")
				.header("User-Agent", "harvey-bot")
				.POST(HttpRequest.BodyPublishers.ofString(body.toString()))
				.build();
		return client.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
			if(response.statusCode() / 100 != 2)
				throw new IllegalStateException("Cloudflare answered " + response.statusCode() + ": " + response.body());
			return JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonObject("result");
		});
	}
}
