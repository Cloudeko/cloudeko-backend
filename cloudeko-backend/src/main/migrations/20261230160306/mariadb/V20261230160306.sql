CREATE TABLE `backend_client_application` (`id` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL, `etag` VARCHAR(22) COLLATE utf8mb4_bin NOT NULL, `display_name` VARCHAR(200) NOT NULL, `redirect_urls` JSON NULL, `scopes` JSON NULL, `public` BOOLEAN NOT NULL, `create_time` DATETIME(6) NULL DEFAULT (UTC_TIMESTAMP(6)), `device_sign_in` BOOLEAN NOT NULL DEFAULT FALSE, CONSTRAINT `pk_backend_client_application` PRIMARY KEY (`id`));

ALTER TABLE `backend_client_application` COMMENT = 'A client application, in the table `backend_client_application`. The field numbers are the ones of
`cloudeko.backend.v1.ClientApplication`.';

CREATE TABLE `backend_client_secret` (`client_application` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL, `secret_hash` VARBINARY(32) NOT NULL COMMENT 'The SHA-256 hash of the secret. A fast hash is sufficient, because the secret has 256 random bits.', CONSTRAINT `pk_backend_client_secret` PRIMARY KEY (`client_application`));

ALTER TABLE `backend_client_secret` COMMENT = 'The secret of a client application that is not public, in the table `backend_client_secret`.';

CREATE TABLE `backend_collection_version` (`service` VARCHAR(40) COLLATE utf8mb4_bin NOT NULL, `version` INT NOT NULL COMMENT 'The number of the version. The first one is 1.', `definition` LONGBLOB NULL COMMENT 'The collections, as a `ServiceDefinition`. Not set after the service has deleted its last collection.', `tables` LONGTEXT NOT NULL COMMENT 'The tables of the collections, in the JSON format of Cloudeko Schema.', `statement_count` INT NOT NULL COMMENT 'The number of statements of the migration that have run, and the number of all its statements. The version is
complete when both are equal. This is necessary for MariaDB, which commits every statement on its own. After a
failure, the next save continues with the first statement that has not run.', `statement_total` INT NOT NULL, `create_time` DATETIME(6) NULL DEFAULT (UTC_TIMESTAMP(6)), CONSTRAINT `pk_backend_collection_version` PRIMARY KEY (`service`, `version`));

ALTER TABLE `backend_collection_version` COMMENT = 'One version of the collections of a service, in the table `backend_collection_version`. Each save that changes
something adds a version.';

CREATE TABLE `backend_event` (`sequence` BIGINT NOT NULL AUTO_INCREMENT COMMENT 'The position of the event. Later events have higher numbers.', `id` VARCHAR(36) COLLATE utf8mb4_bin NOT NULL COMMENT 'The id that the function of the trigger gets. It is the same each time the event is processed.', `service` VARCHAR(40) COLLATE utf8mb4_bin NOT NULL, `collection` VARCHAR(200) COLLATE utf8mb4_bin NOT NULL, `trigger_name` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL, `record_id` VARCHAR(100) COLLATE utf8mb4_bin NOT NULL, `before` LONGBLOB NULL COMMENT 'The record before the write. Not set when the record was created.', `after` LONGBLOB NULL COMMENT 'The record after the write. Not set when the record was deleted.', `account` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL COMMENT 'The id of the account that made the write. Empty when a service made it or when the record expired.', `transaction_id` VARCHAR(100) COLLATE utf8mb4_bin NOT NULL, `create_time` DATETIME(6) NULL DEFAULT (UTC_TIMESTAMP(6)), CONSTRAINT `pk_backend_event` PRIMARY KEY (`sequence`));

CREATE UNIQUE INDEX `ux_backend_event_id` ON `backend_event` (`id`);

CREATE INDEX `ix_backend_event_service_collection_trigger_name_sequence` ON `backend_event` (`service`, `collection`, `trigger_name`, `sequence`);

ALTER TABLE `backend_event` COMMENT = 'A write that a trigger has not processed yet, in the table `backend_event`.';

CREATE TABLE `backend_flow` (`id` VARCHAR(43) COLLATE utf8mb4_bin NOT NULL, `definition` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL, `exchange` VARCHAR(100) COLLATE utf8mb4_bin NOT NULL COMMENT 'The exchange in Cloudeko IAM for the current step, and its revision. Empty until the person has entered a username
or an email address.', `exchange_revision` BIGINT NOT NULL, `provider_exchange` VARCHAR(100) COLLATE utf8mb4_bin NOT NULL COMMENT 'The exchange in Cloudeko IAM for a sign-in at an identity provider. The person can use either this one or
`exchange`.', `provider_state_hash` VARBINARY(32) NULL COMMENT 'The SHA-256 hash of the parameter `state`, which the identity provider returns to the callback.', `account` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL COMMENT 'The id of the account that started the flow, or of the account that signs in.', `revision` BIGINT NOT NULL COMMENT 'The revision, which increases with every step. A request with an older revision fails.', `failure_count` INT NOT NULL COMMENT 'The number of wrong attempts.', `status` VARCHAR(30) COLLATE utf8mb4_bin NOT NULL, `encrypted_challenges` LONGBLOB NOT NULL COMMENT 'The challenges of the step, as an `AuthenticationFlow` that is encrypted with the root key. They can contain the
secret of a new authenticator app.', `expire_time` DATETIME(6) NULL, `client` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL COMMENT 'The request of a client application. Empty when the sign-in is not for a client application.', `redirect_url` LONGTEXT NOT NULL, `scope` LONGTEXT NOT NULL, `state` LONGTEXT NOT NULL, `nonce` LONGTEXT NOT NULL, `code_challenge` VARCHAR(43) COLLATE utf8mb4_bin NOT NULL, `cookie_hash` VARBINARY(32) NULL COMMENT 'The SHA-256 hashes of the cookie of the browser that started the flow, and of the code that the browser gets when
the flow is complete.', `completion_code_hash` VARBINARY(32) NULL, `session` VARCHAR(100) COLLATE utf8mb4_bin NOT NULL COMMENT 'The id of the session that the completed flow created.', `user_code` VARCHAR(9) COLLATE utf8mb4_bin NOT NULL DEFAULT '' COMMENT 'The code of the device that the person signs in to. Empty when the sign-in is not for a device without a browser.', `encrypted_refresh_token` LONGBLOB NULL COMMENT 'The refresh token of the session, encrypted with the root key, until the browser returns with the completion code.
Only a sign-in with a `user_code` has it.', CONSTRAINT `pk_backend_flow` PRIMARY KEY (`id`));

CREATE INDEX `ix_backend_flow_expire_time` ON `backend_flow` (`expire_time`);

ALTER TABLE `backend_flow` COMMENT = 'A sign-in that is in progress, or a change to how an account signs in, in the table `backend_flow`.';

CREATE TABLE `backend_authorization_code` (`code_hash` VARBINARY(32) NOT NULL COMMENT 'The SHA-256 hash of the code.', `client` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL, `account` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL, `session` VARCHAR(100) COLLATE utf8mb4_bin NOT NULL, `redirect_url` LONGTEXT NOT NULL, `scope` LONGTEXT NOT NULL, `nonce` LONGTEXT NOT NULL, `code_challenge` VARCHAR(43) COLLATE utf8mb4_bin NOT NULL, `expire_time` DATETIME(6) NULL COMMENT 'The time at which the code expires, or after its use, the time at which the access token expires.', `redeemed` BOOLEAN NOT NULL COMMENT 'Whether the code was used. The access token of the code is valid while this entity exists.', CONSTRAINT `pk_backend_authorization_code` PRIMARY KEY (`code_hash`));

CREATE INDEX `ix_backend_authorization_code_expire_time` ON `backend_authorization_code` (`expire_time`);

ALTER TABLE `backend_authorization_code` COMMENT = 'A code that a client application can exchange for tokens once, in the table `backend_authorization_code`.';

CREATE TABLE `backend_device_authorization` (`device_code_hash` VARBINARY(32) NOT NULL COMMENT 'The SHA-256 hash of the code with which the device asks for its tokens.', `user_code` VARCHAR(9) COLLATE utf8mb4_bin NOT NULL COMMENT 'The code that the device shows to the person, such as `WDJB-MJHT`.', `client` VARCHAR(63) COLLATE utf8mb4_bin NOT NULL, `scope` LONGTEXT NOT NULL, `expire_time` DATETIME(6) NULL, `session` VARCHAR(100) COLLATE utf8mb4_bin NOT NULL COMMENT 'The id of the session that the person created, and its refresh token, encrypted with the root key. Empty until the
person has signed in.', `encrypted_refresh_token` LONGBLOB NULL, CONSTRAINT `pk_backend_device_authorization` PRIMARY KEY (`device_code_hash`));

CREATE UNIQUE INDEX `ux_backend_device_authorization_user_code` ON `backend_device_authorization` (`user_code`);

CREATE INDEX `ix_backend_device_authorization_expire_time` ON `backend_device_authorization` (`expire_time`);

ALTER TABLE `backend_device_authorization` COMMENT = 'A sign-in that a device without a browser has requested, in the table `backend_device_authorization`.';

ALTER TABLE `backend_client_secret` ADD CONSTRAINT `fk_backend_client_secret_client_application` FOREIGN KEY (`client_application`) REFERENCES `backend_client_application` (`id`);
