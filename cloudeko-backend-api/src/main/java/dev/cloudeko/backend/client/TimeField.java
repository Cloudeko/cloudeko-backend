package dev.cloudeko.backend.client;

import dev.cloudeko.backend.api.v1.TimeType;

public class TimeField extends Field<TimeField> {

  public TimeField(String name) {
    super(dev.cloudeko.backend.api.v1.Field.newBuilder().setName(name).setTime(TimeType.getDefaultInstance()).build());
  }

  TimeField(dev.cloudeko.backend.api.v1.Field definition) {
    super(definition);
  }

  /**
   * Returns whether the backend sets the time when a record is created.
   *
   * @return {@code true} when it does
   */
  public boolean isNowOnCreate() {
    return definition().getTime().getNowOnCreate();
  }

  /**
   * Sets whether the backend stores the current time when a record is created without a value for this field.
   *
   * @param nowOnCreate {@code true} to store the current time
   * @return this field
   */
  public TimeField setNowOnCreate(boolean nowOnCreate) {
    definition().getTimeBuilder().setNowOnCreate(nowOnCreate);
    return this;
  }

  /**
   * Returns whether the backend sets the time with every write.
   *
   * @return {@code true} when it does
   */
  public boolean isNowOnUpdate() {
    return definition().getTime().getNowOnUpdate();
  }

  /**
   * Sets whether the backend stores the current time with every write to the record.
   *
   * @param nowOnUpdate {@code true} to store the current time
   * @return this field
   */
  public TimeField setNowOnUpdate(boolean nowOnUpdate) {
    definition().getTimeBuilder().setNowOnUpdate(nowOnUpdate);
    return this;
  }
}
