package dev.cloudeko.backend.client;

import com.google.protobuf.Empty;
import dev.cloudeko.backend.api.v1.FieldTransform;

public class StringTransform<T> {

  private final WriteRequest<T> request;
  private final String field;

  StringTransform(WriteRequest<T> request, String field) {
    this.request = request;
    this.field = field;
  }

  /**
   * Sets the string to the id of the account that makes the call. Saving fails with {@code FAILED_PRECONDITION} when a
   * service makes the call, because it is not an account.
   *
   * @return the request that this field belongs to
   */
  public WriteRequest<T> setSubject() {
    return request.transform(FieldTransform.newBuilder().setField(field).setSubject(Empty.getDefaultInstance()).build());
  }
}
