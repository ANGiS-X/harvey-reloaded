package harvey.command;

import java.util.List;

/** For platforms where a bot can read past messages. */
public interface ActiveUsers {

	/** @return users that wrote one of the latest messages and still exist, without bots */
	List<String> find(String room, int messages) throws Exception;
}
