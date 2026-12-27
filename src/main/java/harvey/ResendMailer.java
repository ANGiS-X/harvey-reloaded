package harvey;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import com.google.gson.JsonObject;

/** Sends plain text emails using https://resend.com */
class ResendMailer implements Monitor.Mailer {

	static final String API_URL = "https://api.resend.com/emails";
	private static final Duration TIMEOUT = Duration.ofSeconds(15);

	private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
	private final String url;
	private final String apiKey;
	private final String from;
	private final String to;

	ResendMailer(String url, String apiKey, String from, String to) {
		this.url = url;
		this.apiKey = apiKey;
		this.from = from;
		this.to = to;
	}

	@Override
	public void send(String subject, String text) throws Exception {
		JsonObject mail = new JsonObject();
		mail.addProperty("from", from);
		mail.addProperty("to", to);
		mail.addProperty("subject", subject);
		mail.addProperty("text", text);

		HttpRequest request = HttpRequest.newBuilder(URI.create(url))
				.timeout(TIMEOUT)
				.header("Authorization", "Bearer " + apiKey)
				.header("Content-Type", "application/json")
				.header("User-Agent", "harvey-bot")
				.POST(HttpRequest.BodyPublishers.ofString(mail.toString()))
				.build();
		HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
		if(response.statusCode() / 100 != 2)
			throw new Exception("Resend answered " + response.statusCode() + ": " + response.body());
	}
}
