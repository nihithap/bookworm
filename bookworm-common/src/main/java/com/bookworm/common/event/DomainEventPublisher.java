package com.bookworm.common.event;

/**
 * Publishes an integration event to other modules. Events are plain records from
 * {@code bookworm-contracts}. The platform implementation delivers them inside the publisher's
 * transaction, so a listener that throws rolls the whole use case back.
 */
public interface DomainEventPublisher {

    void publish(Object event);
}
