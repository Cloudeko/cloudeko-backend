package dev.cloudeko.backend.client;

public interface CollectionDefinition {

  /**
   * Returns the name of the collection. It is unique in the installation, across all services.
   *
   * @return the name, such as {@code alarms}
   */
  String getName();

  /**
   * Returns this definition as the message that is sent to the backend.
   *
   * @return the message
   */
  dev.cloudeko.backend.api.v1.Collection toProtobuf();
}
