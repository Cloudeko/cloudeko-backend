package dev.cloudeko.backend.tests.example;

import dev.cloudeko.backend.examples.v1.PlantProto;

public class PlantDescriptors extends ExampleDescriptors {

  public PlantDescriptors() {
    super(PlantProto.getDescriptor());
  }
}
