package com.dynacrown.realmlogin.paper;

import com.dynacrown.realmlogin.core.Door;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import org.apache.logging.log4j.message.Message;

/**
 * Keeps passwords out of the server's log. A Paper server writes down every command its players
 * type, "/login my-password" among them; this stands before the log and leaves those lines out.
 */
final class LogHush extends AbstractFilter {
	private LogHush() {
	}

	/** Puts the filter before the server's log. */
	static LogHush put() {
		LogHush hush = new LogHush();
		hush.start();
		((Logger) LogManager.getRootLogger()).addFilter(hush);
		return hush;
	}

	/** Takes it away again. */
	void take() {
		((Logger) LogManager.getRootLogger()).getContext().getConfiguration().removeFilter(this);
		stop();
	}

	private static Filter.Result about(String line) {
		return Door.tellsPassword(line) ? Filter.Result.DENY : Filter.Result.NEUTRAL;
	}

	@Override
	public Filter.Result filter(LogEvent event) {
		Message message = event == null ? null : event.getMessage();
		return message == null ? Filter.Result.NEUTRAL : about(message.getFormattedMessage());
	}

	@Override
	public Filter.Result filter(Logger logger, Level level, Marker marker, Message message, Throwable t) {
		return message == null ? Filter.Result.NEUTRAL : about(message.getFormattedMessage());
	}

	@Override
	public Filter.Result filter(Logger logger, Level level, Marker marker, Object message, Throwable t) {
		return message == null ? Filter.Result.NEUTRAL : about(message.toString());
	}

	@Override
	public Filter.Result filter(Logger logger, Level level, Marker marker, String message, Object... params) {
		if (message == null) return Filter.Result.NEUTRAL;
		if (params == null || params.length == 0) return about(message);
		// "{} issued server command: {}", with the name and the command apart: put together as the log would.
		StringBuilder line = new StringBuilder();
		int from = 0, next = 0;
		while (next < params.length) {
			int at = message.indexOf("{}", from);
			if (at < 0) break;
			line.append(message, from, at).append(params[next++]);
			from = at + 2;
		}
		line.append(message.substring(from));
		return about(line.toString());
	}
}
