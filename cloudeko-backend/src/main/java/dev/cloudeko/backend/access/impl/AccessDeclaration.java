package dev.cloudeko.backend.access.impl;

import static dev.cloudeko.backend.access.impl.TypeDeclaration.ADMIN;
import static dev.cloudeko.backend.access.impl.TypeDeclaration.PARENT;
import static dev.cloudeko.backend.access.internal.ExchangeClient.ACCOUNT_KIND;
import static dev.cloudeko.backend.access.internal.ExchangeClient.ADD_PASSKEY;
import static dev.cloudeko.backend.access.internal.ExchangeClient.ADD_PROVIDER;
import static dev.cloudeko.backend.access.internal.ExchangeClient.ADD_RECOVERY_CODES;
import static dev.cloudeko.backend.access.internal.ExchangeClient.ADD_TOTP;
import static dev.cloudeko.backend.access.internal.ExchangeClient.CHANGE_PASSWORD;
import static dev.cloudeko.backend.access.internal.ExchangeClient.NEW_PASSWORD_SUFFIX;
import static dev.cloudeko.backend.access.internal.ExchangeClient.RECOVER;
import static dev.cloudeko.backend.access.internal.ExchangeClient.SET_PASSWORD;
import static dev.cloudeko.backend.access.internal.ExchangeClient.SIGN_IN;
import static dev.cloudeko.backend.access.internal.ExchangeClient.SIGN_IN_AT_PROVIDER;
import static dev.cloudeko.backend.access.internal.ExchangeClient.SIGN_IN_WITH_TWO_FACTORS;

import dev.cloudeko.backend.access.internal.AccountName;
import dev.cloudeko.iam.schema.v1.Declaration;
import dev.cloudeko.iam.schema.v1.ExchangeDefinition;
import dev.cloudeko.iam.schema.v1.ExchangeDefinition.Completion;
import dev.cloudeko.iam.schema.v1.ExchangeDefinition.Input;
import dev.cloudeko.iam.schema.v1.IdentifierKind;
import dev.cloudeko.iam.schema.v1.Stage;
import dev.cloudeko.iam.schema.v1.Stage.Factor;
import dev.cloudeko.iam.schema.v1.Type;
import java.util.List;

/**
 * What the backend declares in Cloudeko IAM: the types that its keys and accounts need, and the ways to sign in. It is
 * the same for every installation, because the roles and records are not in Cloudeko IAM.
 */
class AccessDeclaration {
  private static final String INSTALLATION_TYPE = "cloudeko.backend.v1.Installation";
  private static final String KEY_TYPE = "iam.cloudeko.dev/Key";
  static final String INSTALLATION = INSTALLATION_TYPE + ":installation";
  private static final Stage ONE_FACTOR = Stage.newBuilder().setFactors(1).build();
  private static final Stage TWO_FACTORS = Stage.newBuilder().setFactors(2).build();
  private static final Stage NEW_PASSWORD = Stage.newBuilder().setEnrol(Factor.PASSWORD).build();
  private static final List<String> KEY_RELATIONS = List.of("viewer", "encrypter", "decrypter", "signer", "verifier");

  Declaration toMessage() {
    return Declaration.newBuilder()
        .addTypes(createInstallationType())
        .addTypes(createAccountType())
        .addTypes(createKeyType())
        .addIdentifierKinds(IdentifierKind.newBuilder().setName(ACCOUNT_KIND).setMatch(
            "value.matches('^[a-z]([a-z0-9-]{0,61}[a-z0-9])?$')").setReceivesCodes(true))
        .addAllExchanges(createExchangeDefinitions())
        .build();
  }

  private List<ExchangeDefinition> createExchangeDefinitions() {
    return List.of(
        createExchangeDefinition(SIGN_IN, Input.IDENTIFIER, List.of(ONE_FACTOR), Completion.ISSUE_SESSION),
        createExchangeDefinition(SIGN_IN + NEW_PASSWORD_SUFFIX, Input.IDENTIFIER, List.of(ONE_FACTOR, NEW_PASSWORD),
            Completion.ACTIVATE_FACTOR, Completion.ISSUE_SESSION),
        createExchangeDefinition(SIGN_IN_WITH_TWO_FACTORS, Input.IDENTIFIER, List.of(ONE_FACTOR, TWO_FACTORS),
            Completion.ISSUE_SESSION),
        createExchangeDefinition(SIGN_IN_WITH_TWO_FACTORS + NEW_PASSWORD_SUFFIX, Input.IDENTIFIER,
            List.of(ONE_FACTOR, TWO_FACTORS,
                NEW_PASSWORD),
            Completion.ACTIVATE_FACTOR, Completion.ISSUE_SESSION),
        createExchangeDefinition(SIGN_IN_AT_PROVIDER, Input.NONE, List.of(ONE_FACTOR), Completion.ISSUE_SESSION),
        createExchangeDefinition(SET_PASSWORD, Input.SUBJECT, List.of(NEW_PASSWORD), Completion.ACTIVATE_FACTOR,
            Completion.END_SESSIONS),
        createExchangeDefinition(CHANGE_PASSWORD, Input.SUBJECT, List.of(ONE_FACTOR, NEW_PASSWORD), Completion.ACTIVATE_FACTOR,
            Completion.END_SESSIONS),
        createExchangeDefinition(RECOVER, Input.SUBJECT_IDENTIFIER, List.of(Stage.newBuilder().setIdentifier(true).build(),
            NEW_PASSWORD), Completion.ACTIVATE_FACTOR, Completion.END_SESSIONS),
        createExchangeDefinition(ADD_TOTP, Input.SUBJECT, List.of(createEnrolmentStage(Factor.TOTP)),
            Completion.ACTIVATE_FACTOR),
        createExchangeDefinition(ADD_PASSKEY, Input.SUBJECT, List.of(createEnrolmentStage(Factor.PASSKEY)),
            Completion.ACTIVATE_FACTOR),
        createExchangeDefinition(ADD_RECOVERY_CODES, Input.SUBJECT, List.of(createEnrolmentStage(Factor.RECOVERY_CODES)),
            Completion.ACTIVATE_FACTOR),
        createExchangeDefinition(ADD_PROVIDER, Input.SUBJECT, List.of(createEnrolmentStage(Factor.PROVIDER)),
            Completion.ACTIVATE_FACTOR));
  }

  private Stage createEnrolmentStage(Factor factor) {
    return Stage.newBuilder().setEnrol(factor).build();
  }

  private ExchangeDefinition createExchangeDefinition(String name, Input input, List<Stage> stages, Completion... completions) {
    return ExchangeDefinition.newBuilder().setName(name).setInput(input).addAllStages(stages).addAllCompletes(List.of(
        completions)).build();
  }

  private Type createInstallationType() {
    return new TypeDeclaration(INSTALLATION_TYPE).addDirectRelation(ADMIN, AccountName.TYPE).setPermissions("", ADMIN)
        .setCreator(ADMIN)
        .addGrantable(ADMIN).toType();
  }

  private Type createAccountType() {
    TypeDeclaration type = new TypeDeclaration(AccountName.TYPE).addDirectRelation("owner", AccountName.TYPE).addDirectRelation(
        ADMIN,
        AccountName.TYPE);
    return type.addRelation(ADMIN, type.createUnion(type.createDirectUserset(), type.createComputedUserset("owner")))
        .addRelation("viewer", type.createComputedUserset(ADMIN))
        .setPermissions("", ADMIN).setCreator(ADMIN).addGrantable(ADMIN).toType();
  }

  private Type createKeyType() {
    TypeDeclaration type = new TypeDeclaration(KEY_TYPE, INSTALLATION_TYPE);
    type.addRelation(ADMIN, type.createTupleToUserset(PARENT, ADMIN)).setPermissions(ADMIN, ADMIN);
    KEY_RELATIONS.forEach(relation -> type.addRelation(relation, type.createComputedUserset(ADMIN)));
    return type.toType();
  }
}
