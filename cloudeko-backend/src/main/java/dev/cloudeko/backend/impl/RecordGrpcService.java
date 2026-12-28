package dev.cloudeko.backend.impl;

import com.google.protobuf.Descriptors.ServiceDescriptor;
import dev.cloudeko.backend.api.v1.RecordServiceGrpcService;
import dev.cloudeko.backend.connection.internal.ConnectionService;
import dev.cloudeko.backend.record.internal.RecordService;
import io.vertx.core.Handler;
import io.vertx.grpc.common.ServiceMethod;
import io.vertx.grpc.common.ServiceName;
import io.vertx.grpc.server.GrpcServerRequest;
import io.vertx.grpc.server.Service;
import java.util.List;

class RecordGrpcService implements Service {

  private final RecordService records;
  private final ConnectionService connections;

  RecordGrpcService(RecordService records, ConnectionService connections) {
    this.records = records;
    this.connections = connections;
  }

  @Override
  public ServiceName name() {
    return RecordServiceGrpcService.SERVICE_NAME;
  }

  @Override
  public ServiceDescriptor descriptor() {
    return RecordServiceGrpcService.SERVICE_DESCRIPTOR;
  }

  @Override
  public List<ServiceMethod<?, ?>> methods() {
    return RecordServiceGrpcService.all();
  }

  @Override
  @SuppressWarnings("unchecked")
  public <Request, Response> Handler<GrpcServerRequest<Request, Response>> handler(
      ServiceMethod<Request, Response> method) {
    Handler<?> handler = switch (method.methodName()) {
      case "GetStatus" -> new GetStatusHandler();
      case "Connect" -> new ConnectHandler(connections);
      case "Disconnect" -> new DisconnectHandler();
      case "GetSubject" -> new GetSubjectHandler();
      case "CheckPermissions" -> new CheckPermissionsHandler(records);
      case "GetRecord" -> new GetRecordHandler(records);
      case "ListRecords" -> new ListRecordsHandler(records);
      case "CountRecords" -> new CountRecordsHandler(records);
      case "WriteRecords" -> new WriteRecordsHandler(records);
      case "WatchRecords" -> new WatchRecordsHandler(records);
      default -> throw new IllegalArgumentException("The service has no method '" + method.methodName() + "'.");
    };
    return (Handler<GrpcServerRequest<Request, Response>>) handler;
  }
}
