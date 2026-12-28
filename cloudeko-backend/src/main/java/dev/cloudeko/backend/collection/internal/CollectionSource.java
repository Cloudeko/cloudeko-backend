package dev.cloudeko.backend.collection.internal;

import com.google.protobuf.InvalidProtocolBufferException;
import dev.cloudeko.backend.api.v1.Field;
import dev.cloudeko.backend.storage.v1.CollectionDefinition;
import java.util.HashMap;
import java.util.Map;

public record CollectionSource(dev.cloudeko.backend.api.v1.Collection collection, Map<String, Integer> numbersByField,
    int lastNumber) {

  static final int FIRST_NUMBER = 10;

  public CollectionSource {
    numbersByField = Map.copyOf(numbersByField);
  }

  static CollectionSource create(dev.cloudeko.backend.api.v1.Collection collection) {
    return new CollectionSource(collection, Map.of(), FIRST_NUMBER - 1).withCollection(collection);
  }

  static CollectionSource create(CollectionDefinition definition) {
    try {
      return new CollectionSource(dev.cloudeko.backend.api.v1.Collection.parseFrom(definition.getCollection()), definition
          .getFieldNumbersMap(), definition.getLastFieldNumber());
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("A stored collection cannot be read.", failure);
    }
  }

  public String getName() {
    return collection.getName();
  }

  CollectionSource withCollection(dev.cloudeko.backend.api.v1.Collection next) {
    Map<String, Integer> numbers = new HashMap<>();
    int last = lastNumber;
    for (Field field : next.getFields().getFieldsList()) {
      Integer number = numbersByField.get(field.getName());
      if (number == null) {
        last++;
        number = last;
      }
      numbers.put(field.getName(), number);
    }
    return new CollectionSource(next, numbers, last);
  }

  CollectionDefinition toDefinition() {
    return CollectionDefinition.newBuilder().setCollection(collection.toByteString()).putAllFieldNumbers(numbersByField)
        .setLastFieldNumber(lastNumber).build();
  }
}
