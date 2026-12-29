package io.github._16kush.idemcheck.core;

/** The steps of a request where a fault can be injected, in the order a request reaches them. */
public enum InjectionPoint {
    /** The handler's work is done but the database transaction is not committed. */
    BEFORE_COMMIT,
    /** The transaction is committed; nothing after it has run. */
    AFTER_COMMIT,
    /** The message is built but not handed to the Kafka producer. */
    BEFORE_SEND,
    /** The broker has the message but the caller has not seen the acknowledgement. */
    AFTER_SEND_BEFORE_ACK,
    /** The handler returned a response but the client has not received it. */
    AFTER_HANDLER_BEFORE_RESPONSE
}
