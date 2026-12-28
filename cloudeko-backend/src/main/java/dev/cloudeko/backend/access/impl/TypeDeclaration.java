package dev.cloudeko.backend.access.impl;

import dev.cloudeko.iam.schema.v1.Permissions;
import dev.cloudeko.iam.schema.v1.Type;
import dev.cloudeko.openfga.openfga.v1.DirectUserset;
import dev.cloudeko.openfga.openfga.v1.ObjectRelation;
import dev.cloudeko.openfga.openfga.v1.RelationMetadata;
import dev.cloudeko.openfga.openfga.v1.RelationReference;
import dev.cloudeko.openfga.openfga.v1.TupleToUserset;
import dev.cloudeko.openfga.openfga.v1.TypeDefinition;
import dev.cloudeko.openfga.openfga.v1.Userset;
import dev.cloudeko.openfga.openfga.v1.Usersets;
import dev.cloudeko.openfga.openfga.v1.Wildcard;
import java.util.List;

class TypeDeclaration {

  static final String PARENT = "parent";
  static final String ADMIN = "admin";

  private final Type.Builder type = Type.newBuilder();

  TypeDeclaration(String name, String... parents) {
    type.setName(name).addAllParents(List.of(parents));
  }

  TypeDeclaration setPermissions(String create, String grant) {
    type.setPermissions(Permissions.newBuilder().setCreate(create).setGrant(grant));
    return this;
  }

  TypeDeclaration setCreator(String relation) {
    type.setCreator(relation);
    return this;
  }

  TypeDeclaration addGrantable(String relation) {
    type.addGrantable(relation);
    return this;
  }

  TypeDeclaration addRelation(String name, Userset rewrite) {
    type.getDefinitionBuilder().putRelations(name, rewrite);
    return this;
  }

  TypeDeclaration addDirectRelation(String name, String granteeType) {
    return addRelation(name, createDirectUserset()).addUserType(name,
        RelationReference.newBuilder().setType(granteeType).build());
  }

  TypeDeclaration addConditionalRelation(String name, String granteeType, String condition) {
    return addRelation(name, createDirectUserset()).addUserType(name,
        RelationReference.newBuilder().setType(granteeType).setWildcard(Wildcard
            .getDefaultInstance()).setCondition(condition).build());
  }

  TypeDeclaration addUserType(String relation, RelationReference grantee) {
    type.getDefinitionBuilder().getMetadataBuilder().putRelations(relation, RelationMetadata.newBuilder()
        .addDirectlyRelatedUserTypes(grantee).build());
    return this;
  }

  Userset createDirectUserset() {
    return Userset.newBuilder().setThis(DirectUserset.getDefaultInstance()).build();
  }

  Userset createComputedUserset(String relation) {
    return Userset.newBuilder().setComputedUserset(ObjectRelation.newBuilder().setRelation(relation)).build();
  }

  Userset createTupleToUserset(String tupleset, String relation) {
    return Userset.newBuilder().setTupleToUserset(TupleToUserset.newBuilder().setTupleset(ObjectRelation.newBuilder()
        .setRelation(tupleset)).setComputedUserset(ObjectRelation.newBuilder().setRelation(relation))).build();
  }

  Userset createUnion(Userset... children) {
    return Userset.newBuilder().setUnion(Usersets.newBuilder().addAllChild(List.of(children))).build();
  }

  Userset createIntersection(Userset... children) {
    return Userset.newBuilder().setIntersection(Usersets.newBuilder().addAllChild(List.of(children))).build();
  }

  Type toType() {
    return type.build();
  }

  TypeDefinition toDefinition() {
    return type.getDefinition().toBuilder().setType(type.getName()).build();
  }
}
