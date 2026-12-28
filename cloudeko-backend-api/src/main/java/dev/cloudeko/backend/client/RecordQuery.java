package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.CountRecordsRequest;
import dev.cloudeko.backend.api.v1.CountRecordsResponse;
import dev.cloudeko.backend.api.v1.DeleteRecords;
import dev.cloudeko.backend.api.v1.ListRecordsRequest;
import dev.cloudeko.backend.api.v1.Query;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcClient;
import dev.cloudeko.backend.api.v1.UpdateRecords;
import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.client.impl.FilterText;
import dev.cloudeko.backend.client.impl.RecordType;
import dev.cloudeko.backend.client.impl.RecordValues;
import dev.cloudeko.database.filter.Filter;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.core.streams.ReadStream;
import java.util.Set;

/**
 * A query for the records of a collection. {@link RecordCollection#query()} returns it.
 *
 * <p>
 * A query without a filter finds every record that the account can read. The {@code where} methods narrow it down, and
 * {@link #orderBy(String)} sorts it. They return a new query and do not change this one, so a query can be used many
 * times:
 *
 * <pre>{@code
 * RecordQuery<JsonObject> active = alarms.query().where("state = 'active'");
 *
 * active.count();
 * active.where("project = {}", project).orderBy("create_time desc").page(50, "");
 * }</pre>
 *
 * <p>
 * A query also changes many records at once, with {@link #update()} and {@link #delete()}.
 *
 * <h2><a id="filters">Filters</a></h2>
 *
 * <p>
 * A filter is a text in the filter language of <a href="https://google.aip.dev/160">AIP-160</a>:
 *
 * <table>
 * <caption>Examples of filters</caption>
 * <tr>
 * <th>Filter</th>
 * <th>Records that it finds</th>
 * </tr>
 * <tr>
 * <td>{@code state = 'active'}</td>
 * <td>The state is {@code active}</td>
 * </tr>
 * <tr>
 * <td>{@code priority > 2 AND NOT state = 'cleared'}</td>
 * <td>Both conditions are true</td>
 * </tr>
 * <tr>
 * <td>{@code signal = 'boiler/*'}</td>
 * <td>The signal starts with {@code boiler/}</td>
 * </tr>
 * </table>
 *
 * <p>
 * Do not concatenate a value into the text of a filter, because the value could then change what the filter means.
 * Write {@code {}} in its place, and pass the value as an argument. {@link #where(String, Object...)} inserts it
 * safely.
 *
 * @param <M> the type of the records: {@link JsonObject}, or a message from a proto file
 */
public class RecordQuery<M> {

  private final Backend backend;
  private final RecordType<M> type;
  private final String filter;
  private final String order;

  RecordQuery(Backend backend, RecordType<M> type, String filter, String order) {
    this.backend = backend;
    this.type = type;
    this.filter = filter;
    this.order = order;
  }

  /**
   * Returns a query that finds only the records that also match a <a href="#filters">filter</a>:
   *
   * <pre>{@code
   * alarms.query().where("project = {} AND priority > {}", project, 2);
   * }</pre>
   *
   * <p>
   * This query and the new filter must both match. A filter from an untrusted source can therefore narrow the query
   * down, but it can never find more records.
   *
   * @param filter the filter, in which each {@code {}} outside of quotes stands for the next value
   * @param values the values. Each one is a {@code String} without a {@code *}, a {@code Number}, a {@code Boolean}, an
   * enum constant from a proto file, an {@code Instant}, or a {@code Duration}
   * @return the new query
   * @throws IllegalArgumentException when the text is not a valid filter, or when a value does not fit the filter
   */
  public RecordQuery<M> where(String filter, Object... values) {
    return addCondition(new FilterText(type).format(filter, values));
  }

  /**
   * Returns a query that finds only the records that also match a filter object. This is useful when code decides which
   * conditions a filter has:
   *
   * <pre>{@code
   * RecordQuery<JsonObject> query = alarms.query();
   * if (!states.isEmpty()) {
   *   query = query.where(Filter.in("state", states));
   * }
   * }</pre>
   *
   * @param filter the filter, with the names of fields as its columns
   * @return the new query
   * @throws IllegalArgumentException when a field does not exist, when a value does not fit, or when the filter can
   * only run inside a database, such as a subquery
   */
  public RecordQuery<M> where(Filter filter) {
    return addCondition(new FilterText(type).format(filter));
  }

  /**
   * Returns a query that sorts the records. A query without an order sorts them by their id.
   *
   * @param order the names of the fields, separated by commas. Each one can be followed by {@code desc}, as in
   * {@code priority desc, create_time}
   * @return the new query
   */
  public RecordQuery<M> orderBy(String order) {
    return new RecordQuery<>(backend, type, filter, order);
  }

  /**
   * Reads one page of records. To read the next page, call this method again with the {@link RecordPage#nextToken()} of
   * the page before.
   *
   * @param size the maximum number of records on the page, from 1 to 1000
   * @param token the token of the page, or an empty string for the first page
   * @return a future that completes with the page
   */
  public Future<RecordPage<M>> page(int size, String token) {
    return backend.send(RecordServiceGrpcClient.ListRecords, ListRecordsRequest.newBuilder().setQuery(toQuery())
        .setOrderBy(order).setPageSize(size).setPageToken(token).build()).map(
            response -> new RecordPage<>(response
                .getRecordsList().stream().map(type::unpack).toList(), response.getNextPageToken()));
  }

  /**
   * Reads the first record that this query finds.
   *
   * @return a future that completes with the record, or with {@code null} when the query finds none
   */
  public Future<M> first() {
    return page(1, "").map(page -> page.records().isEmpty() ? null : page.records().getFirst());
  }

  /**
   * Counts the records that this query finds.
   *
   * @return a future that completes with the number of records
   */
  public Future<Long> count() {
    return backend.send(RecordServiceGrpcClient.CountRecords, CountRecordsRequest.newBuilder().setQuery(toQuery())
        .build()).map(CountRecordsResponse::getCount);
  }

  /**
   * Returns a stream of every record that this query finds. It starts when it gets a handler. It reads the records in
   * pages, so a large collection does not have to fit into memory.
   *
   * @return the stream
   */
  public ReadStream<M> stream() {
    return new PageStream<>(backend.vertx().getOrCreateContext(), this);
  }

  /**
   * Returns a watch that reports the records of this query and every change to them. It starts when it gets a handler.
   *
   * @return the watch
   * @throws IllegalStateException when this query has an order, which a watch does not support
   */
  public Watch<M> watch() {
    if (!order.isEmpty()) {
      throw new IllegalStateException("A query with an order cannot be watched.");
    }
    return new Watch<>(backend, type, toQuery());
  }

  /**
   * Updates every record that this query finds, when the returned request is saved:
   *
   * <pre>{@code
   * alarms.query().where("project = {}", project).update().set("state", "cleared").save();
   * }</pre>
   *
   * <p>
   * The records are updated together. Saving fails with {@code RESOURCE_EXHAUSTED}, and changes nothing, when the query
   * finds more than 10,000 records.
   *
   * @return the request, which completes with the number of updated records
   */
  public WriteRequest<Long> update() {
    return new WriteRequest<>(backend, new RecordValues<>(type, type.createRecord(), Set.of()), values -> Write.newBuilder()
        .setUpdateRecords(UpdateRecords.newBuilder().setQuery(toQuery()).setValues(values.toAny()).setFields(values
            .toFieldMask()).addAllTransforms(values.getTransforms()))
        .build(), WriteResponse::getCount);
  }

  /**
   * Deletes every record that this query finds. The call fails with {@code RESOURCE_EXHAUSTED}, and deletes nothing,
   * when the query finds more than 10,000 records.
   *
   * @return a future that completes with the number of deleted records
   */
  public Future<Long> delete() {
    return backend.write(Write.newBuilder().setDeleteRecords(DeleteRecords.newBuilder().setQuery(toQuery())).build()).map(
        WriteResponse::getCount);
  }

  Query toQuery() {
    return Query.newBuilder().setCollection(type.getName()).setFilter(filter).build();
  }

  private RecordQuery<M> addCondition(String condition) {
    if (condition.isBlank()) {
      return this;
    }
    return new RecordQuery<>(backend, type, filter.isEmpty() ? condition : "(" + filter + ") AND (" + condition + ")",
        order);
  }
}
