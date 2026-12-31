package harvey;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Jokes about Signum. There is a file for each language in the folder jokes of the resources,
 * with one joke per line under a topic heading. Each language is independent.
 */
public class Jokes {

	static final String DEFAULT_LANGUAGE = "en";
	public static final List<String> LANGUAGES = List.of("en", "de", "es", "fr", "hi", "id", "it", "ja", "ko", "nl", "pl", "pt", "ro",
			"ru", "tr", "uk", "vi", "yue", "zh");

	/** What people may write instead of the language tag */
	private static final Map<String, String> ALIASES = Map.of("cantonese", "yue", "kantonese", "yue", "kantonesisch", "yue",
			"zh-hk", "yue", "zh-yue", "yue", "ua", "uk", "jp", "ja", "kr", "ko", "cn", "zh", "br", "pt");

	private final Map<String, List<String>> jokes = new HashMap<>();
	private final RandomGenerator random;
	private static final int HISTORY_SIZE = 30;
	private static final int MAX_ROOMS = 2048;
	private record JokeId(String topic, int index) {}
	private final LinkedHashMap<String, LinkedHashSet<JokeId>> recent = new LinkedHashMap<>(16, 0.75f, true);
	private final Map<String, JokeId> jokeIds = new IdentityHashMap<>();
	private final Map<String, Map<String, List<String>>> categories = new HashMap<>();
	private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}+]+");
	private static final Pattern CJK = Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}]");
	private final Map<String, Pattern> keywords = new LinkedHashMap<>();
	public static final String HELP = "Use `!joke [LANGUAGE] [TOPIC]` with mining, trading, smart, blockchain, harvey, insider or roast (community). "
			+ "Reply with `!joke auto` or try `!joke de auto HDD mining`. For a personal roast use `!roastme [LANGUAGE]`.";

	public Jokes(RandomGenerator random) {
		this.random = random;
		loadKeywords();
		for(String language : LANGUAGES)
			loadLanguage(language);
		// Translations occupy the same position in each section.
		for(var topics : categories.values())
			topics.forEach((topic, lines) -> {
				for(int i = 0; i < lines.size(); i++)
					jokeIds.put(lines.get(i), new JokeId(topic, i));
			});
	}

	private void loadLanguage(String language) {
		Map<String, List<String>> topics = new HashMap<>();
		List<String> regular = new ArrayList<>();
		String section = null;
		for(String line : load(language)) {
			if(line.startsWith("[") && line.endsWith("]")) {
				section = line.substring(1, line.length() - 1).trim();
				if(topics.putIfAbsent(section, new ArrayList<>()) != null)
					throw new IllegalStateException("Duplicate joke section in " + language + ": " + section);
				continue;
			}
			if(section == null)
				throw new IllegalStateException("Missing joke heading in " + language);
			topics.get(section).add(line);
			if(!section.equals("roast") && !section.equals("roastme"))
				regular.add(line);
		}
		Set<String> expected = new HashSet<>(keywords.keySet());
		expected.add("roastme");
		if(!topics.keySet().equals(expected) || topics.values().stream().anyMatch(List::isEmpty))
			throw new IllegalStateException("Check joke sections in " + language + ": " + topics.keySet());
		categories.put(language, topics);
		jokes.put(language, List.copyOf(regular));
	}

	private synchronized String pick(String room, String language, String topic) {
		List<String> choices = topic.isEmpty() ? getAll(language) : categories.get(language).get(topic);
		var history = recent.computeIfAbsent(room, key -> new LinkedHashSet<>());
		if(recent.size() > MAX_ROOMS)
			recent.pollFirstEntry();
		List<String> available = choices.stream().filter(s -> !history.contains(jokeIds.get(s))).toList();
		String joke;
		if(available.isEmpty()) {
			// A small category can run out before the history expires.
			JokeId oldest = history.stream().filter(id -> topic.isEmpty() || id.topic().equals(topic)).findFirst().orElseThrow();
			joke = categories.get(language).get(oldest.topic()).get(oldest.index());
		} else {
			joke = available.get(random.nextInt(available.size()));
		}
		history.addLast(jokeIds.get(joke));
		if(history.size() > HISTORY_SIZE)
			history.removeFirst();
		return joke;
	}

	private static String normalize(String text) {
		String folded = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replace("i\u0307", "i");
		return SEPARATORS.matcher(folded).replaceAll(" ").strip();
	}

	private void loadKeywords() {
		Map<String, Set<String>> terms = new LinkedHashMap<>();
		List<String> files = new ArrayList<>(LANGUAGES);
		files.addFirst("common");
		for(String file : files) {
			Set<String> topics = new HashSet<>();
			for(String line : load("keywords/" + file)) {
				String[] parts = line.split("=", 2);
				String topic = parts[0].strip();
				if(parts.length != 2 || !topics.add(topic) || (!file.equals("common") && !terms.containsKey(topic)))
					throw new IllegalStateException("Invalid keyword section in " + file + ": " + line);
				for(String value : parts[1].split(",", -1)) {
					String term = normalize(value);
					if(term.isEmpty()) throw new IllegalStateException("Empty keyword in " + file);
					terms.computeIfAbsent(topic, key -> new LinkedHashSet<>()).add(term);
				}
			}
			if(!topics.equals(terms.keySet())) throw new IllegalStateException("Missing keyword topics in " + file);
		}
		// Prefer the longest phrase. CJK words can adjoin other words without spaces.
		terms.forEach((topic, values) -> keywords.put(topic, Pattern.compile(values.stream()
				.sorted(Comparator.comparingInt(String::length).reversed())
				.map(Jokes::keywordPattern).collect(Collectors.joining("|")))));
	}

	private static String keywordPattern(String term) {
		String boundary = "[\\p{L}\\p{M}\\p{N}+&&[^" + CJK.pattern() + "]]";
		String left = CJK.matcher(term).lookingAt() ? "" : "(?<!" + boundary + ")";
		String right = CJK.matcher(term.substring(term.length() - 1)).matches() ? "" : "(?!" + boundary + ")";
		return left + Pattern.quote(term) + right;
	}

	// Keep capacities separate from product codes, including forms like 2x18TB and 18TB+.
	private static final Pattern CAPACITY = Pattern.compile(
			"(?<![\\p{L}\\p{M}\\p{N}+])((?:\\d++x)?\\d++) ?(tb|pb)\\b(?:\\+(?= |$))?");

	String classify(String text) {
		String normalized = CAPACITY.matcher(normalize(text)).replaceAll("$1 $2");
		String best = "";
		long high = 0;
		for(var entry : keywords.entrySet()) {
			long score = entry.getValue().matcher(normalized).results().map(match -> match.group()).distinct()
					.mapToInt(term -> term.equals("signa") ? 1 : term.contains(" ") ? 3 : 2).sum();
			if(score > high) {
				best = entry.getKey();
				high = score;
			}
		}
		return best;
	}

	public String choose(List<String> args, String replyText) {
		return choose("", args, replyText);
	}

	int topicIndex(List<String> args) {
		if(args.isEmpty()) return 0;
		String first = args.getFirst().toLowerCase(Locale.ROOT);
		return keywords.containsKey(first) || first.equals("auto") || first.equals("help") || first.equals("roastme") ? 0 : 1;
	}

	String autoTopic(List<String> args, int index, String replyText) {
		return classify(index + 1 == args.size() ? replyText : String.join(" ", args.subList(index + 1, args.size())));
	}

	public String choose(String room, List<String> args, String replyText) {
		if(args.isEmpty())
			return pick(room, DEFAULT_LANGUAGE, "");
		String first = args.get(0).toLowerCase(Locale.ROOT);
		if(first.equals("help"))
			return HELP;
		int index = topicIndex(args);
		String language = getLanguage(index == 0 ? "" : first);
		if(index == args.size())
			return pick(room, language, "");
		String topic = args.get(index).toLowerCase(Locale.ROOT);
		if(topic.equals("auto")) {
			topic = autoTopic(args, index, replyText);
			if(topic.isEmpty())
				return pick(room, language, "");
		}
		else if(args.size() != index + 1)
			return HELP;
		return keywords.containsKey(topic) ? pick(room, language, topic) : HELP;
	}

	public String roastMe(List<String> args) {
		return roastMe("", args);
	}

	public String roastMe(String room, List<String> args) {
		return roastMe(room, args, "");
	}

	public String roastMe(String room, List<String> args, String mention) {
		String tag = args.isEmpty() ? "en" : args.get(0);
		if(args.size() > 1 || !tag.matches("[a-zA-Z]+([-_][a-zA-Z]+)?")
				|| (getLanguage(tag).equals("en") && !tag.matches("(?i)en([-_][a-z]+)?")))
			return "Use `!roastme` or `!roastme de` without a target.";
		String roast = pick(room, getLanguage(tag), "roastme");
		return mention.isEmpty() ? roast : mention + " " + roast;
	}

	private static List<String> load(String language) {
		String file = "/jokes/" + language + ".txt";
		try (InputStream input = Jokes.class.getResourceAsStream(file)) {
			if(input == null)
				throw new IllegalStateException(file + " is missing");
			return new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.isBlank()).toList();
		}
		catch (IOException e) {
			throw new IllegalStateException("could not read " + file, e);
		}
	}

	/** @return the language of a tag like "de", "pt-BR" or "Cantonese", English if it is unknown */
	static String getLanguage(String tag) {
		String language = tag.toLowerCase(Locale.ROOT).replace('_', '-');
		language = ALIASES.getOrDefault(language, language);
		if(!LANGUAGES.contains(language)) {
			language = language.split("-", 2)[0];
			language = ALIASES.getOrDefault(language, language);
		}
		return LANGUAGES.contains(language) ? language : DEFAULT_LANGUAGE;
	}

	List<String> getAll(String language) {
		return jokes.get(language);
	}

	/** @param tag see {@link #getLanguage(String)} */
	public String tell(String tag) {
		return pick("", getLanguage(tag), "");
	}
}
