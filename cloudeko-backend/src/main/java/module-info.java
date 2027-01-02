module dev.cloudeko.backend {

  requires dev.cloudeko.backend.api;
  requires dev.cloudeko.iam;
  requires dev.cloudeko.openfga;
  requires dev.cloudeko.data;
  requires dev.cloudeko.data.postgres;
  requires dev.cloudeko.data.mariadb;
  requires dev.cloudeko.data.sqlserver;
  requires dev.cloudeko.data.sqlite;
  requires dev.cloudeko.data.protobuf;
  requires dev.cloudeko.schema.protobuf;
  requires dev.cloudeko.schema.postgres;
  requires dev.cloudeko.schema.mariadb;
  requires dev.cloudeko.schema.sqlserver;
  requires dev.cloudeko.schema.sqlite;
  requires dev.cloudeko.aip.api;
  requires dev.cloudeko.database;
  requires com.fasterxml.jackson.databind;
  requires com.google.common;
  requires com.google.crypto.tink;
  requires com.google.protobuf;
  requires com.nimbusds.jose.jwt;
  requires oauth2.oidc.sdk;
  requires transitive io.vertx.core;
  requires io.netty.codec.http;
  requires io.vertx.auth.common;
  requires io.vertx.auth.oauth2;
  requires io.vertx.web;
  requires io.vertx.grpc.eventbus;
  requires io.vertx.grpc.client;
  requires io.vertx.grpc.common;
  requires io.vertx.grpc.server;
  requires io.vertx.sql.client;
  requires io.vertx.sql.client.pg;
  requires io.vertx.sql.client.mysql;
  requires io.vertx.sql.client.mssql;
  requires io.vertx.sql.client.jdbc;
  requires org.xerial.sqlitejdbc;
  requires static io.vertx.codegen.api;
  requires static io.vertx.codegen.json;

  provides io.vertx.core.spi.VertxServiceProvider with dev.cloudeko.backend.impl.UserLocal;

  exports dev.cloudeko.backend;
  exports dev.cloudeko.backend.storage.v1 to com.google.protobuf, dev.cloudeko.data.protobuf;
}
