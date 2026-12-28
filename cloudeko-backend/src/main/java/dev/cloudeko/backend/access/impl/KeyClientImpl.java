package dev.cloudeko.backend.access.impl;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Struct;
import com.google.protobuf.util.JsonFormat;
import dev.cloudeko.backend.access.internal.KeyClient;
import dev.cloudeko.iam.access.v1.AccessGrpcClient;
import dev.cloudeko.iam.access.v1.CreateObjectRequest;
import dev.cloudeko.iam.crypto.v1.Algorithm;
import dev.cloudeko.iam.crypto.v1.CreateKeyRequest;
import dev.cloudeko.iam.crypto.v1.CryptographyGrpcClient;
import dev.cloudeko.iam.crypto.v1.Expected;
import dev.cloudeko.iam.crypto.v1.KeyVersion;
import dev.cloudeko.iam.crypto.v1.ListKeyVersionsRequest;
import dev.cloudeko.iam.crypto.v1.SignRequest;
import dev.cloudeko.iam.crypto.v1.SignResponse;
import dev.cloudeko.iam.crypto.v1.VerifyRequest;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import io.vertx.grpc.common.GrpcStatus;
import java.util.List;
import java.util.Optional;

class KeyClientImpl extends IamClient implements KeyClient {

  private static final String PREFIX = "keys/";

  private final CryptographyGrpcClient cryptography;

  KeyClientImpl(CryptographyGrpcClient cryptography) {
    this.cryptography = cryptography;
  }

  Future<Void> create(AccessGrpcClient access) {
    CreateObjectRequest installation = CreateObjectRequest.newBuilder()
        .setSubject(SYSTEM)
        .setName(AccessDeclaration.INSTALLATION)
        .build();
    return ignoreStatus(GrpcStatus.ALREADY_EXISTS, access.createObject(installation)).compose(_ -> Future.join(
        create(SESSIONS, Algorithm.HMAC_SHA256),
        create(FACTORS, Algorithm.AES256_GCM),
        create(ACCESS_TOKENS, Algorithm.ES256),
        create(TOKENS, Algorithm.ES256),
        create(ID_TOKENS, Algorithm.RS256))).mapEmpty();
  }

  @Override
  public Future<String> sign(String key, String type, JsonObject claims) {
    SignRequest.Builder request = SignRequest.newBuilder().setSubject(SYSTEM).setKey(key).setType(type);
    try {
      JsonFormat.parser().merge(claims.encode(), request.getClaimsBuilder());
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("The claims of a token cannot be written.", failure);
    }
    return cryptography.sign(request.build()).map(SignResponse::getToken);
  }

  @Override
  public Future<Optional<JsonObject>> verify(Expected expected, String token) {
    VerifyRequest request = VerifyRequest.newBuilder()
        .setSubject(SYSTEM)
        .setKey(TOKENS)
        .setToken(token)
        .setExpected(expected)
        .build();
    return cryptography.verify(request).map(response -> response.hasVerified()
        ? Optional.of(toJson(response.getVerified().getClaims()))
        : Optional.empty());
  }

  @Override
  public Future<List<JsonObject>> listPublicKeys() {
    return Future.all(listPublicKeys(TOKENS), listPublicKeys(ID_TOKENS)).map(keys -> keys.<List<JsonObject>> list().stream()
        .flatMap(List::stream)
        .toList());
  }

  private Future<List<JsonObject>> listPublicKeys(String key) {
    ListKeyVersionsRequest request = ListKeyVersionsRequest.newBuilder().setSubject(SYSTEM).setKey(key).build();
    return cryptography.listKeyVersions(request).map(response -> response.getVersionsList().stream()
        .filter(version -> version.getState() == KeyVersion.State.ENABLED)
        .map(version -> toJson(version.getPublicKey()))
        .toList());
  }

  private JsonObject toJson(Struct message) {
    try {
      return new JsonObject(JsonFormat.printer().print(message));
    } catch (InvalidProtocolBufferException failure) {
      throw new IllegalStateException("A message of the key service cannot be read as JSON.", failure);
    }
  }

  private Future<Void> create(String name, Algorithm algorithm) {
    CreateKeyRequest request = CreateKeyRequest.newBuilder()
        .setSubject(SYSTEM)
        .setKeyId(name.substring(PREFIX.length()))
        .setParent(AccessDeclaration.INSTALLATION)
        .setAlgorithm(algorithm)
        .build();
    return ignoreStatus(GrpcStatus.ALREADY_EXISTS, cryptography.createKey(request));
  }
}
