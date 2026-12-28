package dev.cloudeko.backend.tests.example;

import dev.cloudeko.backend.examples.v1.PeopleProto;

public class PeopleDescriptors extends ExampleDescriptors {

  public PeopleDescriptors() {
    super(PeopleProto.getDescriptor());
  }
}
