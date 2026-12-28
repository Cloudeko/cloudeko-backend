module dev.cloudeko.backend.api {

  requires transitive com.google.protobuf;
  requires transitive dev.cloudeko.database;
  requires transitive io.vertx.core;
  requires transitive io.vertx.grpc.common;
  requires com.google.protobuf.util;
  requires transitive io.vertx.auth.common;
  requires io.vertx.grpc.client;
  requires static io.vertx.grpc.server;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  exports dev.cloudeko.backend.api.v1;
  exports dev.cloudeko.backend.client;
}
