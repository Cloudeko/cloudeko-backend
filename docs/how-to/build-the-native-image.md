# Build the native image

The native binary is built with Mandrel 25 in a container. The container image has no Maven, so the command below makes
the Maven of your machine and your `~/.m2` folder available in the container.

1. Install Docker, Java 25, and Maven 3.9 or later.

2. The build downloads `cloudeko-parent`, `cloudeko-data`, and other libraries from GitHub Packages, which requires a
   token. Add a server with the id `github` to your `~/.m2/settings.xml`, with a token that can read packages.

3. In the folder of the project, run:

   ```sh
   maven="$(dirname "$(dirname "$(readlink -f "$(command -v mvn)")")")"
   docker run --rm --user "$(id -u):$(id -g)" -e HOME=/home/build \
     -v "$HOME/.m2:/home/build/.m2" -v "$maven:/opt/maven:ro" -v "$PWD:$PWD" -w "$PWD" \
     --entrypoint /opt/maven/bin/mvn quay.io/quarkus/ubi9-quarkus-mandrel-builder-image:25.0.5.1-Final-java25 \
     -Pnative verify -pl cloudeko-backend-dist -am -DskipTests
   ```

The binary is `cloudeko-backend-dist/target/cloudeko-backend`. It runs on Linux, on the same architecture as your
machine. The build also runs the test `NativeBinaryIT`, which starts the binary and signs a person in.

A binary for macOS or Windows can only be built on that system. Install Mandrel 25 as the JDK, and on Windows also the
Microsoft C++ build tools. Then run in the folder of the project:

```sh
mvn -Pnative verify -pl cloudeko-backend-dist -am -DskipTests
```
