package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.RelationType;

public class RelationField extends Field<RelationField> {

  public RelationField(String name, String collection) {
    super(dev.cloudeko.backend.api.v1.Field.newBuilder().setName(name)
        .setRelation(RelationType.newBuilder().setCollection(collection)).build());
  }

  RelationField(dev.cloudeko.backend.api.v1.Field definition) {
    super(definition);
  }

  /**
   * Returns the name of the collection that this field refers to.
   *
   * @return the name
   */
  public String getCollection() {
    return definition().getRelation().getCollection();
  }

  /**
   * Returns whether a record is deleted together with the record that it refers to.
   *
   * @return {@code true} when it is
   */
  public boolean isCascadeDelete() {
    return definition().getRelation().getCascadeDelete();
  }

  /**
   * Sets what happens when the record that this field refers to is deleted. With {@code true}, the backend also deletes
   * the record with this field. With {@code false}, which is the default, it clears the field. If the field is
   * required, it cannot be cleared, and the other record cannot be deleted while this one exists.
   *
   * @param cascadeDelete {@code true} to delete both records together
   * @return this field
   */
  public RelationField setCascadeDelete(boolean cascadeDelete) {
    definition().getRelationBuilder().setCascadeDelete(cascadeDelete);
    return this;
  }
}
