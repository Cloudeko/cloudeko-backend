package dev.cloudeko.backend.collection.internal;

import com.google.protobuf.Any;
import com.google.protobuf.Message;

/**
 * The format in which clients send and receive the records of a collection. This is JSON when the collection was
 * built from fields, and otherwise the message from which it was built.
 */
public interface RecordFormat {

  /**
   * Reads a record that a client has sent. It throws a {@code StatusException} with {@code INVALID_ARGUMENT} when the
   * record does not fit the collection.
   */
  Message read(Any message);

  /**
   * Writes a stored record in this format.
   */
  Any write(Message record);

  /**
   * Returns whether a field without a value has the zero value of its type, such as {@code 0} or an empty string.
   * Otherwise, the field has no value.
   */
  boolean hasZeroValues();
}
