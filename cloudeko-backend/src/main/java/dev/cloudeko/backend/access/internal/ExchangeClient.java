package dev.cloudeko.backend.access.internal;

import com.google.protobuf.Message;
import dev.cloudeko.backend.api.v1.Device;
import dev.cloudeko.iam.authentication.v1.Exchange;
import io.vertx.core.Future;

/**
 * Runs the exchanges of Cloudeko IAM. An exchange checks the credentials of an account, or changes them, in one or
 * more steps. Its definition, such as {@code sign-in}, sets which credentials it requires.
 */
public interface ExchangeClient {

  String ACCOUNT_KIND = "account";

  String SIGN_IN = "sign-in";
  String SIGN_IN_WITH_TWO_FACTORS = "sign-in-with-two-factors";
  String SIGN_IN_AT_PROVIDER = "sign-in-at-provider";

  String NEW_PASSWORD_SUFFIX = "-and-new-password";

  String SET_PASSWORD = "set-password";
  String CHANGE_PASSWORD = "change-password";
  String RECOVER = "recover";
  String ADD_TOTP = "add-totp";
  String ADD_PASSKEY = "add-passkey";
  String ADD_RECOVERY_CODES = "add-recovery-codes";
  String ADD_PROVIDER = "add-provider";

  /**
   * Starts an exchange that finds the account itself. An identity provider, for example, returns who has signed in.
   */
  Future<Exchange> start(String definition);

  /**
   * Starts an exchange for the account that a person has entered. It also starts for an account that does not exist,
   * and then fails with the same error as a wrong password.
   */
  Future<Exchange> startWithIdentifier(String definition, AccountName account);

  /**
   * Starts an exchange for an account that is already signed in, for example to add a factor.
   */
  Future<Exchange> startWithSubject(String definition, AccountName account);

  /**
   * Starts an exchange that sets a new password after the person has entered a code from a message.
   */
  Future<Exchange> startRecovery(AccountName account);

  /**
   * Sends a credential to an exchange and returns the exchange at its next step. The session that the last step of a
   * sign-in creates keeps the device. It fails with
   * {@code PERMISSION_DENIED} when the credential is wrong, and with {@code ABORTED} when the exchange has another
   * revision.
   */
  Future<Exchange> continueExchange(String exchange, long revision, Message answer, Device device);

  /**
   * Checks that a new password has 8 to 128 characters, and throws a {@code StatusException} with
   * {@code INVALID_ARGUMENT} when it does not.
   */
  void checkPasswordLength(String password);

  /**
   * Sets the password of an account. This does not require the current password. It fails with
   * {@code INVALID_ARGUMENT} when the password is too short or too long.
   */
  Future<Void> setPassword(AccountName account, String password);
}
