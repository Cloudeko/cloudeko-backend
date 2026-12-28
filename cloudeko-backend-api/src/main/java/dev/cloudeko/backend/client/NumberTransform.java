package dev.cloudeko.backend.client;

import dev.cloudeko.backend.client.impl.RecordType;
import java.math.BigDecimal;

public class NumberTransform<T> {

  private final WriteRequest<T> request;
  private final RecordType<?> type;
  private final String field;

  NumberTransform(WriteRequest<T> request, RecordType<?> type, String field) {
    this.request = request;
    this.type = type;
    this.field = field;
  }

  /**
   * Adds an amount to the stored number.
   *
   * @param amount the amount
   * @return the request that this field belongs to
   */
  public WriteRequest<T> increment(Number amount) {
    return request.transform(type.toIncrement(field, new BigDecimal(amount.toString())));
  }

  /**
   * Subtracts an amount from the stored number.
   *
   * @param amount the amount
   * @return the request that this field belongs to
   */
  public WriteRequest<T> decrement(Number amount) {
    return increment(new BigDecimal(amount.toString()).negate());
  }
}
