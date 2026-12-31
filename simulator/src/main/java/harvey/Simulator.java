package harvey;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.random.RandomGenerator;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import harvey.command.Commands;
import harvey.command.InfoCommands;
import harvey.command.Reply;
import harvey.command.Request;

/** Local-only test harness. Never starts Main or reads config.properties. */
public class Simulator {
	private static final String HOST = "127.0.0.1:8787";
	private final Jokes jokes = new Jokes(RandomGenerator.getDefault());
	private final Commands commands = new Commands(InfoCommands.jokeCommands(jokes));

	record Input(String user, String text, String context, boolean telegram) {}
	record Answer(String text, String topic) {}

	Answer respond(Input input) throws Exception {
		String prefix = input.telegram ? "/" : "!";
		String line = input.text.strip();
		if(!line.startsWith(prefix))
			return new Answer("", "");
		String[] words = line.substring(1).split("\\s+");
		String name = words[0].toLowerCase(Locale.ROOT);
		if(input.telegram)
			name = name.replaceFirst("@harveybot$", "");
		List<String> args = Arrays.asList(words).subList(1, words.length);
		String id = switch(input.user) {
			case "Mia" -> "1";
			case "Luca" -> "2";
			case "Alex" -> "3";
			default -> throw new IllegalArgumentException();
		};
		var request = new Request(id, "local", "local", false, false, "1", "local", name, args,
				String.join(" ", args), List.of(), List.of(), input.context);
		List<String> result = new ArrayList<>();
		Reply reply = new Reply() {
			public void here(Message message) {
				if(message.title() != null) result.add(message.title());
				if(message.text() != null) result.add(message.text());
				for(var field : message.fields()) result.add(field.name() + "\n" + field.text());
			}
			public CompletableFuture<Boolean> privately(Message message) {
				here(message);
				return CompletableFuture.completedFuture(true);
			}
			public void typing() {}
		};
		if(!commands.handle(request, reply))
			return new Answer("Hier verfügbar: " + prefix + "joke, " + prefix + "roastme, " + prefix + "help", "");
		String topic = "";
		if(name.equals("joke")) {
			for(int i = 0; i < Math.min(2, args.size()); i++) {
				if(args.get(i).equalsIgnoreCase("auto")) {
					topic = jokes.classify(i + 1 < args.size() ? String.join(" ", args.subList(i+1, args.size())) : input.context);
					if(topic.isEmpty()) topic = "Zufall";
					break;
				}
			}
		}
		String text = String.join("\n", result).replace(request.mention(), "@" + input.user);
		if(input.telegram) text = text.replaceAll("!(joke|roastme|help)\\b", "/$1");
		return new Answer(text, topic);
	}

	private static void send(HttpExchange exchange, int status, String type, String value) throws IOException {
		byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
		exchange.getResponseHeaders().set("Cache-Control", "no-store");
		exchange.getResponseHeaders().set("Content-Security-Policy",
				"default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
	}

	public static void main(String[] args) throws Exception {
		var app = new Simulator();
		String page;
		try(var stream = Simulator.class.getResourceAsStream("/simulator.html")) {
			page = new String(stream.readAllBytes(), StandardCharsets.UTF_8)
					.replace("__LANGUAGES__", new com.google.gson.Gson().toJson(Jokes.LANGUAGES));
		}
		var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8787), 0);
		server.createContext("/", exchange -> {
			try(exchange) {
				String path = exchange.getRequestURI().getPath();
				String origin = exchange.getRequestHeaders().getFirst("Origin");
				if(!HOST.equals(exchange.getRequestHeaders().getFirst("Host")) ||
						origin != null && !origin.equals("http://" + HOST)) {
					exchange.sendResponseHeaders(403, -1);
				} else if(path.equals("/") && exchange.getRequestMethod().equals("GET")) {
					send(exchange, 200, "text/html", page);
				} else if(path.equals("/chat") && exchange.getRequestMethod().equals("POST")
						&& "application/json".equals(exchange.getRequestHeaders().getFirst("Content-Type"))) {
					Answer answer;
					try {
						byte[] body = exchange.getRequestBody().readNBytes(32769);
						if(body.length > 32768) throw new IllegalArgumentException();
						JsonObject data = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
						answer = app.respond(new Input(data.get("user").getAsString(), data.get("text").getAsString(),
								data.get("context").getAsString(), data.get("telegram").getAsBoolean()));
					} catch(Exception e) {
						e.printStackTrace();
						exchange.sendResponseHeaders(400, -1);
						return;
					}
					var json = new JsonObject();
					json.addProperty("text", answer.text());
					json.addProperty("topic", answer.topic());
					send(exchange, 200, "application/json", json.toString());
				} else exchange.sendResponseHeaders(404, -1);
			}
		});
		server.start();
		System.out.println("Harvey Simulator: http://" + HOST + " (Ctrl+C to stop)");
	}
}
