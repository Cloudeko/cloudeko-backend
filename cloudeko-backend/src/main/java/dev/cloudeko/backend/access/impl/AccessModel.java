package dev.cloudeko.backend.access.impl;

import dev.cloudeko.openfga.openfga.v1.AuthorizationModel;
import dev.cloudeko.openfga.openfga.v1.Condition;
import dev.cloudeko.openfga.openfga.v1.ConditionParamTypeRef;
import dev.cloudeko.openfga.openfga.v1.ConditionParamTypeRef.TypeName;
import dev.cloudeko.openfga.openfga.v1.TypeDefinition;
import java.util.List;

/**
 * The types and relations of the roles and bindings in OpenFGA. They are the same for every collection, so a new
 * collection does not change them.
 *
 * <p>
 * The binding of the role {@code operator} to the account {@code anne} on the project {@code ledger} consists of these
 * tuples:
 *
 * <pre>
 * role:operator            first     account:*, with the permissions of the role
 * binding:operator/anne    role      role:operator
 * binding:operator/anne    member    account:anne
 * record:projects/ledger   binding   binding:operator/anne
 * </pre>
 *
 * <p>
 * The parents of a record are not stored in OpenFGA. A check sends them as contextual tuples.
 *
 * <p>
 * OpenFGA cannot replace the permissions of a tuple in one write. A role therefore has the relations {@code first} and
 * {@code second}, and a change of its permissions moves the tuple from one to the other.
 */
class AccessModel {
  static final String ACCOUNT = "account";
  static final String ROLE = "role";
  static final String BINDING = "binding";
  static final String RECORD = "record";
  static final String MEMBER = "member";
  static final String PARENT = "parent";
  static final String FIRST = "first";
  static final String SECOND = "second";
  static final String ALLOWS = "allows";
  static final String CONDITION = "has_permission";
  static final String PERMISSION = "permission";
  static final String PERMISSIONS = "permissions";
  private static final String SCHEMA_VERSION = "1.1";

  AuthorizationModel toMessage() {
    ConditionParamTypeRef text = ConditionParamTypeRef.newBuilder().setTypeName(TypeName.TYPE_NAME_STRING).build();
    Condition condition = Condition.newBuilder()
        .setName(CONDITION)
        .setExpression("permission in permissions")
        .putParameters(PERMISSION, text)
        .putParameters(PERMISSIONS, ConditionParamTypeRef.newBuilder().setTypeName(TypeName.TYPE_NAME_LIST)
            .addGenericTypes(text).build())
        .build();
    return AuthorizationModel.newBuilder()
        .setSchemaVersion(SCHEMA_VERSION)
        .addAllTypeDefinitions(List.of(TypeDefinition.newBuilder().setType(ACCOUNT).build(), createRoleType(),
            createBindingType(), createRecordType()))
        .putConditions(CONDITION, condition)
        .build();
  }

  private TypeDefinition createRoleType() {
    TypeDeclaration type = new TypeDeclaration(ROLE)
        .addConditionalRelation(FIRST, ACCOUNT, CONDITION)
        .addConditionalRelation(SECOND, ACCOUNT, CONDITION);
    return type.addRelation(ALLOWS, type.createUnion(type.createComputedUserset(FIRST), type.createComputedUserset(SECOND)))
        .toDefinition();
  }

  private TypeDefinition createBindingType() {
    TypeDeclaration type = new TypeDeclaration(BINDING).addDirectRelation(ROLE, ROLE).addDirectRelation(MEMBER, ACCOUNT);
    return type
        .addRelation(ALLOWS,
            type.createIntersection(type.createComputedUserset(MEMBER), type.createTupleToUserset(ROLE, ALLOWS)))
        .toDefinition();
  }

  private TypeDefinition createRecordType() {
    TypeDeclaration type = new TypeDeclaration(RECORD).addDirectRelation(BINDING, BINDING).addDirectRelation(PARENT, RECORD);
    return type
        .addRelation(ALLOWS,
            type.createUnion(type.createTupleToUserset(BINDING, ALLOWS), type.createTupleToUserset(PARENT, ALLOWS)))
        .toDefinition();
  }
}
