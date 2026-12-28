package dev.cloudeko.backend.openid.impl;

class ErrorPageException extends RuntimeException {

  ErrorPageException(String message) {
    super(message);
  }
}
