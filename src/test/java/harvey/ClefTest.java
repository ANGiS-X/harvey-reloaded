package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletionException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;

class ClefTest {

	private static final Map<String, String> TOPICS = Map.of("deposit", "How do I deposit?", "safe", "Is it safe?");

	private HttpServer server;
	private String url;
	private int status = 200;
	private String answer = "{\"success\":true,\"result\":{\"model\":\"clef-2\",\"answers\":{\"topic\":{\"type\":\"choice\",\"choice\":\"safe\","
			+ "\"probabilities\":{\"deposit\":0.1,\"safe\":0.7,\"none\":0.2},\"confidence\":0.6},\"language\":{\"type\":\"choice\",\"choice\":\"de\",\"probabilities\":{},\"confidence\":1}},\"usage\":{\"input_tokens\":1,\"output_tokens\":0}}}";
	private int requests;
	private String path;
	private String authorization;
	private JsonObject body;

	@BeforeEach
	void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			requests++;
			path = exchange.getRequestURI().getPath();
			authorization = exchange.getRequestHeaders().getFirst("Authorization");
			body = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
			byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		url = "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private Clef create(int maxPerDay) {
		return new Clef(url, "account1", "cf_secret", "@cf/cloudflare/clef-2", maxPerDay);
	}

	@Test
	void asksForTheTopic() {
		assertEquals(new Faq.Rating(Map.of("deposit", 0.1, "safe", 0.7, "none", 0.2), "de"), create(10).rate("ist das sicher? ü", TOPICS).join());
		assertEquals("/accounts/account1/ai/run/@cf/cloudflare/clef-2", path);
		assertEquals("Bearer cf_secret", authorization);
		assertEquals("clef-2", body.get("model").getAsString());
		assertEquals("ist das sicher? ü", body.get("state").getAsString());
		JsonObject question = body.getAsJsonObject("questions").getAsJsonObject("topic");
		assertEquals("choice", question.get("type").getAsString());
		JsonObject criteria = question.getAsJsonObject("criteria");
		assertEquals("Is it safe?", criteria.get("safe").getAsString());
		assertTrue(criteria.has("none"));
		assertEquals(3, criteria.size());
	}

	@Test
	void doesNotSendDiscordIds() {
		create(10).rate("can <@!123456> or <@&99> tip <@42> in <#77>?", TOPICS).join();
		assertFalse(body.toString().matches(".*(123456|99|42|77).*"), body.toString());
		assertTrue(body.get("state").getAsString().startsWith("can "));
	}

	@Test
	void failsWithoutShowingTheToken() {
		status = 429;
		answer = "{\"success\":false,\"errors\":[{\"message\":\"daily free allocation used\"}]}";
		Exception e = assertThrows(CompletionException.class, () -> create(10).rate("a", TOPICS).join());
		assertTrue(e.getMessage().contains("429") && e.getMessage().contains("daily free allocation used"), e.getMessage());
		assertFalse(e.getMessage().contains("cf_secret"));
	}

	@Test
	void failsIfTheAnswerIsNotUnderstood() {
		answer = "{\"success\":true,\"result\":{}}";
		assertThrows(CompletionException.class, () -> create(10).rate("a", TOPICS).join());
	}

	@Test
	void stopsAtTheDailyLimit() {
		Clef clef = create(2);
		clef.rate("a", TOPICS).join();
		clef.rate("b", TOPICS).join();
		assertThrows(CompletionException.class, () -> clef.rate("c", TOPICS).join());
		assertEquals(2, requests);
	}

	@Test
	void isOffWithoutAToken() {
		Properties conf = new Properties();
		assertNull(Clef.create(conf));
		conf.setProperty("ai.accountId", "account1");
		assertNull(Clef.create(conf));
		conf.setProperty("ai.apiToken", "cf_secret");
		assertTrue(Clef.create(conf) != null);
		for (String model : new String[] { "clef-2", "@cf/cloudflare/../x", "@cf/cloudflare/clef-2?x" }) {
			conf.setProperty("ai.decisionModel", model);
			assertThrows(IllegalArgumentException.class, () -> Clef.create(conf), model);
		}
	}
}
