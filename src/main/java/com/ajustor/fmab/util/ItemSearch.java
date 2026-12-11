package com.ajustor.fmab.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Une recherche d'objets avec les règles de JEI : des mots séparés par des espaces (tous doivent
 * correspondre), {@code |} entre des alternatives, {@code -} devant un mot pour l'exclure, des
 * guillemets pour garder les espaces. Un préfixe change ce que vise le mot :
 * <ul>
 *   <li>{@code @} le mod (son identifiant ou son nom) : {@code @create} ;</li>
 *   <li>{@code $} un tag de l'objet : {@code $logs}, {@code $c:ingots} ;</li>
 *   <li>{@code &} l'identifiant de l'objet : {@code &minecraft:stick} ;</li>
 *   <li>sans préfixe, le nom affiché.</li>
 * </ul>
 * Tout se compare sans tenir compte de la casse, et un mot n'a qu'à être contenu dans ce qu'il vise.
 */
public final class ItemSearch {
	/** Ce qu'on sait d'un objet pour le chercher. */
	public record Entry(String name, String id, String modId, String modName, Collection<String> tags) {
	}

	private ItemSearch() {
	}

	public static Predicate<Entry> parse(String query) {
		List<Predicate<Entry>> alternatives = new ArrayList<>();
		for (String alternative : split(query, '|')) {
			Predicate<Entry> all = e -> true;
			for (String token : words(alternative)) {
				Predicate<Entry> word = word(token);
				if (word != null) {
					all = all.and(word);
				}
			}
			alternatives.add(all);
		}
		return e -> alternatives.stream().anyMatch(p -> p.test(e));
	}

	private static Predicate<Entry> word(String token) {
		boolean exclude = token.startsWith("-");
		String rest = exclude ? token.substring(1) : token;
		char prefix = rest.isEmpty() ? ' ' : rest.charAt(0);
		String text = (prefix == '@' || prefix == '$' || prefix == '&' ? rest.substring(1) : rest)
				.replace("\"", "").toLowerCase(Locale.ROOT);
		if (text.isEmpty()) {
			return null;
		}
		Predicate<Entry> match = switch (prefix) {
			case '@' -> e -> has(e.modId(), text) || has(e.modName(), text);
			case '$' -> e -> e.tags().stream().anyMatch(t -> has(t, text));
			case '&' -> e -> has(e.id(), text);
			default -> e -> has(e.name(), text);
		};
		return exclude ? match.negate() : match;
	}

	private static boolean has(String value, String text) {
		return value != null && value.toLowerCase(Locale.ROOT).contains(text);
	}

	/** Les mots d'une alternative : les espaces séparent, sauf entre guillemets. */
	private static List<String> words(String alternative) {
		List<String> words = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		boolean quoted = false;
		for (char c : alternative.toCharArray()) {
			if (c == '"') {
				quoted = !quoted;
				current.append(c);
			} else if (Character.isWhitespace(c) && !quoted) {
				flush(words, current);
			} else {
				current.append(c);
			}
		}
		flush(words, current);
		return words;
	}

	private static List<String> split(String query, char separator) {
		List<String> parts = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		boolean quoted = false;
		for (char c : query.toCharArray()) {
			if (c == '"') {
				quoted = !quoted;
			}
			if (c == separator && !quoted) {
				parts.add(current.toString());
				current.setLength(0);
			} else {
				current.append(c);
			}
		}
		parts.add(current.toString());
		return parts;
	}

	private static void flush(List<String> words, StringBuilder current) {
		if (!current.isEmpty()) {
			words.add(current.toString());
			current.setLength(0);
		}
	}
}
