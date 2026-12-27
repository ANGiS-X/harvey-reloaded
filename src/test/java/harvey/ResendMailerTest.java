package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;

class ResendMailerTest {

	private HttpServer server;
	private ResendMailer mailer;
	private int status = 200;
	private String authorization;
	private JsonObject body;

	@BeforeEach
	void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/emails", exchange -> {
			authorization = exchange.getRequestHeaders().getFirst("Authorization");
			body = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),
					StandardCharsets.UTF_8)).getAsJsonObject();
			byte[] answer = "{\"message\":\"domain is not verified\"}".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, answer.length);
			exchange.getResponseBody().write(answer);
			exchange.close();
		});
		server.start();
		mailer = new ResendMailer("http://" + server.getAddress().getAddress().getHostAddress() + ":"
				+ server.getAddress().getPort() + "/emails", "re_secret", "Harvey <harvey@example.com>", "me@example.com");
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	@Test
	void sendsTheMail() throws Exception {
		mailer.send("Problem: \"Node\"", "line 1\nline 2 ü");
		assertEquals("Bearer re_secret", authorization);
		assertEquals("Harvey <harvey@example.com>", body.get("from").getAsString());
		assertEquals("me@example.com", body.get("to").getAsString());
		assertEquals("Problem: \"Node\"", body.get("subject").getAsString());
		assertEquals("line 1\nline 2 ü", body.get("text").getAsString());
	}

	@Test
	void reportsARejectionWithoutTheKey() {
		status = 403;
		Exception e = assertThrows(Exception.class, () -> mailer.send("a", "b"));
		assertTrue(e.getMessage().contains("domain is not verified"));
		assertFalse(e.getMessage().contains("re_secret"));
	}
}
