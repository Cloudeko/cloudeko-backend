package dev.cloudeko.backend.client;

import java.time.Instant;

/**
 * One write to a record, which a {@link Trigger} passes to its function.
 *
 * @param id the id of the event, which stays the same when the event is processed again
 * @param time the time of the write
 * @param account the id of the account that made the write, or an empty string when a service made it or the record
 * expired
 * @param transaction the id of the transaction, or an empty string when the write was made without a Transaction Token
 * @param write what happened to the record
 * @param <M> the type of the record
 */
public record TriggerEvent<M>(String id, Instant time, String account, String transaction,
    RecordWrite<M> write) {
}
