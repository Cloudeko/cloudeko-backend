package dev.cloudeko.backend.collection.internal;

import com.google.protobuf.Any;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType;
import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import com.google.protobuf.Timestamp;
import com.google.protobuf.UnknownFieldSet;
import com.google.protobuf.util.Timestamps;
import dev.cloudeko.data.Backend;
import dev.cloudeko.data.Context;
import dev.cloudeko.data.Database;
import dev.cloudeko.data.Part;
import dev.cloudeko.data.Table;
import dev.cloudeko.data.protobuf.ProtobufExtension;
import dev.cloudeko.database.LockMode;
import dev.cloudeko.database.Query;
import dev.cloudeko.database.filter.Filter;
import dev.cloudeko.database.statement.Statement;
import dev.cloudeko.schema.protobuf.ColumnOptions;
import dev.cloudeko.schema.protobuf.OptionsProto;
import io.vertx.core.Future;
import io.vertx.grpc.common.GrpcStatus;
import io.vertx.grpc.server.StatusException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

public class RecordBackend implements Backend<Message, String> {

  private static final String CREATE_TIME = "create_time";
  private static final int ETAG_BYTES = 16;

  private final Collection collection;
  private final Database database;
  private final Table<Message> table;
  private final SecureRandom random = new SecureRandom();

  public RecordBackend(Collection collection, Database database) {
    this.collection = collection;
    this.database = database;
    this.table = database.table(new ProtobufExtension().model(collection.entityPrototype()).orElseThrow());
  }

  @Override
  public Message prototype() {
    return collection.entityPrototype();
  }

  @Override
  public Database database() {
    return database;
  }

  @Override
  public Table<Message> table() {
    return table;
  }

  public Collection getCollection() {
    return collection;
  }

  public Table<Message> getUnexpiredTable(Instant time) {
    String field = collection.options().getExpireField();
    return field.isEmpty() ? table : table.with(new UnexpiredPart(Filter.or(Filter.isNull(field), Filter.gt(field, time))));
  }

  public Future<Optional<StoredRecord>> findUnexpired(String id, Instant time) {
    Table<Message> unexpiredTable = getUnexpiredTable(time);
    return unexpiredTable.first(unexpiredTable.query().where(Filter.eq(Collection.ID, id)))
        .map(entity -> entity.map(this::toStoredRecord));
  }

  public Filter createExpiredFilter(Instant time) {
    String field = collection.options().getExpireField();
    return field.isEmpty() ? Filter.in(Collection.ID, List.of()) : Filter.lte(field, time);
  }

  public StoredRecord toStoredRecord(Message entity) {
    return new StoredRecord(collection, entity);
  }

  public Future<List<StoredRecord>> lockRecords(Query query) {
    return list(query.lock(LockMode.UPDATE)).map(entities -> entities.stream().map(this::toStoredRecord).toList());
  }

  public String createEtag() {
    byte[] bytes = new byte[ETAG_BYTES];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  public StoredRecord read(Any message) {
    Message record = collection.format().read(message);
    checkTimes(record);
    return toStoredRecord(toMessage(record, collection.entityPrototype()));
  }

  private void checkTimes(Message message) {
    message.getAllFields().forEach((field, value) -> {
      if (field.getJavaType() == JavaType.MESSAGE) {
        List<?> messages = field.isRepeated() ? (List<?>) value : List.of(value);
        messages.forEach(element -> checkTime(field, (Message) element));
      }
    });
  }

  private void checkTime(FieldDescriptor field, Message message) {
    Descriptor type = message.getDescriptorForType();
    if (!type.getFullName().equals(Timestamp.getDescriptor().getFullName())) {
      checkTimes(message);
      return;
    }
    long seconds = (Long) message.getField(type.findFieldByName("seconds"));
    int nanos = (Integer) message.getField(type.findFieldByName("nanos"));
    if (!Timestamps.isValid(seconds, nanos)) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + field.getName()
          + "' must be a time between the years 1 and 9999.");
    }
  }

  public Any write(StoredRecord record) {
    return collection.format().write(toMessage(record.entity(), collection.prototype()));
  }

  public FieldDescriptor getWritableField(String name) {
    FieldDescriptor field = collection.entityPrototype().getDescriptorForType().findFieldByName(name);
    if (field == null) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Collection '" + collection.getName() + "' has no"
          + " field '" + name
          + "' that a call can write.");
    }
    if (!isWritable(field)) {
      throw new StatusException(GrpcStatus.INVALID_ARGUMENT, "Field '" + name + "' of '" + collection.getName()
          + "' is written by the service alone.");
    }
    return field;
  }

  public List<FieldDescriptor> getWritableFields() {
    return collection.entityPrototype().getDescriptorForType().getFields().stream().filter(this::isWritable).toList();
  }

  public boolean isWritable(FieldDescriptor field) {
    ColumnOptions column = field.getOptions().getExtension(OptionsProto.column);
    boolean isBuiltInCreateTime = collection.service().equals(CollectionCatalog.BUILT_IN_SERVICE)
        && field.getName().equals(CREATE_TIME);
    return !field.getName().equals(Collection.ID) && !field.getName().equals(Collection.ETAG) && !isBuiltInCreateTime && column
        .getGenerated().isEmpty() && column.getRewrite().isEmpty();
  }

  private Message toMessage(Message source, Message target) {
    if (source.getDescriptorForType() == target.getDescriptorForType()) {
      return source;
    }
    try {
      return target.newBuilderForType().mergeFrom(source.toByteString()).setUnknownFields(UnknownFieldSet
          .getDefaultInstance()).build();
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("A record of '" + collection.getName() + "' does not fit its entity.", failure);
    }
  }

  private record UnexpiredPart(Filter filter) implements Part {

    @Override
    public Statement shape(Statement statement, Context<?> context) {
      return statement.where(filter);
    }
  }
}
