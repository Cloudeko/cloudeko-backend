package dev.cloudeko.backend.client.impl;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

class FilterTemplate {

  private static final String PLACEHOLDER = "{}";
  private static final Pattern ESCAPE = Pattern.compile("\\\\.|\"");

  private final String text;
  private final FilterLiteral literal = new FilterLiteral();

  FilterTemplate(String text) {
    this.text = text;
  }

  String toFilter(Object... values) {
    StringBuilder filter = new StringBuilder();
    int valueIndex = 0;
    int position = 0;
    while (position < text.length()) {
      char character = text.charAt(position);
      if (character == '"' || character == '\'') {
        int end = findQuoteEnd(position);
        String literal = text.substring(position, end);
        filter.append(character == '"' ? literal : toDoubleQuotes(literal));
        position = end;
      } else if (text.startsWith(PLACEHOLDER, position)) {
        if (valueIndex == values.length) {
          throw new IllegalArgumentException("Filter '" + text + "' has more '{}' than the " + values.length + " values.");
        }
        filter.append(literal.toLiteral(values[valueIndex++]));
        position += PLACEHOLDER.length();
      } else {
        filter.append(character);
        position++;
      }
    }
    if (valueIndex < values.length) {
      throw new IllegalArgumentException("Filter '" + text + "' has fewer '{}' than the " + values.length + " values.");
    }
    return filter.toString();
  }

  private int findQuoteEnd(int start) {
    int position = start + 1;
    while (position < text.length()) {
      char character = text.charAt(position);
      if (character == text.charAt(start)) {
        return position + 1;
      }
      position += character == '\\' ? 2 : 1;
    }
    throw new IllegalArgumentException("Filter '" + text + "' is not valid: the quote at position " + start
        + " has no end.");
  }

  private String toDoubleQuotes(String literal) {
    return '"' + ESCAPE.matcher(literal.substring(1, literal.length() - 1)).replaceAll(match -> Matcher.quoteReplacement(
        switch (match.group()) {
          case "\\'" -> "'";
          case "\"" -> "\\\"";
          default -> match.group();
        })) + '"';
  }
}
