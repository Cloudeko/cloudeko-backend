package dev.cloudeko.backend.client.impl;

import com.google.protobuf.ProtocolMessageEnum;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

class FilterLiteral {

  String toLiteral(Object value) {
    return switch (value) {
      case String text when text.contains("*") -> throw new IllegalArgumentException(
          "A string value of a filter must not contain '*', which is a wildcard.");
      case String text -> quote(text);
      case ProtocolMessageEnum constant -> constant.getValueDescriptor().getName();
      case Boolean isTrue -> isTrue.toString();
      case Number number -> new BigDecimal(number.toString()).toPlainString();
      case Instant time -> quote(time.toString());
      case Duration duration -> BigDecimal.valueOf(duration.toNanos(), 9).stripTrailingZeros().toPlainString() + "s";
      case null -> throw new IllegalArgumentException("A value of a filter must not be null.");
      default -> throw new IllegalArgumentException("A filter does not support values of the type"
          + " '" + value.getClass().getName()
          + "'.");
    };
  }

  String quote(String text) {
    StringBuilder literal = new StringBuilder("\"");
    text.chars().forEach(character -> {
      if (character == '"' || character == '\\') {
        literal.append('\\').append((char) character);
      } else if (character < ' ') {
        literal.append("\\u%04x".formatted(character));
      } else {
        literal.append((char) character);
      }
    });
    return literal.append('"').toString();
  }
}
