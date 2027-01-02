CREATE TABLE "backend_client_application" ("id" TEXT NOT NULL, "etag" TEXT NOT NULL, "display_name" TEXT NOT NULL, "redirect_urls" TEXT, "scopes" TEXT, "public" INTEGER NOT NULL, "create_time" TEXT DEFAULT (strftime('%Y-%m-%dT%H:%M:%f', 'now') || '000Z'), "device_sign_in" INTEGER NOT NULL DEFAULT 0, CONSTRAINT "pk_backend_client_application" PRIMARY KEY ("id"));

CREATE TABLE "backend_client_secret" ("client_application" TEXT NOT NULL, "secret_hash" BLOB NOT NULL, CONSTRAINT "pk_backend_client_secret" PRIMARY KEY ("client_application"), CONSTRAINT "fk_backend_client_secret_client_application" FOREIGN KEY ("client_application") REFERENCES "backend_client_application" ("id"));

CREATE TABLE "backend_collection_version" ("service" TEXT NOT NULL, "version" INTEGER NOT NULL, "definition" BLOB, "tables" TEXT NOT NULL, "statement_count" INTEGER NOT NULL, "statement_total" INTEGER NOT NULL, "create_time" TEXT DEFAULT (strftime('%Y-%m-%dT%H:%M:%f', 'now') || '000Z'), CONSTRAINT "pk_backend_collection_version" PRIMARY KEY ("service", "version"));

CREATE TABLE "backend_event" ("sequence" INTEGER NOT NULL, "id" TEXT NOT NULL, "service" TEXT NOT NULL, "collection" TEXT NOT NULL, "trigger_name" TEXT NOT NULL, "record_id" TEXT NOT NULL, "before" BLOB, "after" BLOB, "account" TEXT NOT NULL, "transaction_id" TEXT NOT NULL, "create_time" TEXT DEFAULT (strftime('%Y-%m-%dT%H:%M:%f', 'now') || '000Z'), CONSTRAINT "pk_backend_event" PRIMARY KEY ("sequence"));

CREATE UNIQUE INDEX "ux_backend_event_id" ON "backend_event" ("id");

CREATE INDEX "ix_backend_event_service_collection_trigger_name_sequence" ON "backend_event" ("service", "collection", "trigger_name", "sequence");

CREATE TABLE "backend_flow" ("id" TEXT NOT NULL, "definition" TEXT NOT NULL, "exchange" TEXT NOT NULL, "exchange_revision" INTEGER NOT NULL, "provider_exchange" TEXT NOT NULL, "provider_state_hash" BLOB, "account" TEXT NOT NULL, "revision" INTEGER NOT NULL, "failure_count" INTEGER NOT NULL, "status" TEXT NOT NULL, "encrypted_challenges" BLOB NOT NULL, "expire_time" TEXT, "client" TEXT NOT NULL, "redirect_url" TEXT NOT NULL, "scope" TEXT NOT NULL, "state" TEXT NOT NULL, "nonce" TEXT NOT NULL, "code_challenge" TEXT NOT NULL, "cookie_hash" BLOB, "completion_code_hash" BLOB, "session" TEXT NOT NULL, "user_code" TEXT NOT NULL DEFAULT '', "encrypted_refresh_token" BLOB, CONSTRAINT "pk_backend_flow" PRIMARY KEY ("id"));

CREATE INDEX "ix_backend_flow_expire_time" ON "backend_flow" ("expire_time");

CREATE TABLE "backend_authorization_code" ("code_hash" BLOB NOT NULL, "client" TEXT NOT NULL, "account" TEXT NOT NULL, "session" TEXT NOT NULL, "redirect_url" TEXT NOT NULL, "scope" TEXT NOT NULL, "nonce" TEXT NOT NULL, "code_challenge" TEXT NOT NULL, "expire_time" TEXT, "redeemed" INTEGER NOT NULL, CONSTRAINT "pk_backend_authorization_code" PRIMARY KEY ("code_hash"));

CREATE INDEX "ix_backend_authorization_code_expire_time" ON "backend_authorization_code" ("expire_time");

CREATE TABLE "backend_device_authorization" ("device_code_hash" BLOB NOT NULL, "user_code" TEXT NOT NULL, "client" TEXT NOT NULL, "scope" TEXT NOT NULL, "expire_time" TEXT, "session" TEXT NOT NULL, "encrypted_refresh_token" BLOB, CONSTRAINT "pk_backend_device_authorization" PRIMARY KEY ("device_code_hash"));

CREATE UNIQUE INDEX "ux_backend_device_authorization_user_code" ON "backend_device_authorization" ("user_code");

CREATE INDEX "ix_backend_device_authorization_expire_time" ON "backend_device_authorization" ("expire_time");
