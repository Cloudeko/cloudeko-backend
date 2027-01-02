package dev.cloudeko.backend.signin.internal;

import dev.cloudeko.backend.access.internal.Session;

public record SignIn(SignInRequest request, Session session) {
}
