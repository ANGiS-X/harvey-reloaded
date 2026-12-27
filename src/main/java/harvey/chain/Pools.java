package harvey.chain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Loads the configured contracts of one kind, and keeps the result for a while. */
class Pools<P> {

	private static final Logger log = LoggerFactory.getLogger(Pools.class);

	interface Source<P> {
		P load(String id) throws Exception;
	}

	/** @param isComplete false if some pools could not be read */
	record Result<P>(List<P> pools, boolean isComplete) {
	}

	private record Entry<P>(P pool, long time) {
	}

	private final List<String> ids;
	private final long cacheMillis;
	private final Source<P> source;
	private final Map<String, Entry<P>> cache = new ConcurrentHashMap<>();

	Pools(List<String> ids, long cacheMillis, Source<P> source) {
		this.ids = ids;
		this.cacheMillis = cacheMillis;
		this.source = source;
	}

	/** @param setting contract IDs separated by ; */
	static List<String> parseIds(String setting) {
		List<String> ids = new ArrayList<>();
		for (String id : setting.split(";")) {
			if(id.isBlank())
				continue;
			if(!id.trim().matches("\\d{1,20}"))
				throw new IllegalArgumentException("'" + id.trim() + "' is not the numeric ID of a pool");
			ids.add(id.trim());
		}
		return ids;
	}

	/** @return the pools in the order of the configuration */
	synchronized Result<P> get() throws Exception {
		List<P> pools = ids.parallelStream().map(this::load).filter(Objects::nonNull).toList();
		if(pools.isEmpty() && !ids.isEmpty())
			throw new Exception("none of the pools could be read");
		return new Result<>(pools, pools.size() == ids.size());
	}

	private P load(String id) {
		Entry<P> entry = cache.get(id);
		if(entry == null || System.currentTimeMillis() - entry.time > cacheMillis) {
			try {
				entry = new Entry<>(source.load(id), System.currentTimeMillis());
			}
			catch (Exception e) {
				log.warn("could not read the pool {}: {}", id, e.toString());
				return null;
			}
			cache.put(id, entry);
		}
		return entry.pool;
	}
}
