package dev.cloudeko.backend.client;

import java.util.List;

/**
 * One page of the records that a query finds. The {@code nextToken} is empty on the last page. On every other page,
 * {@link RecordQuery#page(int, String)} accepts it to read the page that follows.
 *
 * @param records the records of the page
 * @param nextToken the token of the next page, or an empty string on the last page
 * @param <M> the type of the records
 */
public record RecordPage<M>(List<M> records, String nextToken) {

  public RecordPage {
    records = List.copyOf(records);
  }
}
