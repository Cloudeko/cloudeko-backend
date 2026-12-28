package dev.cloudeko.backend.signin.internal;

import dev.cloudeko.backend.account.internal.Session;

public record SignIn(SignInRequest request, Session session) {
}
