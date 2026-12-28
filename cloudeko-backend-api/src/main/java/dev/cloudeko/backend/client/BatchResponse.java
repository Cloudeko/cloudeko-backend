package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.Write;
import dev.cloudeko.backend.api.v1.WriteResponse;
import dev.cloudeko.backend.client.impl.RecordType;
import java.util.List;
import java.util.stream.IntStream;

/**
 * The records that a {@link Batch} has written and deleted. They are selected by their collection, because a batch can
 * write to more than one.
 */
public class BatchResponse {

  private final List<Write> writes;
  private final List<WriteResponse> responses;

  BatchResponse(List<Write> writes, List<WriteResponse> responses) {
    this.writes = List.copyOf(writes);
    this.responses = responses;
  }

  /**
   * Returns the records that were created, updated, or upserted, as they were stored. Records that were updated by a
   * query are not included.
   *
   * @param collection the collection of the records
   * @param <M> the type of the records
   * @return the records, in the order of their writes
   */
  public <M> List<M> getRecords(RecordCollection<M> collection) {
    return read(collection.type, false);
  }

  /**
   * Returns the records that were deleted, as they were before.
   *
   * @param collection the collection of the records
   * @param <M> the type of the records
   * @return the records, in the order of their writes
   */
  public <M> List<M> getDeletedRecords(RecordCollection<M> collection) {
    return read(collection.type, true);
  }

  private <M> List<M> read(RecordType<M> type, boolean isDelete) {
    return IntStream.range(0, responses.size())
        .filter(index -> isDelete == (writes.get(index).hasDelete() || writes.get(index).hasDeleteRecords()))
        .boxed().flatMap(index -> responses.get(index).getRecordsList().stream())
        .filter(type::matches).map(type::unpack).toList();
  }
}
