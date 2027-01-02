CREATE TABLE [backend_client_application] ([id] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [etag] NVARCHAR(22) COLLATE Latin1_General_100_BIN2 NOT NULL, [display_name] NVARCHAR(200) NOT NULL, [redirect_urls] NVARCHAR(MAX) NULL, [scopes] NVARCHAR(MAX) NULL, [public] BIT NOT NULL, [create_time] DATETIME2(6) NULL CONSTRAINT [df_backend_client_application_create_time] DEFAULT SYSUTCDATETIME(), [device_sign_in] BIT NOT NULL CONSTRAINT [df_backend_client_application_device_sign_in] DEFAULT 0, CONSTRAINT [pk_backend_client_application] PRIMARY KEY ([id]));

DECLARE @schema_schema_1 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'A client application, in the table `backend_client_application`. The field numbers are the ones of
`cloudeko.backend.v1.ClientApplication`.', @level0type = N'SCHEMA', @level0name = @schema_schema_1, @level1type = N'TABLE', @level1name = N'backend_client_application';

CREATE TABLE [backend_client_secret] ([client_application] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [secret_hash] VARBINARY(32) NOT NULL, CONSTRAINT [pk_backend_client_secret] PRIMARY KEY ([client_application]));

DECLARE @schema_schema_3 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The secret of a client application that is not public, in the table `backend_client_secret`.', @level0type = N'SCHEMA', @level0name = @schema_schema_3, @level1type = N'TABLE', @level1name = N'backend_client_secret';

DECLARE @schema_schema_4 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The SHA-256 hash of the secret. A fast hash is sufficient, because the secret has 256 random bits.', @level0type = N'SCHEMA', @level0name = @schema_schema_4, @level1type = N'TABLE', @level1name = N'backend_client_secret', @level2type = N'COLUMN', @level2name = N'secret_hash';

CREATE TABLE [backend_collection_version] ([service] NVARCHAR(40) COLLATE Latin1_General_100_BIN2 NOT NULL, [version] INT NOT NULL, [definition] VARBINARY(MAX) NULL, [tables] NVARCHAR(MAX) NOT NULL, [statement_count] INT NOT NULL, [statement_total] INT NOT NULL, [create_time] DATETIME2(6) NULL CONSTRAINT [df_backend_collection_version_create_time] DEFAULT SYSUTCDATETIME(), CONSTRAINT [pk_backend_collection_version] PRIMARY KEY ([service], [version]));

DECLARE @schema_schema_6 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'One version of the collections of a service, in the table `backend_collection_version`. Each save that changes
something adds a version.', @level0type = N'SCHEMA', @level0name = @schema_schema_6, @level1type = N'TABLE', @level1name = N'backend_collection_version';

DECLARE @schema_schema_7 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The number of the version. The first one is 1.', @level0type = N'SCHEMA', @level0name = @schema_schema_7, @level1type = N'TABLE', @level1name = N'backend_collection_version', @level2type = N'COLUMN', @level2name = N'version';

DECLARE @schema_schema_8 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The collections, as a `ServiceDefinition`. Not set after the service has deleted its last collection.', @level0type = N'SCHEMA', @level0name = @schema_schema_8, @level1type = N'TABLE', @level1name = N'backend_collection_version', @level2type = N'COLUMN', @level2name = N'definition';

DECLARE @schema_schema_9 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The tables of the collections, in the JSON format of Cloudeko Schema.', @level0type = N'SCHEMA', @level0name = @schema_schema_9, @level1type = N'TABLE', @level1name = N'backend_collection_version', @level2type = N'COLUMN', @level2name = N'tables';

DECLARE @schema_schema_10 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The number of statements of the migration that have run, and the number of all its statements. The version is
complete when both are equal. This is necessary for MariaDB, which commits every statement on its own. After a
failure, the next save continues with the first statement that has not run.', @level0type = N'SCHEMA', @level0name = @schema_schema_10, @level1type = N'TABLE', @level1name = N'backend_collection_version', @level2type = N'COLUMN', @level2name = N'statement_count';

CREATE TABLE [backend_event] ([sequence] BIGINT IDENTITY(1, 1) NOT NULL, [id] NVARCHAR(36) COLLATE Latin1_General_100_BIN2 NOT NULL, [service] NVARCHAR(40) COLLATE Latin1_General_100_BIN2 NOT NULL, [collection] NVARCHAR(200) COLLATE Latin1_General_100_BIN2 NOT NULL, [trigger_name] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [record_id] NVARCHAR(100) COLLATE Latin1_General_100_BIN2 NOT NULL, [before] VARBINARY(MAX) NULL, [after] VARBINARY(MAX) NULL, [account] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [transaction_id] NVARCHAR(100) COLLATE Latin1_General_100_BIN2 NOT NULL, [create_time] DATETIME2(6) NULL CONSTRAINT [df_backend_event_create_time] DEFAULT SYSUTCDATETIME(), CONSTRAINT [pk_backend_event] PRIMARY KEY ([sequence]));

CREATE UNIQUE INDEX [ux_backend_event_id] ON [backend_event] ([id]);

CREATE INDEX [ix_backend_event_service_collection_trigger_name_sequence] ON [backend_event] ([service], [collection], [trigger_name], [sequence]);

DECLARE @schema_schema_14 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'A write that a trigger has not processed yet, in the table `backend_event`.', @level0type = N'SCHEMA', @level0name = @schema_schema_14, @level1type = N'TABLE', @level1name = N'backend_event';

DECLARE @schema_schema_15 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The position of the event. Later events have higher numbers.', @level0type = N'SCHEMA', @level0name = @schema_schema_15, @level1type = N'TABLE', @level1name = N'backend_event', @level2type = N'COLUMN', @level2name = N'sequence';

DECLARE @schema_schema_16 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The id that the function of the trigger gets. It is the same each time the event is processed.', @level0type = N'SCHEMA', @level0name = @schema_schema_16, @level1type = N'TABLE', @level1name = N'backend_event', @level2type = N'COLUMN', @level2name = N'id';

DECLARE @schema_schema_17 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The record before the write. Not set when the record was created.', @level0type = N'SCHEMA', @level0name = @schema_schema_17, @level1type = N'TABLE', @level1name = N'backend_event', @level2type = N'COLUMN', @level2name = N'before';

DECLARE @schema_schema_18 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The record after the write. Not set when the record was deleted.', @level0type = N'SCHEMA', @level0name = @schema_schema_18, @level1type = N'TABLE', @level1name = N'backend_event', @level2type = N'COLUMN', @level2name = N'after';

DECLARE @schema_schema_19 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The id of the account that made the write. Empty when a service made it or when the record expired.', @level0type = N'SCHEMA', @level0name = @schema_schema_19, @level1type = N'TABLE', @level1name = N'backend_event', @level2type = N'COLUMN', @level2name = N'account';

CREATE TABLE [backend_flow] ([id] NVARCHAR(43) COLLATE Latin1_General_100_BIN2 NOT NULL, [definition] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [exchange] NVARCHAR(100) COLLATE Latin1_General_100_BIN2 NOT NULL, [exchange_revision] BIGINT NOT NULL, [provider_exchange] NVARCHAR(100) COLLATE Latin1_General_100_BIN2 NOT NULL, [provider_state_hash] VARBINARY(32) NULL, [account] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [revision] BIGINT NOT NULL, [failure_count] INT NOT NULL, [status] NVARCHAR(30) COLLATE Latin1_General_100_BIN2 NOT NULL, [encrypted_challenges] VARBINARY(MAX) NOT NULL, [expire_time] DATETIME2(6) NULL, [client] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [redirect_url] NVARCHAR(MAX) NOT NULL, [scope] NVARCHAR(MAX) NOT NULL, [state] NVARCHAR(MAX) NOT NULL, [nonce] NVARCHAR(MAX) NOT NULL, [code_challenge] NVARCHAR(43) COLLATE Latin1_General_100_BIN2 NOT NULL, [cookie_hash] VARBINARY(32) NULL, [completion_code_hash] VARBINARY(32) NULL, [session] NVARCHAR(100) COLLATE Latin1_General_100_BIN2 NOT NULL, [user_code] NVARCHAR(9) COLLATE Latin1_General_100_BIN2 NOT NULL CONSTRAINT [df_backend_flow_user_code] DEFAULT N'', [encrypted_refresh_token] VARBINARY(MAX) NULL, CONSTRAINT [pk_backend_flow] PRIMARY KEY ([id]));

CREATE INDEX [ix_backend_flow_expire_time] ON [backend_flow] ([expire_time]);

DECLARE @schema_schema_22 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'A sign-in that is in progress, or a change to how an account signs in, in the table `backend_flow`.', @level0type = N'SCHEMA', @level0name = @schema_schema_22, @level1type = N'TABLE', @level1name = N'backend_flow';

DECLARE @schema_schema_23 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The exchange in Cloudeko IAM for the current step, and its revision. Empty until the person has entered a username
or an email address.', @level0type = N'SCHEMA', @level0name = @schema_schema_23, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'exchange';

DECLARE @schema_schema_24 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The exchange in Cloudeko IAM for a sign-in at an identity provider. The person can use either this one or
`exchange`.', @level0type = N'SCHEMA', @level0name = @schema_schema_24, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'provider_exchange';

DECLARE @schema_schema_25 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The SHA-256 hash of the parameter `state`, which the identity provider returns to the callback.', @level0type = N'SCHEMA', @level0name = @schema_schema_25, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'provider_state_hash';

DECLARE @schema_schema_26 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The id of the account that started the flow, or of the account that signs in.', @level0type = N'SCHEMA', @level0name = @schema_schema_26, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'account';

DECLARE @schema_schema_27 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The revision, which increases with every step. A request with an older revision fails.', @level0type = N'SCHEMA', @level0name = @schema_schema_27, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'revision';

DECLARE @schema_schema_28 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The number of wrong attempts.', @level0type = N'SCHEMA', @level0name = @schema_schema_28, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'failure_count';

DECLARE @schema_schema_29 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The challenges of the step, as an `AuthenticationFlow` that is encrypted with the root key. They can contain the
secret of a new authenticator app.', @level0type = N'SCHEMA', @level0name = @schema_schema_29, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'encrypted_challenges';

DECLARE @schema_schema_30 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The request of a client application. Empty when the sign-in is not for a client application.', @level0type = N'SCHEMA', @level0name = @schema_schema_30, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'client';

DECLARE @schema_schema_31 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The SHA-256 hashes of the cookie of the browser that started the flow, and of the code that the browser gets when
the flow is complete.', @level0type = N'SCHEMA', @level0name = @schema_schema_31, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'cookie_hash';

DECLARE @schema_schema_32 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The id of the session that the completed flow created.', @level0type = N'SCHEMA', @level0name = @schema_schema_32, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'session';

DECLARE @schema_schema_33 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The code of the device that the person signs in to. Empty when the sign-in is not for a device without a browser.', @level0type = N'SCHEMA', @level0name = @schema_schema_33, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'user_code';

DECLARE @schema_schema_34 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The refresh token of the session, encrypted with the root key, until the browser returns with the completion code.
Only a sign-in with a `user_code` has it.', @level0type = N'SCHEMA', @level0name = @schema_schema_34, @level1type = N'TABLE', @level1name = N'backend_flow', @level2type = N'COLUMN', @level2name = N'encrypted_refresh_token';

CREATE TABLE [backend_authorization_code] ([code_hash] VARBINARY(32) NOT NULL, [client] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [account] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [session] NVARCHAR(100) COLLATE Latin1_General_100_BIN2 NOT NULL, [redirect_url] NVARCHAR(MAX) NOT NULL, [scope] NVARCHAR(MAX) NOT NULL, [nonce] NVARCHAR(MAX) NOT NULL, [code_challenge] NVARCHAR(43) COLLATE Latin1_General_100_BIN2 NOT NULL, [expire_time] DATETIME2(6) NULL, [redeemed] BIT NOT NULL, CONSTRAINT [pk_backend_authorization_code] PRIMARY KEY ([code_hash]));

CREATE INDEX [ix_backend_authorization_code_expire_time] ON [backend_authorization_code] ([expire_time]);

DECLARE @schema_schema_37 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'A code that a client application can exchange for tokens once, in the table `backend_authorization_code`.', @level0type = N'SCHEMA', @level0name = @schema_schema_37, @level1type = N'TABLE', @level1name = N'backend_authorization_code';

DECLARE @schema_schema_38 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The SHA-256 hash of the code.', @level0type = N'SCHEMA', @level0name = @schema_schema_38, @level1type = N'TABLE', @level1name = N'backend_authorization_code', @level2type = N'COLUMN', @level2name = N'code_hash';

DECLARE @schema_schema_39 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The time at which the code expires, or after its use, the time at which the access token expires.', @level0type = N'SCHEMA', @level0name = @schema_schema_39, @level1type = N'TABLE', @level1name = N'backend_authorization_code', @level2type = N'COLUMN', @level2name = N'expire_time';

DECLARE @schema_schema_40 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'Whether the code was used. The access token of the code is valid while this entity exists.', @level0type = N'SCHEMA', @level0name = @schema_schema_40, @level1type = N'TABLE', @level1name = N'backend_authorization_code', @level2type = N'COLUMN', @level2name = N'redeemed';

CREATE TABLE [backend_device_authorization] ([device_code_hash] VARBINARY(32) NOT NULL, [user_code] NVARCHAR(9) COLLATE Latin1_General_100_BIN2 NOT NULL, [client] NVARCHAR(63) COLLATE Latin1_General_100_BIN2 NOT NULL, [scope] NVARCHAR(MAX) NOT NULL, [expire_time] DATETIME2(6) NULL, [session] NVARCHAR(100) COLLATE Latin1_General_100_BIN2 NOT NULL, [encrypted_refresh_token] VARBINARY(MAX) NULL, CONSTRAINT [pk_backend_device_authorization] PRIMARY KEY ([device_code_hash]));

CREATE UNIQUE INDEX [ux_backend_device_authorization_user_code] ON [backend_device_authorization] ([user_code]);

CREATE INDEX [ix_backend_device_authorization_expire_time] ON [backend_device_authorization] ([expire_time]);

DECLARE @schema_schema_44 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'A sign-in that a device without a browser has requested, in the table `backend_device_authorization`.', @level0type = N'SCHEMA', @level0name = @schema_schema_44, @level1type = N'TABLE', @level1name = N'backend_device_authorization';

DECLARE @schema_schema_45 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The SHA-256 hash of the code with which the device asks for its tokens.', @level0type = N'SCHEMA', @level0name = @schema_schema_45, @level1type = N'TABLE', @level1name = N'backend_device_authorization', @level2type = N'COLUMN', @level2name = N'device_code_hash';

DECLARE @schema_schema_46 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The code that the device shows to the person, such as `WDJB-MJHT`.', @level0type = N'SCHEMA', @level0name = @schema_schema_46, @level1type = N'TABLE', @level1name = N'backend_device_authorization', @level2type = N'COLUMN', @level2name = N'user_code';

DECLARE @schema_schema_47 sysname = SCHEMA_NAME() EXEC sp_addextendedproperty @name = N'MS_Description', @value = N'The id of the session that the person created, and its refresh token, encrypted with the root key. Empty until the
person has signed in.', @level0type = N'SCHEMA', @level0name = @schema_schema_47, @level1type = N'TABLE', @level1name = N'backend_device_authorization', @level2type = N'COLUMN', @level2name = N'session';

ALTER TABLE [backend_client_secret] ADD CONSTRAINT [fk_backend_client_secret_client_application] FOREIGN KEY ([client_application]) REFERENCES [backend_client_application] ([id]);
