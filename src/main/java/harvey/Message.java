package harvey;

import java.util.ArrayList;
import java.util.List;

/**
 * A message for any platform. Texts use **bold**, `code`, [label](url), &lt;@user>, &lt;t:seconds:d> or
 * &lt;t:seconds:R>, and commands like !bal. The adapters translate that if needed.
 *
 * @param title may be null
 * @param footer may be null
 */
public record Message(String title, String text, List<Field> fields, String footer) {

	/** @param inline true if it may be shown next to other fields */
	public record Field(String name, String text, boolean inline) {
	}

	public Message {
		fields = List.copyOf(fields);
	}

	public static Message text(String text) {
		return new Message(null, text, List.of(), null);
	}

	public static Message of(String title, String text) {
		return new Message(title, text, List.of(), null);
	}

	public Message withField(String name, String text, boolean inline) {
		List<Field> all = new ArrayList<>(fields);
		all.add(new Field(name, text, inline));
		return new Message(title, this.text, all, footer);
	}

	public Message withFooter(String footer) {
		return new Message(title, text, fields, footer);
	}

	/** @return true if there is nothing but the text */
	public boolean isPlain() {
		return title == null && footer == null && fields.isEmpty();
	}
}
