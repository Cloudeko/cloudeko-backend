package dev.cloudeko.backend.collection.internal;

import dev.cloudeko.database.filter.Filter;
import java.util.List;
import java.util.stream.IntStream;

public record Reference(String collection, List<String> fields, String target, List<String> targetFields,
    Deletion deletion) {

  public Filter createFilter(StoredRecord record) {
    return Filter.and(IntStream.range(0, fields.size()).mapToObj(i -> Filter.eq(fields.get(i), record.getValue(
        targetFields.get(i)))).toList());
  }

  public enum Deletion {
    REJECT,
    CASCADE,
    UNSET
  }
}
