package dev.cloudeko.backend.collection.internal;

import dev.cloudeko.aip.aip160.Filter.And;
import dev.cloudeko.aip.aip160.Filter.Condition;
import dev.cloudeko.aip.aip160.Filter.Global;
import dev.cloudeko.aip.aip160.Filter.Not;
import dev.cloudeko.aip.aip160.Filter.Or;
import dev.cloudeko.aip.aip160.Filter.Restriction;
import dev.cloudeko.aip.aip160.Filter.StringLiteral;
import dev.cloudeko.aip.aip160.InvalidFilterException;
import dev.cloudeko.database.filter.Filter;
import dev.cloudeko.database.filter.Text;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The filter of a rule. It is written in the language of AIP-160, where strings are in double quotes. A rule can also
 * have them in single quotes. The word {@code {subject}} stands for the id of the account that makes the call.
 */
public class RuleFilter {

  private static final String SUBJECT = "{subject}";
  private static final Pattern QUOTED = Pattern.compile("'(?:\\\\.|[^'\\\\])*'|\"(?:\\\\.|[^\"\\\\])*\"|'");
  private static final Pattern ESCAPE = Pattern.compile("\\\\.|\"");

  private final Condition condition;
  private final Set<String> fields;

  public RuleFilter(String text) {
    this.condition = Filter.of(QUOTED.matcher(text).replaceAll(match -> Matcher.quoteReplacement(toDoubleQuotes(match))))
        .parsed().condition();
    this.fields = condition == null
        ? Set.of()
        : listFields(condition).collect(Collectors.toUnmodifiableSet());
    decide("");
  }

  public Decision decide(String subject) {
    return condition == null
        ? new Decision.EveryRecord()
        : new Decision.MatchingRecords(
            new Text(new dev.cloudeko.aip.aip160.Filter(replaceSubject(condition, subject))).translate(
                Set.of()));
  }

  public Set<String> getFields() {
    return fields;
  }

  private Stream<String> listFields(Condition condition) {
    return switch (condition) {
      case And and -> and.operands().stream().flatMap(this::listFields);
      case Or or -> or.operands().stream().flatMap(this::listFields);
      case Not not -> listFields(not.operand());
      case Restriction restriction -> Stream.of(restriction.fieldPath().segments().getFirst());
      case Global global -> throw new InvalidFilterException("the term '%s' does not compare a field", global.value());
    };
  }

  private Condition replaceSubject(Condition condition, String subject) {
    return switch (condition) {
      case And and -> new And(and.operands().stream().map(operand -> replaceSubject(operand, subject)).toList());
      case Or or -> new Or(or.operands().stream().map(operand -> replaceSubject(operand, subject)).toList());
      case Not not -> new Not(replaceSubject(not.operand(), subject));
      case Restriction restriction when restriction.value().input().equals(SUBJECT) -> new Restriction(restriction
          .fieldPath(), restriction.operator(), new StringLiteral(subject, false));
      default -> condition;
    };
  }

  private String toDoubleQuotes(MatchResult literal) {
    String text = literal.group();
    if (text.equals("'")) {
      throw new InvalidFilterException("the quote at position %s has no end", literal.start());
    }
    if (text.startsWith("\"")) {
      return text;
    }
    return '"' + ESCAPE.matcher(text.substring(1, text.length() - 1)).replaceAll(match -> Matcher.quoteReplacement(
        switch (match.group()) {
          case "\\'" -> "'";
          case "\"" -> "\\\"";
          default -> match.group();
        })) + '"';
  }
}
